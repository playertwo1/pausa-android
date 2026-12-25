package com.pausa.android.core.audio

import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.PcmFrame
import com.pausa.android.core.domain.port.VoiceDetector

/**
 * Detector de atividade de voz (VAD) baseado em energia RMS dBFS com histerese.
 *
 * - Agrega frames de 20 ms (320 amostras @ 16 kHz) em janelas de 32 ms (512 amostras),
 *   reutilizando [SileroVadFrameAggregator].
 * - Aplica histerese de entrada/saída em dBFS para reduzir oscilações.
 * - Une silêncios internos menores que [mergeSilenceMs] (default 200 ms), preservando
 *   lacunas >= [mergeSilenceMs] para que pausas elegíveis (>= 300 ms) sejam mensuradas.
 * - [reset] limpa integralmente o estado e buffer (obrigatório após pausa manual).
 */
class EnergyVoiceDetector(
    private val speechEnterDbfs: Double = DEFAULT_SPEECH_ENTER_DBFS,
    private val speechExitDbfs: Double = DEFAULT_SPEECH_EXIT_DBFS,
    private val mergeSilenceMs: Long = DEFAULT_MERGE_SILENCE_MS,
    private val minSpeechMs: Long = DEFAULT_MIN_SPEECH_MS,
    private val sampleRate: Int = SileroVadFrameAggregator.DEFAULT_SAMPLE_RATE,
    private val levelMeter: AudioLevelMeter = AudioLevelMeter(),
) : VoiceDetector {
    init {
        require(speechEnterDbfs >= speechExitDbfs) {
            "Histerese inválida: speechEnterDbfs ($speechEnterDbfs) deve ser >= speechExitDbfs ($speechExitDbfs)"
        }
        require(mergeSilenceMs >= 0L) { "mergeSilenceMs deve ser >= 0" }
        require(minSpeechMs >= 0L) { "minSpeechMs deve ser >= 0" }
    }

    private val aggregator =
        SileroVadFrameAggregator(
            windowSizeSamples = SileroVadFrameAggregator.DEFAULT_WINDOW_SAMPLES,
            expectedSampleRate = sampleRate,
        )

    private var inSpeech: Boolean = false
    private var activeStartMs: Long? = null
    private var lastSpeechEndMs: Long? = null
    private var lastProcessedEndMs: Long = 0L

    override fun accept(frame: PcmFrame): List<Interval> {
        val windows = aggregator.push(frame)
        if (windows.isEmpty()) return emptyList()

        val emitted = mutableListOf<Interval>()
        for (window in windows) {
            processWindow(window, emitted)
        }
        return emitted
    }

    override fun finish(): List<Interval> {
        val emitted = mutableListOf<Interval>()
        val trailing = aggregator.flush()
        if (trailing != null) {
            processWindow(trailing, emitted)
        }

        val start = activeStartMs
        val end = lastSpeechEndMs
        if (start != null && end != null && (end - start) >= minSpeechMs) {
            emitted += Interval(startMs = start, endMs = end)
        }

        reset()
        return emitted
    }

    override fun reset() {
        aggregator.reset()
        inSpeech = false
        activeStartMs = null
        lastSpeechEndMs = null
        lastProcessedEndMs = 0L
    }

    private fun processWindow(
        window: VadWindow,
        emitted: MutableList<Interval>,
    ) {
        val windowSamples =
            if (window.validSamples == window.samples.size) {
                window.samples
            } else {
                window.samples.copyOf(window.validSamples)
            }
        val measurement = levelMeter.measure(windowSamples)
        val startMs = samplesToMs(window.startSample, window.rate)
        val endMs = samplesToMs(window.startSample + window.validSamples, window.rate)
        lastProcessedEndMs = endMs

        val isVoice =
            if (inSpeech) {
                measurement.rmsDbfs >= speechExitDbfs
            } else {
                measurement.rmsDbfs >= speechEnterDbfs
            }

        if (isVoice) {
            if (activeStartMs == null) {
                activeStartMs = startMs
            }
            lastSpeechEndMs = endMs
            inSpeech = true
        } else {
            inSpeech = false
            val start = activeStartMs
            val lastEnd = lastSpeechEndMs
            if (start != null && lastEnd != null) {
                val silenceDurationMs = endMs - lastEnd
                if (silenceDurationMs >= mergeSilenceMs) {
                    if ((lastEnd - start) >= minSpeechMs) {
                        emitted += Interval(startMs = start, endMs = lastEnd)
                    }
                    activeStartMs = null
                    lastSpeechEndMs = null
                }
            }
        }
    }

    private fun samplesToMs(
        sampleIndex: Long,
        rate: Int,
    ): Long = (sampleIndex * 1_000L) / rate

    companion object {
        const val DEFAULT_SPEECH_ENTER_DBFS = -40.0
        const val DEFAULT_SPEECH_EXIT_DBFS = -46.0
        const val DEFAULT_MERGE_SILENCE_MS = 200L
        const val DEFAULT_MIN_SPEECH_MS = 60L
    }
}
