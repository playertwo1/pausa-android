package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.Word
import java.util.Locale
import kotlin.math.abs

/**
 * Saída de transcrição de uma janela/segmento com seu offset temporal absoluto na sessão.
 */
data class WindowTranscript(
    val windowStartMs: Long,
    val words: List<Word>,
    val rawText: String = words.joinToString(" ") { it.text },
    val segmentIndex: Int = 0,
    val segmentOffsetMs: Long = windowStartMs,
    val isAfterManualPause: Boolean = false,
)

/**
 * Reconcilia transcrições de múltiplas janelas/segmentos com offsets absolutos,
 * eliminando palavras duplicadas nas fronteiras de overlap sem inventar precisão de timestamps.
 */
class TranscriptReconciler(
    private val overlapWindowMs: Long = AudioWindowSegmenter.DEFAULT_OVERLAP_MS,
    private val timestampMatchToleranceMs: Long = DEFAULT_TIMESTAMP_TOLERANCE_MS,
) {
    init {
        require(overlapWindowMs >= 0L) { "overlapWindowMs deve ser >= 0." }
        require(timestampMatchToleranceMs >= 0L) { "timestampMatchToleranceMs deve ser >= 0." }
    }

    fun reconcile(
        windows: List<WindowTranscript>,
        language: String = "pt",
        modelId: String,
    ): Transcript {
        if (windows.isEmpty()) {
            return Transcript(
                rawText = "",
                words = emptyList(),
                language = language,
                modelId = modelId,
                origin = TranscriptOrigin.ASR_AUTO,
            )
        }

        val ordered =
            windows.sortedWith(
                compareBy<WindowTranscript> { it.segmentIndex }
                    .thenBy { it.segmentOffsetMs }
                    .thenBy { it.windowStartMs },
            )

        val accumulatedWords = mutableListOf<Word>()
        val fallbackRawParts = mutableListOf<String>()
        var previous: WindowTranscript? = null

        for (window in ordered) {
            val shiftedWords = window.words.map { word -> shiftWord(word, window.segmentOffsetMs) }

            if (shiftedWords.isEmpty()) {
                val trimmed = window.rawText.trim()
                if (trimmed.isNotEmpty()) {
                    fallbackRawParts.add(trimmed)
                }
                previous = window
                continue
            }

            val shouldDeduplicateOverlap =
                previous != null &&
                    !window.isAfterManualPause &&
                    window.segmentIndex == previous.segmentIndex

            val dropPrefixCount =
                if (shouldDeduplicateOverlap) {
                    findOverlapPrefixLength(
                        existing = accumulatedWords,
                        incoming = shiftedWords,
                        boundaryMs = window.segmentOffsetMs,
                    )
                } else {
                    0
                }

            for (i in dropPrefixCount until shiftedWords.size) {
                accumulatedWords.add(shiftedWords[i])
            }
            previous = window
        }

        val finalRawText =
            when {
                accumulatedWords.isNotEmpty() ->
                    accumulatedWords
                        .joinToString(" ") { it.text.trim() }
                        .replace(MULTI_SPACE_REGEX, " ")
                        .trim()
                else -> fallbackRawParts.joinToString(" ").trim()
            }

        return Transcript(
            rawText = finalRawText,
            words = accumulatedWords,
            language = language,
            modelId = modelId,
            origin = TranscriptOrigin.ASR_AUTO,
        )
    }

    /**
     * Aplica o offset absoluto preservando integralmente o [TimestampQuality] original.
     * Nunca promove [TimestampQuality.SEGMENT_ONLY], [TimestampQuality.NONE] ou
     * [TimestampQuality.APPROXIMATE] para uma precisão superior.
     */
    private fun shiftWord(
        word: Word,
        offsetMs: Long,
    ): Word {
        val shiftedStart = word.startMs?.let { it + offsetMs }
        val shiftedEnd = word.endMs?.let { it + offsetMs }
        return Word(
            text = word.text,
            startMs = shiftedStart,
            endMs = shiftedEnd,
            confidence = word.confidence,
            timestampQuality = word.timestampQuality,
        )
    }

    private fun findOverlapPrefixLength(
        existing: List<Word>,
        incoming: List<Word>,
        boundaryMs: Long,
    ): Int {
        if (existing.isEmpty() || incoming.isEmpty()) return 0

        val windowEndMs = boundaryMs + overlapWindowMs + timestampMatchToleranceMs
        val maxCandidate = minOf(existing.size, incoming.size, MAX_OVERLAP_WORDS)

        for (len in maxCandidate downTo 1) {
            val tailStart = existing.size - len
            var allMatch = true

            for (offset in 0 until len) {
                val prevWord = existing[tailStart + offset]
                val nextWord = incoming[offset]

                if (normalizeToken(prevWord.text) != normalizeToken(nextWord.text)) {
                    allMatch = false
                    break
                }

                // Se ambos possuem timestamp, exige proximidade dentro da faixa de overlap.
                val prevStart = prevWord.startMs
                val nextStart = nextWord.startMs
                if (prevStart != null && nextStart != null) {
                    val withinBoundary = nextStart <= windowEndMs
                    val closeEnough = abs(prevStart - nextStart) <= (overlapWindowMs + timestampMatchToleranceMs)
                    if (!withinBoundary || !closeEnough) {
                        allMatch = false
                        break
                    }
                }
            }

            if (allMatch) {
                return len
            }
        }

        return 0
    }

    private fun normalizeToken(token: String): String =
        token
            .lowercase(Locale.ROOT)
            .replace(NON_ALNUM_REGEX, "")
            .trim()

    companion object {
        const val DEFAULT_TIMESTAMP_TOLERANCE_MS: Long = 350L
        private const val MAX_OVERLAP_WORDS = 16
        private val MULTI_SPACE_REGEX = Regex("\\s+")
        private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{N}]")
    }
}
