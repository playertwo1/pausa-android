package com.pausa.android.feature.report

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionKeyUnavailableReason
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewScreenPersistenceTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun fillerClassificationChangesSurviveStateRestorationAndGuardBackExit() {
        val restorationTester = StateRestorationTester(composeRule)
        var backCalls = 0
        var savedFillers: List<FillerEvent> = emptyList()

        restorationTester.setContent {
            PausaTheme {
                ReviewScreen(
                    detail = sampleDetail(),
                    onSaveRevision = { _, fillers -> savedFillers = fillers },
                    onBack = { backCalls++ },
                )
            }
        }

        // Toggle filler from CANDIDATE to REJECTED
        composeRule.onNodeWithText("Não é muleta (Rejeitar)").performScrollTo().performClick()

        // Simulate configuration change / process death restoration
        restorationTester.emulateSavedInstanceStateRestore()

        // Navigating back with unsaved changes should open confirmation dialog
        composeRule.onNodeWithContentDescription("Voltar ao relatório").performScrollTo().performClick()
        assertEquals(0, backCalls)
        composeRule.onNodeWithText("Descartar alterações?").assertIsDisplayed()

        // Continue editing and save — overridden state must still be present
        composeRule.onNodeWithText("Continuar editando").performClick()
        composeRule.onNodeWithText("Salvar revisão").performClick()
        assertEquals(1, savedFillers.size)
        assertEquals(FillerState.REJECTED, savedFillers.first().state)
        assertEquals(FillerSource.USER, savedFillers.first().source)
    }

    @Test
    fun saveErrorDisplaysInlineBannerAndRetryButton() {
        var saveAttempts = 0
        composeRule.setContent {
            PausaTheme {
                ReviewScreen(
                    detail = sampleDetail(),
                    saveState = ReviewSaveState.Error("Falha simulada ao salvar."),
                    onSaveRevision = { _, _ -> saveAttempts++ },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Falha simulada ao salvar.").assertIsDisplayed()
        composeRule.onNodeWithText("Tentar salvar novamente").performClick()
        assertEquals(1, saveAttempts)
    }

    @Test
    fun keyUnavailableScreenUsesPlainPortugueseWithoutKeystoreJargon() {
        var returned = false
        composeRule.setContent {
            PausaTheme {
                SessionDetailKeyUnavailableScreen(
                    reason = SessionKeyUnavailableReason.KEY_INVALIDATED,
                    onReturnToToday = { returned = true },
                    onDeleteSession = {},
                )
            }
        }

        composeRule.onNodeWithText("Dados criptografados ilegíveis").assertIsDisplayed()
        composeRule.onNodeWithText("Voltar para Hoje").performScrollTo().performClick()
        assertEquals(true, returned)
        assertFalse(
            keyUnavailableReasonMessagePtBr(SessionKeyUnavailableReason.KEY_INVALIDATED)
                .contains("Keystore", ignoreCase = true),
        )
        assertFalse(
            keyUnavailableReasonMessagePtBr(SessionKeyUnavailableReason.KEY_UNAVAILABLE)
                .contains("Keystore", ignoreCase = true),
        )
    }

    private fun sampleDetail(): SessionDetail =
        SessionDetail(
            session =
                Session(
                    id = "s-review-1",
                    createdAtUtcMs = 1_700_000_000_000L,
                    mode = SessionMode.FREE_SPEECH,
                    durationActiveMs = 60_000L,
                    speechMs = 45_000L,
                    status = SessionStatus.SAVED,
                    metricsVersion = "1.0.0",
                    qualityState = QualityState.GOOD,
                    isAcousticOnly = false,
                ),
            audioAsset = null,
            segments = emptyList(),
            latestTranscript =
                TranscriptRevision(
                    id = "tr-1",
                    sessionId = "s-review-1",
                    revision = 1,
                    origin = TranscriptOrigin.ASR_AUTO,
                    rawText = "Bom dia, né, vamos começar.",
                    modelId = "whisper-tiny-pt",
                    createdAtUtcMs = 1_700_000_000_000L,
                ),
            speechIntervals = emptyList(),
            metrics = emptyList(),
            fillers =
                listOf(
                    FillerEvent(
                        id = "f-1",
                        sessionId = "s-review-1",
                        transcriptId = "tr-1",
                        tokenStart = 2,
                        tokenEnd = 2,
                        startMs = 2_000L,
                        endMs = 2_300L,
                        label = "né",
                        state = FillerState.CANDIDATE,
                        source = FillerSource.AUTO_RULE,
                    ),
                ),
            tip = null,
        )
}
