package com.pausa.android.core.audio

import com.pausa.android.core.domain.model.QualityState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AudioLevelMeterTest {

    private val meter = AudioLevelMeter()

    @Test
    fun `detecta silencio absoluto`() {
        val silence = ShortArray(320) { 0 }
        val sample = meter.measure(silence)

        assertTrue(sample.isSilent)
        assertFalse(sample.isHighClipping)
        assertEquals(0.0, sample.clippingRatio, 1e-9)
        assertEquals(0f, sample.normalizedLevel, 1e-6f)
        assertTrue(sample.rmsDbfs < -55.0)
    }

    @Test
    fun `calcula senoide 0dBFS corretamente`() {
        // Senoide de amplitude full-scale (~32767) tem RMS ~ -3.01 dBFS
        val sine = ShortArray(16_000) { i ->
            (32767.0 * sin(2.0 * PI * 1000.0 * i / 16_000.0)).toInt().toShort()
        }
        val sample = meter.measure(sine)

        assertFalse(sample.isSilent)
        assertTrue(
            "RMS esperado próximo de -3.01 dBFS, obtido: ${sample.rmsDbfs}",
            abs(sample.rmsDbfs - (-3.01)) < 0.1,
        )
        assertTrue(sample.normalizedLevel > 0.9f)
    }

    @Test
    fun `detecta clipping alto acima de 5 por cento`() {
        val samples = ShortArray(100) { i ->
            if (i < 10) 32700 else 5000
        }
        val sample = meter.measure(samples)

        assertEquals(0.10, sample.clippingRatio, 1e-9)
        assertTrue(sample.isHighClipping)

        val quality = meter.toQualityMetrics(sample, droppedFrames = 0)
        assertEquals(QualityState.NOISY, quality.qualityState)
        assertTrue(quality.isNoisy)
    }

    @Test
    fun `trata Short MIN_VALUE sem overflow`() {
        val samples = ShortArray(10) { Short.MIN_VALUE }
        val sample = meter.measure(samples)

        assertEquals(1.0, sample.clippingRatio, 1e-9)
        assertTrue(sample.isHighClipping)
        assertTrue(sample.rmsDbfs >= -0.01)
    }

    @Test
    fun `acumulador retorna DEGRADED quando ha droppedFrames`() {
        val acc = AudioQualityAccumulator()
        val speech = ShortArray(320) { 8000 }
        acc.add(speech)

        val good = acc.buildMetrics(droppedFrames = 0)
        assertEquals(QualityState.GOOD, good.qualityState)

        val degraded = acc.buildMetrics(droppedFrames = 3)
        assertEquals(QualityState.DEGRADED, degraded.qualityState)
        assertEquals(3, degraded.droppedFrames)
    }
}
