package com.pausa.android.core.audio

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Reamostrador PCM signed 16-bit mono para a taxa alvo de processamento (16 kHz).
 *
 * Para conversão 48 kHz -> 16 kHz (fator 3:1), aplica filtro passa-baixas FIR simétrico
 * de 5 taps para atenuação antialiasing antes da decimação (SPEC §4.1, ADR-003).
 */
class PcmResampler {
    /**
     * Reamostra [samples] de [inputRate] Hz para [outputRate] Hz.
     * Quando [inputRate] == [outputRate], retorna o próprio array (ou uma cópia se [copyIfUnchanged]).
     */
    fun resample(
        samples: ShortArray,
        inputRate: Int,
        outputRate: Int = TARGET_SAMPLE_RATE,
        copyIfUnchanged: Boolean = false,
    ): ShortArray {
        require(inputRate > 0) { "inputRate deve ser > 0 (recebido: $inputRate)" }
        require(outputRate > 0) { "outputRate deve ser > 0 (recebido: $outputRate)" }

        if (samples.isEmpty()) return ShortArray(0)
        if (inputRate == outputRate) {
            return if (copyIfUnchanged) samples.copyOf() else samples
        }

        if (inputRate == 48_000 && outputRate == TARGET_SAMPLE_RATE) {
            return downsample48kTo16k(samples)
        }

        if (inputRate > outputRate && inputRate % outputRate == 0) {
            return downsampleIntegerFactor(samples, inputRate / outputRate)
        }

        return resampleLinear(samples, inputRate, outputRate)
    }

    /**
     * Decimação 3:1 de 48 kHz para 16 kHz com filtro FIR antialias de 5 taps (ganho DC unitário).
     */
    private fun downsample48kTo16k(samples: ShortArray): ShortArray {
        val outputLength = samples.size / 3
        if (outputLength == 0) return ShortArray(0)

        val output = ShortArray(outputLength)
        val lastIndex = samples.lastIndex
        val taps = FIR_5_TAPS_48K_TO_16K

        for (outIndex in 0 until outputLength) {
            val center = outIndex * 3 + 1
            var acc = 0.0
            for (k in -2..2) {
                val idx = (center + k).coerceIn(0, lastIndex)
                acc += samples[idx].toDouble() * taps[k + 2]
            }
            output[outIndex] = acc.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return output
    }

    /**
     * Decimação genérica por fator inteiro com média móvel simples (filtro box antialias).
     */
    private fun downsampleIntegerFactor(
        samples: ShortArray,
        factor: Int,
    ): ShortArray {
        val outputLength = samples.size / factor
        if (outputLength == 0) return ShortArray(0)

        val output = ShortArray(outputLength)
        for (outIndex in 0 until outputLength) {
            val base = outIndex * factor
            var sum = 0L
            for (k in 0 until factor) {
                sum += samples[base + k].toLong()
            }
            val avg = (sum.toDouble() / factor).roundToInt()
            output[outIndex] = avg.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return output
    }

    /**
     * Reamostragem genérica por interpolação linear (upsampling ou razões não inteiras).
     */
    private fun resampleLinear(
        samples: ShortArray,
        inputRate: Int,
        outputRate: Int,
    ): ShortArray {
        val ratio = inputRate.toDouble() / outputRate.toDouble()
        val outputLength =
            ((samples.size.toDouble() * outputRate.toDouble()) / inputRate.toDouble())
                .toInt()
                .coerceAtLeast(1)

        val output = ShortArray(outputLength)
        val lastIndex = samples.lastIndex

        for (outIndex in 0 until outputLength) {
            val srcPos = outIndex * ratio
            val i0 = floor(srcPos).toInt().coerceIn(0, lastIndex)
            val i1 = (i0 + 1).coerceIn(0, lastIndex)
            val frac = srcPos - i0
            val interpolated = samples[i0] + (samples[i1] - samples[i0]) * frac
            output[outIndex] =
                interpolated
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
        }
        return output
    }

    companion object {
        const val TARGET_SAMPLE_RATE = 16_000

        /**
         * Filtro passa-baixas FIR simétrico de 5 taps (janela binomial, soma = 1.0).
         */
        private val FIR_5_TAPS_48K_TO_16K =
            doubleArrayOf(
                0.06136,
                0.24477,
                0.38774,
                0.24477,
                0.06136,
            )
    }
}
