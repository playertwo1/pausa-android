package com.pausa.android.core.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetronomeClockTest {

    @Test
    fun `intervalo nominal para 45 BPM e 1333_33 ms`() {
        val interval = MetronomeClock.nominalIntervalMs(45)
        assertEquals(1333.3333, interval, 0.01)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejeita BPM abaixo de 30`() {
        MetronomeClock.nominalIntervalMs(29)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejeita BPM acima de 90`() {
        MetronomeClock.nominalIntervalMs(91)
    }

    @Test
    fun `nao enfileira pulsos atrasados e stop interrompe imediatamente AC11`() {
        var fakeNowMs = 1_000L
        val clock = MetronomeClock(nowMs = { fakeNowMs })
        val ticks = mutableListOf<Long>()

        clock.startManual(bpm = 45)
        assertTrue(clock.isRunning.value)

        // Antes de 1333 ms: nenhum pulso
        fakeNowMs = 2_332L
        assertFalse(clock.stepIfDue { ticks += it })
        assertEquals(0, ticks.size)

        // Aos 1333 ms: primeiro pulso
        fakeNowMs = 2_333L
        assertTrue(clock.stepIfDue { ticks += it })
        assertEquals(listOf(1L), ticks)

        // Salto grande de 5 segundos: emite apenas 1 pulso e não enfileira os atrasados
        fakeNowMs = 7_500L
        assertTrue(clock.stepIfDue { ticks += it })
        assertEquals(listOf(1L, 2L), ticks)
        assertFalse("Não deve enfileirar pulsos atrasados", clock.stepIfDue { ticks += it })

        // AC11: stop interrompe imediatamente
        clock.stop()
        assertFalse(clock.isRunning.value)
        fakeNowMs = 20_000L
        assertFalse(clock.stepIfDue { ticks += it })
        assertEquals(2, ticks.size)
    }
}
