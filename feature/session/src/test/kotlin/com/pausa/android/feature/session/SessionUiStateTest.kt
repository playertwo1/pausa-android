package com.pausa.android.feature.session

import com.pausa.android.core.domain.model.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionUiStateTest {

    @Test
    fun formatTimer_formatsZeroAndPositiveDurations() {
        assertEquals("00:00", formatTimer(0L))
        assertEquals("00:05", formatTimer(5_000L))
        assertEquals("00:59", formatTimer(59_999L))
        assertEquals("01:00", formatTimer(60_000L))
        assertEquals("01:42", formatTimer(102_450L))
        assertEquals("03:00", formatTimer(180_000L))
        assertEquals("05:00", formatTimer(300_000L))
        assertEquals("65:03", formatTimer(3_903_000L))
    }

    @Test
    fun formatTimer_clampsNegativeValuesToZero() {
        assertEquals("00:00", formatTimer(-1L))
        assertEquals("00:00", formatTimer(-60_000L))
    }

    @Test
    fun clampMetronomeBpm_enforcesSpecRange30To90() {
        assertEquals(30, clampMetronomeBpm(0))
        assertEquals(30, clampMetronomeBpm(29))
        assertEquals(30, clampMetronomeBpm(30))
        assertEquals(45, clampMetronomeBpm(45))
        assertEquals(90, clampMetronomeBpm(90))
        assertEquals(90, clampMetronomeBpm(120))
    }

    @Test
    fun sessionConfigState_defaultsMatchSpec() {
        val config = SessionConfigState()
        assertEquals(180, config.durationSec)
        assertEquals("", config.topic)
        assertEquals("Pausar entre ideias", config.goalLabel)
        assertTrue(config.metronomeEnabled)
        assertEquals(45, config.metronomeBpm)
        assertFalse(config.reduceMotion)
        assertFalse(config.isAcousticOnly)
        assertEquals(30, SessionConfigState(metronomeBpm = 10).sanitizedBpm)
        assertEquals(90, SessionConfigState(metronomeBpm = 150).sanitizedBpm)
    }

    @Test
    fun sessionRunUiState_computesRemainingTimeAndRecoveryFlags() {
        val recording = SessionRunUiState(
            state = SessionState.RECORDING,
            elapsedActiveMs = 78_000L,
            durationLimitSec = 180,
            microphoneActive = true,
            amplitudes = listOf(0.2f, 0.8f),
        )
        assertEquals(102_000L, recording.remainingMs)
        assertEquals("01:42", formatTimer(recording.remainingMs))
        assertTrue(recording.canAnalyzePartial)

        val paused = recording.copy(
            state = SessionState.USER_PAUSED,
            microphoneActive = false,
        )
        assertEquals(SessionState.USER_PAUSED, paused.state)
        assertFalse(paused.microphoneActive)

        val interruptedEmpty = SessionRunUiState(
            state = SessionState.INTERRUPTED,
            elapsedActiveMs = 0L,
            durationLimitSec = 180,
            interruptionReason = "Microfone indisponível",
        )
        assertFalse(interruptedEmpty.canAnalyzePartial)
        assertEquals(180_000L, interruptedEmpty.remainingMs)

        val overrun = recording.copy(elapsedActiveMs = 200_000L)
        assertEquals(0L, overrun.remainingMs)
    }

    @Test
    fun sessionRunUiState_defaultsTopicToNullAndPreservesNonBlankTopic() {
        assertEquals(null, SessionRunUiState().topic)

        val withTopic = SessionRunUiState(
            state = SessionState.COUNTDOWN,
            topic = "Proposta comercial em 60s",
        )
        assertEquals("Proposta comercial em 60s", withTopic.topic)
        assertEquals("Proposta comercial em 60s", withTopic.copy(state = SessionState.RECORDING).topic)
        assertEquals("Proposta comercial em 60s", withTopic.copy(state = SessionState.USER_PAUSED).topic)
    }

    @Test
    fun sanitizeInterruptionReason_protectsAgainstStacktracesAndBlanks() {
        assertEquals("Sessão interrompida inesperadamente", sanitizeInterruptionReason(null))
        assertEquals("Sessão interrompida inesperadamente", sanitizeInterruptionReason("   "))
        assertEquals(
            "Sessão interrompida inesperadamente",
            sanitizeInterruptionReason("java.lang.IllegalStateException: fail\n\tat com.example.Foo(Foo.kt:12)"),
        )
        assertEquals("Microfone indisponível", sanitizeInterruptionReason("Microfone indisponível"))
        assertEquals("Permissão revogada", sanitizeInterruptionReason("  Permissão revogada  "))
    }
}
