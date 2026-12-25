package com.pausa.android.feature.onboarding

import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMetricSummary
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingStateTest {

    @Test
    fun todayInitialState_hasEmptyLastSessionWithoutFabricatedNumbers() {
        val viewModel = TodayViewModel()
        val state = viewModel.uiState.value

        assertNull(state.lastSession)
        assertEquals(180, state.defaultDurationSec)
        assertEquals("03:00", formatDurationMmSs(state.defaultDurationSec))
        assertEquals(
            "Nenhuma sessão ainda. Faça seu primeiro ensaio de 3 minutos.",
            TODAY_EMPTY_SESSION_MESSAGE,
        )
    }

    @Test
    fun acousticOnlyWithoutModel_allowsContinueAndLabelsSessionAsAcousticOnly() {
        val model = ModelManifest(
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

        val blocked = PreparationUiState(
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
        val session = Session(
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
        val detail = SessionDetail(
            session = session,
            audioAsset = null,
            segments = emptyList(),
            latestTranscript = null,
            speechIntervals = emptyList(),
            metrics = listOf(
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
        val summary = LastSessionSummary(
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
    fun lastSessionSummary_fromMetricSummary_preservesValidWpmAndAcousticFallback() {
        val baseSession = Session(
            id = "session-3",
            createdAtUtcMs = 1_700_000_000_000L,
            mode = SessionMode.FREE_SPEECH,
            durationActiveMs = 150_000L,
            speechMs = 100_000L,
            status = SessionStatus.SAVED,
            metricsVersion = "1.0.0",
            qualityState = QualityState.GOOD,
            isAcousticOnly = false,
        )

        val withWpm = LastSessionSummary.fromMetricSummary(
            SessionMetricSummary(
                session = baseSession,
                wpmGlobal = 136.4,
                pauseMedianMs = 410.0,
            ),
        )
        assertEquals("session-3", withWpm.id)
        assertEquals(136.4, withWpm.wpmGlobal)
        assertFalse(withWpm.isAcousticOnly)
        assertEquals("136 palavras/min", formatLastSessionMetricLabel(withWpm))

        val withoutWpm = LastSessionSummary.fromMetricSummary(
            SessionMetricSummary(
                session = baseSession,
                wpmGlobal = null,
                pauseMedianMs = 410.0,
            ),
        )
        assertNull(withoutWpm.wpmGlobal)
        assertTrue(withoutWpm.isAcousticOnly)
        assertEquals("Só acústico", formatLastSessionMetricLabel(withoutWpm))
    }

    @Test
    fun formatModelSize_formatsRealManifestBytes() {
        assertEquals("31 MB", formatModelSize(31_000_000L))
        assertEquals("57 MB", formatModelSize(57_000_000L))
        assertEquals("512 KB", formatModelSize(512_000L))
        assertEquals("Tamanho indisponível", formatModelSize(0L))
    }

    @Test
    fun todayViewModel_updatesAcousticModeAndWpmRangeFromPreferences() {
        val viewModel = TodayViewModel()
        viewModel.updatePreferences(
            UserPreferences(
                defaultDurationSec = 300,
                activeModelId = null,
                targetWpmMin = 120,
                targetWpmMax = 160,
                reduceMotion = true,
            ),
        )

        val state = viewModel.uiState.value
        assertEquals(300, state.defaultDurationSec)
        assertEquals("05:00", formatDurationMmSs(state.defaultDurationSec))
        assertTrue(state.isAcousticOnlyMode)
        assertTrue(state.reduceMotion)
        assertEquals("Faixa de referência: 120–160 palavras/min", state.targetWpmRangeLabel)
    }
}
