package com.pausa.android

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import com.pausa.android.core.audio.SessionControllerSnapshot
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.feature.report.ReviewScreen
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Compose UI regression tests verifying that high-frequency 50 Hz recording snapshots and
 * 31.25 Hz playback position ticks do not recompose root/parent scopes.
 */
class RecompositionRegressionTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun recordingSnapshots_doNotRecomposeRootOrNavHostScopes() {
        val snapshotFlow =
            MutableStateFlow(
                SessionControllerSnapshot(
                    state = SessionState.RECORDING,
                    durationActiveMs = 0L,
                ),
            )
        var rootCompositions = 0
        var navHostCompositions = 0
        val flagTransitions = mutableListOf<Boolean>()
        val routeSyncCalls = mutableListOf<SessionState>()

        composeTestRule.setContent {
            KeepScreenOnEffect(
                snapshotFlow = snapshotFlow,
                onKeepScreenOnChanged = { flagTransitions.add(it) },
            )
            SideEffect { rootCompositions++ }
            PausaTheme {
                SessionRouteSynchronizer(
                    snapshotFlow = snapshotFlow,
                    lastReportSessionId = null,
                    onSyncRoute = { state, _ -> routeSyncCalls.add(state) },
                )
                SideEffect { navHostCompositions++ }
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(1, rootCompositions)
        assertEquals(1, navHostCompositions)
        assertEquals(listOf(true), flagTransitions)
        assertEquals(listOf(SessionState.RECORDING), routeSyncCalls)

        for (i in 1..50) {
            snapshotFlow.value =
                snapshotFlow.value.copy(
                    durationActiveMs = i * 20L,
                    currentLevelNormalized = (i % 10) / 10f,
                    recentAmplitudes = List(60) { ((i + it) % 10) / 10f },
                    pulseTick = i.toLong(),
                )
            composeTestRule.waitForIdle()
        }

        assertEquals(1, rootCompositions)
        assertEquals(1, navHostCompositions)
        assertEquals(listOf(SessionState.RECORDING), routeSyncCalls)
    }

    @Test
    fun reviewPlaybackTicks_doNotRecomposeParentWhileUpdatingProgressIndicator() {
        val positionFlow = MutableStateFlow(68_000L)
        var hostCompositions = 0
        val detail = sampleReviewDetail()

        composeTestRule.setContent {
            SideEffect { hostCompositions++ }
            PausaTheme {
                ReviewScreen(
                    detail = detail,
                    isPlaying = true,
                    playbackPositionMsFlow = positionFlow,
                    onSaveRevision = { _, _ -> },
                    onBack = {},
                )
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(1, hostCompositions)

        val progressMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        val initialRange =
            composeTestRule
                .onNode(progressMatcher)
                .fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0f, initialRange.current, 0.01f)

        for (tick in 1..30) {
            positionFlow.value = 68_000L + tick * 150L
            composeTestRule.waitForIdle()
        }

        assertEquals(
            "30 playback position ticks must not recompose ReviewScreen parent scope",
            1,
            hostCompositions,
        )

        val finalRange: ProgressBarRangeInfo =
            composeTestRule
                .onNode(progressMatcher)
                .fetchSemanticsNode()
                .config[SemanticsProperties.ProgressBarRangeInfo]
        assertTrue(
            "Expected progress indicator to advance smoothly, got ${finalRange.current}",
            finalRange.current > 0.8f,
        )
    }

    private fun sampleReviewDetail(): SessionDetail =
        SessionDetail(
            session =
                Session(
                    id = "s-review-test",
                    createdAtUtcMs = 1_766_500_000_000L,
                    mode = SessionMode.FREE_SPEECH,
                    durationActiveMs = 180_000L,
                    speechMs = 120_000L,
                    status = SessionStatus.REVIEW,
                    metricsVersion = "1.0.0",
                    qualityState = QualityState.GOOD,
                ),
            audioAsset =
                AudioAsset(
                    id = "audio-1",
                    privateRelativePath = "private_audio/test.pcm.enc",
                    codec = "pcm_s16le",
                    sampleRate = 16_000,
                    channels = 1,
                    numSamples = 16_000L * 180L,
                    encrypted = true,
                    sizeBytes = 16_000L * 180L * 2L,
                    status = "ACTIVE",
                ),
            segments = emptyList(),
            latestTranscript =
                TranscriptRevision(
                    id = "tr-1",
                    sessionId = "s-review-test",
                    revision = 1,
                    origin = TranscriptOrigin.ASR_AUTO,
                    rawText = "A proposta busca reduzir o prazo, né, mantendo a qualidade esperada.",
                    modelId = "local-model-example",
                    createdAtUtcMs = 1_766_500_000_000L,
                ),
            speechIntervals = emptyList(),
            metrics = emptyList(),
            fillers =
                listOf(
                    FillerEvent(
                        id = "f1",
                        sessionId = "s-review-test",
                        transcriptId = "tr-1",
                        tokenStart = 6,
                        tokenEnd = 6,
                        startMs = 70_000L,
                        endMs = 71_000L,
                        label = "né",
                        state = FillerState.CANDIDATE,
                        source = FillerSource.AUTO_RULE,
                    ),
                ),
            tip = null,
        )
}
