package com.pausa.android.core.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class PcmResamplerTest {
    private val resampler = PcmResampler()

    @Test
    fun `mantem 16kHz sem alteracao`() {
        val input = ShortArray(320) { (it * 10 - 1600).toShort() }
        val output = resampler.resample(input, inputRate = 16_000, outputRate = 16_000)

        assertSame(input, output)
        assertArrayEquals(input, output)
    }

    @Test
    fun `reamostra 48kHz para 16kHz com proporcao 3 para 1`() {
        val input = generateSine(sampleRate = 48_000, freqHz = 440.0, numSamples = 960, amplitude = 16_000.0)
        val output = resampler.resample(input, inputRate = 48_000, outputRate = 16_000)

        assertEquals(320, output.size)
        val meter = AudioLevelMeter()
        val inLevel = meter.measure(input)
        val outLevel = meter.measure(output)
        assertTrue(
            "Sinal de 440 Hz deve preservar energia (in=${inLevel.rmsDbfs}, out=${outLevel.rmsDbfs})",
            abs(inLevel.rmsDbfs - outLevel.rmsDbfs) < 1.5,
        )
    }

    @Test
    fun `filtro antialias atenua frequencia acima de Nyquist de 16kHz`() {
        // 16 kHz em sinal de 48 kHz está muito acima do limite de Nyquist de 8 kHz (saída 16 kHz)
        val highFreq = generateSine(sampleRate = 48_000, freqHz = 16_000.0, numSamples = 960, amplitude = 20_000.0)
        val lowFreq = generateSine(sampleRate = 48_000, freqHz = 1_000.0, numSamples = 960, amplitude = 20_000.0)

        val meter = AudioLevelMeter()
        val highOut = meter.measure(resampler.resample(highFreq, 48_000, 16_000))
        val lowOut = meter.measure(resampler.resample(lowFreq, 48_000, 16_000))

        assertTrue(
            "Frequência alta (16 kHz) deve ser fortemente atenuada frente a 1 kHz (high=${highOut.rmsDbfs}, low=${lowOut.rmsDbfs})",
            highOut.rmsDbfs < lowOut.rmsDbfs - 15.0,
        )
    }

    @Test
    fun `suporta resampling generico de 44100Hz para 16000Hz e entrada vazia`() {
        assertEquals(0, resampler.resample(ShortArray(0), 48_000, 16_000).size)

        val input = generateSine(sampleRate = 44_100, freqHz = 440.0, numSamples = 4410, amplitude = 12_000.0)
        val output = resampler.resample(input, inputRate = 44_100, outputRate = 16_000)

        assertEquals(1600, output.size)
    }

    private fun generateSine(
        sampleRate: Int,
        freqHz: Double,
        numSamples: Int,
        amplitude: Double,
    ): ShortArray =
        ShortArray(numSamples) { i ->
            val value = amplitude * sin(2.0 * PI * freqHz * i / sampleRate)
            value.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
}
