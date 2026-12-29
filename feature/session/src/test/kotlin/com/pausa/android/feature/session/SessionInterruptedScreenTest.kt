package com.pausa.android.feature.session

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pausa.android.core.design.theme.PausaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionInterruptedScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun discardAndNewSession_requireConfirmationWhenRecoverableAudioExists() {
        var discardCalls = 0
        var newSessionCalls = 0

        composeRule.setContent {
            PausaTheme {
                SessionInterruptedScreen(
                    interruptionReason = "Sessão interrompida ao sair do aplicativo",
                    elapsedActiveMs = 45_000L,
                    onAnalyzePartial = {},
                    onDiscard = { discardCalls++ },
                    onNewSession = { newSessionCalls++ },
                )
            }
        }

        composeRule
            .onNodeWithText("Nenhuma gravação é descartada sem sua confirmação.", substring = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Tapping Descartar sessão opens confirmation dialog instead of discarding immediately
        composeRule.onNodeWithText("Descartar sessão").performScrollTo().performClick()
        assertEquals(0, discardCalls)
        composeRule.onNodeWithText("Descartar trecho gravado?").assertIsDisplayed()

        // Confirm discard
        composeRule.onNodeWithText("Descartar").performClick()
        assertEquals(1, discardCalls)

        // Tapping Novo ensaio also opens confirmation dialog
        composeRule.onNodeWithText("Novo ensaio").performScrollTo().performClick()
        assertEquals(0, newSessionCalls)
        composeRule.onNodeWithText("Descartar trecho gravado?").assertIsDisplayed()
        composeRule.onNodeWithText("Descartar e novo ensaio").performClick()
        assertEquals(1, newSessionCalls)
    }

    @Test
    fun discardAndNewSession_bypassDialogWhenNoRecoverableAudio() {
        var discardCalls = 0
        var newSessionCalls = 0

        composeRule.setContent {
            PausaTheme {
                SessionInterruptedScreen(
                    interruptionReason = "Permissão revogada",
                    elapsedActiveMs = 0L,
                    onAnalyzePartial = {},
                    onDiscard = { discardCalls++ },
                    onNewSession = { newSessionCalls++ },
                )
            }
        }

        composeRule.onNodeWithText("Descartar sessão").performScrollTo().performClick()
        assertEquals(1, discardCalls)

        composeRule.onNodeWithText("Novo ensaio").performScrollTo().performClick()
        assertEquals(1, newSessionCalls)
    }
}
