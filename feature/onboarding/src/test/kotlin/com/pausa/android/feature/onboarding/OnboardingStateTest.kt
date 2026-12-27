package com.pausa.android.feature.onboarding

import com.pausa.android.core.domain.format.formatDurationMmSs
import com.pausa.android.core.domain.format.formatDurationMsMmSs
import com.pausa.android.core.domain.format.formatModelSize
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.SessionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingStateTest {
    @Test
    fun todayInitialState_hasEmptyLastSessionWithoutFabricatedNumbers() {
        val state = TodayUiState()

        assertNull(state.lastSession)
        assertNull("Meta só existe quando o usuário escolhe", state.currentGoal)
        assertEquals(180, state.defaultDurationSec)
        assertEquals("03:00", formatDurationMmSs(state.defaultDurationSec))
        assertEquals(
            "Nenhuma sessão ainda. Faça seu primeiro ensaio de 3 minutos.",
            TODAY_EMPTY_SESSION_MESSAGE,
        )
    }

    @Test
    fun acousticOnlyWithoutModel_allowsContinueAndLabelsSessionAsAcousticOnly() {
        val model =
            ModelManifest(
                id = "whisper-tiny-pt-q8",
                version = "1.0.0",
                architecture = "whisper.cpp",
                languages = listOf("pt"),
                url = "https://example.invalid/model.bin",
                sha256 = "abc123",
                sizeBytes = 31_000_000L,
                license = "MIT",
                runtime = "whisper.cpp",
                installState = ModelInstallState.NOT_INSTALLED,
            )

        val blocked =
            PreparationUiState(
                model = model,
                allowModelDownload = false,
                useAcousticOnly = false,
            )
        assertFalse(blocked.isModelInstalled)
        assertFalse(blocked.canContinue)

        val acousticReady = blocked.copy(useAcousticOnly = true)
        assertFalse(acousticReady.isModelInstalled)
        assertTrue(acousticReady.canContinue)
    }

    @Test
    fun lastSessionSummary_whenWpmUnavailable_displaysAcousticOnlyInsteadOfZero() {
        val session =
            Session(
                id = "session-1",
                createdAtUtcMs = 1_700_000_000_000L,
                mode = SessionMode.FREE_SPEECH,
                durationActiveMs = 180_000L,
                speechMs = 110_000L,
                status = SessionStatus.SAVED,
                metricsVersion = "1.0.0",
                qualityState = QualityState.GOOD,
                isAcousticOnly = true,
            )
        val detail =
            SessionDetail(
                session = session,
                audioAsset = null,
                segments = emptyList(),
                latestTranscript = null,
                speechIntervals = emptyList(),
                metrics =
                    listOf(
                        MetricResult(
                            key = MetricKey.WPM_GLOBAL,
                            value = null,
                            unit = "words/min",
                            coverage = null,
                            state = MetricState.UNAVAILABLE,
                            reason = "MODEL_NOT_INSTALLED",
                        ),
                    ),
                fillers = emptyList(),
                tip = null,
            )

        val summary = LastSessionSummary.fromSessionDetail(detail)
        assertNull(summary.wpmGlobal)
        assertTrue(summary.isAcousticOnly)
        assertEquals("Só acústico", formatLastSessionMetricLabel(summary))
        assertEquals("03:00", formatDurationMsMmSs(summary.durationActiveMs))
    }

    @Test
    fun lastSessionSummary_withValidWpm_formatsRoundedValue() {
        val summary =
            LastSessionSummary(
                id = "session-2",
                mode = SessionMode.FREE_SPEECH,
                durationActiveMs = 125_000L,
                wpmGlobal = 141.6,
                isAcousticOnly = false,
                qualityState = QualityState.GOOD,
                createdAtUtcMs = 1_700_000_000_000L,
            )

        assertEquals("142 palavras/min", formatLastSessionMetricLabel(summary))
        assertEquals("02:05", formatDurationMsMmSs(summary.durationActiveMs))
    }

    @Test
    fun formatModelSize_formatsRealManifestBytes() {
        assertEquals("31 MB", formatModelSize(31_000_000L))
        assertEquals("57 MB", formatModelSize(57_000_000L))
        assertEquals("512 KB", formatModelSize(512_000L))
        assertEquals("Tamanho indisponível", formatModelSize(0L))
    }

    @Test
    fun lastSessionSummary_fromSessionSummary_matchesFromSessionDetailAcrossCases() {
        val cases =
            listOf(
                // GOOD session with valid WPM
                SessionDetail(
                    session =
                        Session(
                            id = "s-good",
                            createdAtUtcMs = 1_700_000_000_000L,
                            mode = SessionMode.FREE_SPEECH,
                            durationActiveMs = 180_000L,
                            speechMs = 120_000L,
                            status = SessionStatus.SAVED,
                            metricsVersion = "1.0.0",
                            qualityState = QualityState.GOOD,
                            revision = 2,
                            isAcousticOnly = false,
                        ),
                    audioAsset = null,
                    segments = emptyList(),
                    latestTranscript = null,
                    speechIntervals = emptyList(),
                    metrics =
                        listOf(
                            MetricResult(MetricKey.WPM_GLOBAL, 148.2, "words/min", 0.95, MetricState.ESTIMATED),
                        ),
                    fillers = emptyList(),
                    tip = null,
                ),
                // UNAVAILABLE WPM metric with isAcousticOnly = false
                SessionDetail(
                    session =
                        Session(
                            id = "s-unavailable",
                            createdAtUtcMs = 1_700_000_010_000L,
                            mode = SessionMode.FREE_SPEECH,
                            durationActiveMs = 90_000L,
                            status = SessionStatus.SAVED,
                            metricsVersion = "1.0.0",
                            qualityState = QualityState.DEGRADED,
                            isAcousticOnly = false,
                        ),
                    audioAsset = null,
                    segments = emptyList(),
                    latestTranscript = null,
                    speechIntervals = emptyList(),
                    metrics =
                        listOf(
                            MetricResult(MetricKey.WPM_GLOBAL, null, "words/min", null, MetricState.UNAVAILABLE, "NO_ASR"),
                        ),
                    fillers = emptyList(),
                    tip = null,
                ),
                // Acoustic-only session with no metrics
                SessionDetail(
                    session =
                        Session(
                            id = "s-acoustic",
                            createdAtUtcMs = 1_700_000_020_000L,
                            mode = SessionMode.FREE_SPEECH,
                            durationActiveMs = 60_000L,
                            status = SessionStatus.SAVED,
                            metricsVersion = "1.0.0",
                            qualityState = QualityState.GOOD,
                            isAcousticOnly = true,
                        ),
                    audioAsset = null,
                    segments = emptyList(),
                    latestTranscript = null,
                    speechIntervals = emptyList(),
                    metrics = emptyList(),
                    fillers = emptyList(),
                    tip = null,
                ),
            )

        cases.forEach { detail ->
            val wpm =
                detail.metrics
                    .firstOrNull { it.key == MetricKey.WPM_GLOBAL && it.state != MetricState.UNAVAILABLE }
                    ?.value
            val summary =
                SessionSummary(
                    session = detail.session,
                    wpmGlobal = wpm,
                    pauseMedianMs = null,
                )

            assertEquals(
                LastSessionSummary.fromSessionDetail(detail),
                LastSessionSummary.fromSessionSummary(summary),
            )
        }
    }
}
