package com.pausa.android.core.audio

import com.pausa.android.core.domain.model.PcmFrame

/**
 * Janela PCM pronta para consumo por VAD (ex.: 512 amostras = 32 ms @ 16 kHz para Silero VAD ONNX).
 */
data class VadWindow(
    val startSample: Long,
    val samples: ShortArray,
    val rate: Int,
    val validSamples: Int = samples.size,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VadWindow) return false
        return startSample == other.startSample &&
            rate == other.rate &&
            validSamples == other.validSamples &&
            samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var result = startSample.hashCode()
        result = 31 * result + samples.contentHashCode()
        result = 31 * result + rate
        result = 31 * result + validSamples
        return result
    }
}

/**
 * Agregador de frames de entrada (tipicamente 20 ms = 320 amostras @ 16 kHz)
 * em janelas fixas de 32 ms (512 amostras @ 16 kHz), compatível com Silero VAD ONNX.
 */
class SileroVadFrameAggregator(
    val windowSizeSamples: Int = DEFAULT_WINDOW_SAMPLES,
    val expectedSampleRate: Int = DEFAULT_SAMPLE_RATE,
) {
    private var buffer = ShortArray(windowSizeSamples)
    private var bufferedCount = 0
    private var currentWindowStartSample: Long? = null

    init {
        require(windowSizeSamples > 0) { "windowSizeSamples deve ser > 0" }
        require(expectedSampleRate > 0) { "expectedSampleRate deve ser > 0" }
    }

    /**
     * Recebe um [PcmFrame] e devolve todas as janelas completas de [windowSizeSamples].
     */
    fun push(frame: PcmFrame): List<VadWindow> {
        require(frame.rate == expectedSampleRate) {
            "Taxa esperada: $expectedSampleRate Hz, recebida: ${frame.rate} Hz"
        }
        if (frame.samples.isEmpty()) return emptyList()

        val windows = mutableListOf<VadWindow>()
        var offset = 0

        while (offset < frame.samples.size) {
            if (currentWindowStartSample == null) {
                currentWindowStartSample = frame.startSample + offset
            }

            val needed = windowSizeSamples - bufferedCount
            val available = frame.samples.size - offset
            val toCopy = minOf(needed, available)

            System.arraycopy(frame.samples, offset, buffer, bufferedCount, toCopy)
            bufferedCount += toCopy
            offset += toCopy

            if (bufferedCount == windowSizeSamples) {
                windows +=
                    VadWindow(
                        startSample = currentWindowStartSample!!,
                        samples = buffer.copyOf(),
                        rate = expectedSampleRate,
                        validSamples = windowSizeSamples,
                    )
                bufferedCount = 0
                currentWindowStartSample = null
            }
        }

        return windows
    }

    /**
     * Emite a janela parcial pendente preenchida com zeros, se houver amostras acumuladas.
     */
    fun flush(): VadWindow? {
        if (bufferedCount == 0 || currentWindowStartSample == null) return null
        val padded = ShortArray(windowSizeSamples)
        System.arraycopy(buffer, 0, padded, 0, bufferedCount)
        val window =
            VadWindow(
                startSample = currentWindowStartSample!!,
                samples = padded,
                rate = expectedSampleRate,
                validSamples = bufferedCount,
            )
        reset()
        return window
    }

    /**
     * Limpa totalmente o buffer e o offset acumulado (obrigatório após pausa manual).
     */
    fun reset() {
        buffer = ShortArray(windowSizeSamples)
        bufferedCount = 0
        currentWindowStartSample = null
    }

    companion object {
        const val DEFAULT_WINDOW_SAMPLES = 512
        const val DEFAULT_FRAME_SAMPLES_20MS = 320
        const val DEFAULT_SAMPLE_RATE = 16_000
    }
}
