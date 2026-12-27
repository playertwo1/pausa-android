package com.pausa.android.core.domain

import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.PcmFrame
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DomainInvariantsTest {
    @Test
    fun `valid interval computes durationMs`() {
        val interval = Interval(startMs = 500L, endMs = 1500L)
        assertEquals(1000L, interval.durationMs)
    }

    @Test
    fun `zero length interval is allowed`() {
        val interval = Interval(startMs = 0L, endMs = 0L)
        assertEquals(0L, interval.durationMs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `interval rejects negative startMs`() {
        Interval(startMs = -1L, endMs = 100L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `interval rejects endMs before startMs`() {
        Interval(startMs = 500L, endMs = 499L)
    }

    @Test
    fun `unavailable metric result allows null value`() {
        val result =
            MetricResult(
                key = MetricKey.WPM_GLOBAL,
                value = null,
                unit = "words/min",
                coverage = 0.0,
                state = MetricState.UNAVAILABLE,
                reason = "NO_SPEECH",
            )
        assertNull(result.value)
        assertEquals(MetricState.UNAVAILABLE, result.state)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unavailable metric result rejects non null value`() {
        MetricResult(
            key = MetricKey.WPM_GLOBAL,
            value = 0.0,
            unit = "words/min",
            coverage = 0.0,
            state = MetricState.UNAVAILABLE,
            reason = "NO_SPEECH",
        )
    }

    @Test
    fun `estimated metric result accepts numeric value`() {
        val result =
            MetricResult(
                key = MetricKey.WPM_GLOBAL,
                value = 80.0,
                unit = "words/min",
                coverage = 1.0,
                state = MetricState.ESTIMATED,
            )
        assertEquals(80.0, result.value ?: -1.0, 0.0001)
    }

    @Test
    fun `pcm frame uses structural equality and snapshot isolates buffer`() {
        val originalSamples = shortArrayOf(1, 2, -3, 4)
        val a = PcmFrame(startSample = 0L, samples = originalSamples, rate = 16000)
        val b = PcmFrame(startSample = 0L, samples = shortArrayOf(1, 2, -3, 4), rate = 16000)
        val snap = a.snapshot()

        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertEquals(a, snap)

        originalSamples[0] = 999
        assertNotEquals(a, snap)
        assertEquals(1.toShort(), snap.samples[0])
    }

    @Test(expected = IllegalArgumentException::class)
    fun `session rejects negative active duration`() {
        Session(
            id = "00000000-0000-0000-0000-000000000001",
            createdAtUtcMs = 0L,
            mode = SessionMode.FREE_SPEECH,
            durationActiveMs = -10L,
            status = SessionStatus.SAVED,
            metricsVersion = "1.0.0",
        )
    }
}
