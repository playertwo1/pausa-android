package com.pausa.android.feature.session

import com.pausa.android.core.domain.format.formatDurationMsMmSs
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionUiStateTest {
    @Test
    fun formatTimer_formatsZeroAndPositiveDurations() {
        assertEquals("00:00", formatDurationMsMmSs(0L))
        assertEquals("00:05", formatDurationMsMmSs(5_000L))
        assertEquals("00:59", formatDurationMsMmSs(59_999L))
        assertEquals("01:00", formatDurationMsMmSs(60_000L))
        assertEquals("01:42", formatDurationMsMmSs(102_450L))
        assertEquals("03:00", formatDurationMsMmSs(180_000L))
        assertEquals("05:00", formatDurationMsMmSs(300_000L))
        assertEquals("65:03", formatDurationMsMmSs(3_903_000L))
    }

    @Test
    fun formatTimer_clampsNegativeValuesToZero() {
        assertEquals("00:00", formatDurationMsMmSs(-1L))
        assertEquals("00:00", formatDurationMsMmSs(-60_000L))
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
    fun goalOptionDescription_warnsOnlyWhenTranscriptIsMissing() {
        assertEquals(
            "Pausa mediana de 0,70 s ou mais.",
            goalOptionDescription(GoalPreset.PAUSE_BETWEEN_IDEAS, 120, 160, isAcousticOnly = true),
        )
        assertEquals(
            "Ritmo entre 120 e 160 palavras/min.",
            goalOptionDescription(GoalPreset.PACE_IN_RANGE, 120, 160, isAcousticOnly = false),
        )
        assertTrue(
            goalOptionDescription(GoalPreset.FEWER_FILLERS, 120, 160, isAcousticOnly = true)
                .endsWith("não será avaliada no modo só acústico."),
        )
    }

    @Test
    fun sessionConfigState_defaultsMatchSpec() {
        val config = SessionConfigState()
        assertEquals(180, config.durationSec)
        assertEquals("", config.topic)
        assertNull("Meta só existe quando o usuário escolhe", config.goal)
        assertTrue(config.metronomeEnabled)
        assertEquals(45, config.metronomeBpm)
        assertFalse(config.reduceMotion)
        assertFalse(config.isAcousticOnly)
        assertEquals(30, SessionConfigState(metronomeBpm = 10).sanitizedBpm)
        assertEquals(90, SessionConfigState(metronomeBpm = 150).sanitizedBpm)
    }

    @Test
    fun sessionRunUiState_computesRemainingTimeAndRecoveryFlags() {
        val recording =
            SessionRunUiState(
                state = SessionState.RECORDING,
                elapsedActiveMs = 78_000L,
                durationLimitSec = 180,
                microphoneActive = true,
                amplitudes = listOf(0.2f, 0.8f),
            )
        assertEquals(102_000L, recording.remainingMs)
        assertEquals("01:42", formatDurationMsMmSs(recording.remainingMs))
        assertTrue(recording.canAnalyzePartial)

        val paused =
            recording.copy(
                state = SessionState.USER_PAUSED,
                microphoneActive = false,
            )
        assertEquals(SessionState.USER_PAUSED, paused.state)
        assertFalse(paused.microphoneActive)

        val interruptedEmpty =
            SessionRunUiState(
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

        val withTopic =
            SessionRunUiState(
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
