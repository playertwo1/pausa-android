package com.pausa.android.core.audio

import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.PcmFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class EnergyVoiceDetectorTest {
    private val sampleRate = 16_000
    private val frameSamples = 320 // 20 ms

    @Test
    fun `agregador converte frames de 20ms em janelas de 32ms`() {
        val aggregator = SileroVadFrameAggregator()
        val emitted = mutableListOf<VadWindow>()

        // 8 frames * 320 = 2560 amostras = 5 janelas exatas de 512 amostras
        var startSample = 0L
        repeat(8) {
            emitted +=
                aggregator.push(
                    PcmFrame(startSample = startSample, samples = ShortArray(frameSamples), rate = sampleRate),
                )
            startSample += frameSamples
        }

        assertEquals(5, emitted.size)
        assertEquals(0L, emitted[0].startSample)
        assertEquals(512, emitted[0].samples.size)
        assertEquals(512L, emitted[1].startSample)
        assertEquals(2048L, emitted[4].startSample)
    }

    @Test
    fun `detecta fala vs silencio e preserva pausa de 300ms`() {
        val detector = EnergyVoiceDetector(mergeSilenceMs = 200L)
        val emitted = mutableListOf<Interval>()
        var cursor = 0L

        // 500 ms fala -> 300 ms silêncio -> 500 ms fala
        cursor = feedTone(detector, cursor, durationMs = 500L, amplitude = 12_000.0, emitted = emitted)
        cursor = feedSilence(detector, cursor, durationMs = 300L, emitted = emitted)
        feedTone(detector, cursor, durationMs = 500L, amplitude = 12_000.0, emitted = emitted)
        emitted += detector.finish()

        assertEquals("Esperava 2 intervalos de fala separados por pausa >= 300ms, obtido: $emitted", 2, emitted.size)
        val pauseMs = emitted[1].startMs - emitted[0].endMs
        assertTrue("Pausa detectada deveria ser >= 250ms, obtido: ${pauseMs}ms", pauseMs >= 250L)
    }

    @Test
    fun `une silencio interno menor que 200ms`() {
        val detector = EnergyVoiceDetector(mergeSilenceMs = 200L)
        val emitted = mutableListOf<Interval>()
        var cursor = 0L

        // 400 ms fala -> 100 ms silêncio (< 200 ms) -> 400 ms fala
        cursor = feedTone(detector, cursor, durationMs = 400L, amplitude = 12_000.0, emitted = emitted)
        cursor = feedSilence(detector, cursor, durationMs = 100L, emitted = emitted)
        feedTone(detector, cursor, durationMs = 400L, amplitude = 12_000.0, emitted = emitted)
        emitted += detector.finish()

        assertEquals("Silêncio curto de 100ms deve ser mesclado em 1 único intervalo: $emitted", 1, emitted.size)
        assertTrue("Intervalo mesclado deve cobrir >= 800ms: ${emitted[0]}", emitted[0].durationMs >= 800L)
    }

    @Test
    fun `diferencia pausa abaixo de 300ms e pausa de 300ms no limiar de elegibilidade`() {
        // 416 ms fala (13 janelas exatas de 32ms) -> 256 ms silêncio (8 janelas) -> 416 ms fala
        val detectorShort = EnergyVoiceDetector(mergeSilenceMs = 200L)
        val emittedShort = mutableListOf<Interval>()
        var c1 = 0L
        c1 = feedTone(detectorShort, c1, durationMs = 420L, amplitude = 12_000.0, emitted = emittedShort)
        c1 = feedSilence(detectorShort, c1, durationMs = 260L, emitted = emittedShort)
        feedTone(detectorShort, c1, durationMs = 420L, amplitude = 12_000.0, emitted = emittedShort)
        emittedShort += detectorShort.finish()
        assertEquals(2, emittedShort.size)
        val gapShort = emittedShort[1].startMs - emittedShort[0].endMs

        // 416 ms fala -> 340 ms silêncio (> 300 ms mesmo após quantização de 32ms) -> 416 ms fala
        val detectorEligible = EnergyVoiceDetector(mergeSilenceMs = 200L)
        val emittedEligible = mutableListOf<Interval>()
        var c2 = 0L
        c2 = feedTone(detectorEligible, c2, durationMs = 420L, amplitude = 12_000.0, emitted = emittedEligible)
        c2 = feedSilence(detectorEligible, c2, durationMs = 360L, emitted = emittedEligible)
        feedTone(detectorEligible, c2, durationMs = 420L, amplitude = 12_000.0, emitted = emittedEligible)
        emittedEligible += detectorEligible.finish()
        assertEquals(2, emittedEligible.size)
        val gapEligible = emittedEligible[1].startMs - emittedEligible[0].endMs

        assertTrue("Gap curto ($gapShort ms) deve ser < 300ms", gapShort < 300L)
        assertTrue("Gap elegível ($gapEligible ms) deve ser >= 300ms", gapEligible >= 300L)
    }

    @Test
    fun `reset apos pausa manual descarta fala pendente e buffer`() {
        val detector = EnergyVoiceDetector()
        val emitted = mutableListOf<Interval>()

        // Alimenta fala em aberto e faz reset (simulando pausa manual)
        feedTone(detector, startSample = 0L, durationMs = 300L, amplitude = 12_000.0, emitted = emitted)
        detector.reset()

        val afterReset = detector.finish()
        assertTrue("Após reset(), não deve haver fala pendente: $afterReset", afterReset.isEmpty())
    }

    private fun feedTone(
        detector: EnergyVoiceDetector,
        startSample: Long,
        durationMs: Long,
        amplitude: Double,
        emitted: MutableList<Interval>,
    ): Long {
        val numFrames = (durationMs / 20L).toInt()
        var cursor = startSample
        repeat(numFrames) {
            val samples =
                ShortArray(frameSamples) { i ->
                    val sampleIdx = cursor + i
                    (amplitude * sin(2.0 * PI * 440.0 * sampleIdx / sampleRate)).toInt().toShort()
                }
            emitted += detector.accept(PcmFrame(cursor, samples, sampleRate))
            cursor += frameSamples
        }
        return cursor
    }

    private fun feedSilence(
        detector: EnergyVoiceDetector,
        startSample: Long,
        durationMs: Long,
        emitted: MutableList<Interval>,
    ): Long {
        val numFrames = (durationMs / 20L).toInt()
        var cursor = startSample
        repeat(numFrames) {
            emitted += detector.accept(PcmFrame(cursor, ShortArray(frameSamples), sampleRate))
            cursor += frameSamples
        }
        return cursor
    }
}
