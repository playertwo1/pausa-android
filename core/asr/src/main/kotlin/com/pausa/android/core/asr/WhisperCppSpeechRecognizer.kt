package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.Word
import com.pausa.android.core.domain.port.SpeechRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Implementação de [SpeechRecognizer] apoiada em `whisper.cpp` via [WhisperNativeBridge].
 *
 * Nunca gera texto sintético em produção: se o runtime nativo `.so` não estiver disponível,
 * lança [AsrUnavailableException] instruindo fallback explícito para modo acústico.
 */
class WhisperCppSpeechRecognizer(
    override val modelId: String,
    private val modelRepository: LocalModelRepository,
    private val segmenter: AudioWindowSegmenter = AudioWindowSegmenter(),
    private val reconciler: TranscriptReconciler = TranscriptReconciler(),
    private val numThreads: Int = DEFAULT_NUM_THREADS,
    private val speechIntervalsProvider: (AudioHandle) -> List<Interval> = { handle ->
        val durationMs = durationMsOf(handle)
        if (durationMs > 0L) listOf(Interval(0L, durationMs)) else emptyList()
    },
    private val nativeLoadedProvider: () -> Boolean = { WhisperNativeBridge.isNativeLibraryLoaded },
) : SpeechRecognizer {
    private val cancelled = AtomicBoolean(false)

    @Volatile
    private var activeHandle: Long = 0L

    override val isReady: Boolean
        get() = nativeLoadedProvider() && modelRepository.isModelInstalledAndVerified(modelId)

    override suspend fun transcribe(
        audio: AudioHandle,
        language: String,
        onProgress: (Float?) -> Unit,
    ): Transcript =
        withContext(Dispatchers.Default) {
            cancelled.set(false)

            val normalizedLanguage = normalizePortugueseLanguage(language)
            if (cancelled.get()) throw CancellationException("Transcrição cancelada antes do início.")

            val modelFile =
                modelRepository.getInstalledModelFile(modelId)
                    ?: throw ModelVerificationException(
                        modelId,
                        "Modelo não está instalado ou não passou na verificação de integridade.",
                    )

            if (!nativeLoadedProvider()) {
                throw AsrUnavailableException(UNAVAILABLE_MESSAGE)
            }

            val totalDurationMs = durationMsOf(audio)
            val windows =
                segmenter.segment(
                    speechIntervals = speechIntervalsProvider(audio),
                    totalDurationMs = totalDurationMs.takeIf { it > 0L },
                )

            if (windows.isEmpty()) {
                onProgress(1f)
                return@withContext Transcript(
                    rawText = "",
                    words = emptyList(),
                    language = normalizedLanguage,
                    modelId = modelId,
                )
            }

            val handle = WhisperNativeBridge.nativeInit(modelFile.absolutePath, numThreads)
            if (handle == 0L) {
                throw AsrUnavailableException("Falha ao inicializar contexto nativo whisper.cpp para '$modelId'.")
            }

            activeHandle = handle
            modelRepository.setActiveInUseModelId(modelId)
            try {
                val windowTranscripts = mutableListOf<WindowTranscript>()

                windows.forEachIndexed { idx, window ->
                    if (cancelled.get()) {
                        throw CancellationException("Transcrição cancelada pelo usuário.")
                    }

                    val jsonOutput =
                        WhisperNativeBridge.nativeTranscribe(
                            handle = handle,
                            audioPath = audio.path,
                            language = normalizedLanguage,
                            startMs = window.startMs,
                            endMs = window.endMs,
                        )

                    if (cancelled.get()) {
                        throw CancellationException("Transcrição cancelada pelo usuário.")
                    }

                    windowTranscripts.add(parseNativeWindowOutput(jsonOutput, window))
                    onProgress((idx + 1).toFloat() / windows.size.toFloat())
                }

                reconciler.reconcile(
                    windows = windowTranscripts,
                    language = normalizedLanguage,
                    modelId = modelId,
                )
            } finally {
                activeHandle = 0L
                modelRepository.setActiveInUseModelId(null)
                WhisperNativeBridge.nativeFree(handle)
            }
        }

    override fun cancel() {
        cancelled.set(true)
        val handle = activeHandle
        if (handle != 0L && nativeLoadedProvider()) {
            WhisperNativeBridge.nativeAbort(handle)
        }
    }

    private fun normalizePortugueseLanguage(language: String): String {
        val normalized = language.trim().lowercase(Locale.ROOT)
        return when {
            normalized == "pt" || normalized.startsWith("pt-") -> "pt"
            else -> throw IllegalArgumentException(
                "Idioma não suportado pelo modo PT-BR: '$language'. Use 'pt' ou 'pt-BR'.",
            )
        }
    }

    private fun parseNativeWindowOutput(
        rawJson: String,
        window: AudioWindow,
    ): WindowTranscript {
        val obj = Json.parseToJsonElement(rawJson).jsonObject
        val rawText = obj["text"]?.jsonPrimitive?.content.orEmpty()
        val words =
            obj["words"]
                ?.jsonArray
                ?.map { element ->
                    val w = element.jsonObject
                    val qualityRaw = w["timestampQuality"]?.jsonPrimitive?.content
                    val quality =
                        qualityRaw
                            ?.let { runCatching { TimestampQuality.valueOf(it) }.getOrNull() }
                            ?: TimestampQuality.APPROXIMATE
                    Word(
                        text = w["text"]?.jsonPrimitive?.content.orEmpty(),
                        startMs = w["startMs"]?.jsonPrimitive?.longOrNull,
                        endMs = w["endMs"]?.jsonPrimitive?.longOrNull,
                        confidence = w["confidence"]?.jsonPrimitive?.floatOrNull,
                        timestampQuality = quality,
                    )
                }.orEmpty()

        return WindowTranscript(
            windowStartMs = window.startMs,
            words = words,
            rawText = rawText,
            segmentIndex = window.sourceSegmentIndex,
            segmentOffsetMs = window.startMs,
        )
    }

    companion object {
        const val DEFAULT_NUM_THREADS: Int = 4
        const val UNAVAILABLE_MESSAGE: String =
            "Runtime nativo whisper.cpp indisponível neste build; use modo acústico."

        private fun durationMsOf(audio: AudioHandle): Long {
            if (audio.sampleRate <= 0 || audio.numSamples <= 0L) return 0L
            return (audio.numSamples * 1000L) / audio.sampleRate.toLong()
        }
    }
}
