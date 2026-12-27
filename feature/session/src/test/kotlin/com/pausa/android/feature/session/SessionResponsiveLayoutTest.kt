package com.pausa.android.feature.session

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.model.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w800dp-h800dp-xhdpi")
class SessionResponsiveLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun sessionConfigScreen_at200PercentFontScale_wrapsDurationChipsWithoutClipping() {
        var selectedDuration = 180

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                PausaTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                        SessionConfigScreen(
                            config = SessionConfigState(durationSec = selectedDuration),
                            onSelectDuration = { selectedDuration = it },
                            onTopicChange = {},
                            onOpenGoal = {},
                            onOpenMetronome = {},
                            onStartSession = {},
                            onBack = {},
                        )
                    }
                }
            }
        }

        val labels = listOf("60s (1m)", "180s (3m)", "300s (5m)")
        val bounds =
            labels.map { label ->
                val node = composeRule.onNodeWithText(label)
                node.assertIsDisplayed()
                assertNoTextOverflow(label)
                val rect = node.getUnclippedBoundsInRoot()
                assertTrue("Expected '$label' to fit within 360dp width", rect.right <= 360.dp)
                rect
            }

        // At 200% font scale on 360dp width, FlowRow wraps chips across multiple rows.
        val distinctRows = bounds.map { it.top.value.toInt() / 10 }.distinct()
        assertTrue(
            "Expected duration chips to wrap onto multiple rows at 200% scale, tops=${bounds.map { it.top }}",
            distinctRows.size >= 2,
        )

        composeRule.onNodeWithText("300s (5m)").performClick()
        assertEquals(300, selectedDuration)

        composeRule
            .onNodeWithText("Iniciar sessão")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun sessionRunScreen_countdown_at200PercentAndLandscape_keepsCancelReachable() {
        var cancelled = false

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                PausaTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        SessionRunScreen(
                            uiState =
                                SessionRunUiState(
                                    state = SessionState.COUNTDOWN,
                                    countdownSec = 3,
                                    metronomeEnabled = true,
                                    metronomeBpm = 45,
                                    reduceMotion = true,
                                ),
                            onCancelCountdown = { cancelled = true },
                            onPause = {},
                            onResume = {},
                            onStop = {},
                            onDiscard = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("3").assertIsDisplayed()
        composeRule
            .onNodeWithText("Cancelar")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(cancelled)
    }

    @Test
    fun sessionRunScreen_recordingPortraitAt200Percent_stacksPauseAboveStop() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                PausaTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                        SessionRunScreen(
                            uiState =
                                SessionRunUiState(
                                    state = SessionState.RECORDING,
                                    elapsedActiveMs = 12_000L,
                                    durationLimitSec = 180,
                                    amplitudes = listOf(0.2f, 0.5f, 0.8f, 0.4f),
                                    metronomeEnabled = true,
                                    metronomeBpm = 45,
                                    reduceMotion = true,
                                    microphoneActive = true,
                                ),
                            onCancelCountdown = {},
                            onPause = {},
                            onResume = {},
                            onStop = {},
                            onDiscard = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("02:48").assertIsDisplayed()
        val pauseBounds = composeRule.onNodeWithText("Pausar").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stopBounds = composeRule.onNodeWithText("Encerrar").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue(
            "Expected Encerrar (${stopBounds.top}) to stack below Pausar (${pauseBounds.bottom}) at 200% font scale",
            stopBounds.top >= pauseBounds.bottom - 1.dp,
        )
        assertTrue("Expected Encerrar to fit within 800dp height", stopBounds.bottom <= 800.dp)
        assertNoTextOverflow("Pausar")
        assertNoTextOverflow("Encerrar")
    }

    @Test
    fun sessionRunScreen_recordingCompactLandscape_usesTwoPaneWithShrunkRings() {
        composeRule.setContent {
            PausaTheme {
                Box(modifier = Modifier.size(width = 800.dp, height = 360.dp)) {
                    SessionRunScreen(
                        uiState =
                            SessionRunUiState(
                                state = SessionState.RECORDING,
                                elapsedActiveMs = 78_000L,
                                durationLimitSec = 180,
                                amplitudes = listOf(0.2f, 0.5f, 0.8f, 0.4f),
                                metronomeEnabled = true,
                                metronomeBpm = 45,
                                reduceMotion = true,
                                microphoneActive = true,
                            ),
                        onCancelCountdown = {},
                        onPause = {},
                        onResume = {},
                        onStop = {},
                        onDiscard = {},
                    )
                }
            }
        }

        val timerBounds = composeRule.onNodeWithText("01:42").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stopBounds = composeRule.onNodeWithText("Encerrar").assertIsDisplayed().getUnclippedBoundsInRoot()
        val ringsBounds =
            composeRule
                .onNodeWithContentDescription("Pulso visual discreto, 45 BPM")
                .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected side-by-side two-pane layout with Encerrar (${stopBounds.left}) to the right of timer (${timerBounds.right})",
            stopBounds.left > timerBounds.right,
        )
        assertTrue(
            "Expected pulse rings to shrink first on 360dp-tall landscape, got height=${ringsBounds.bottom - ringsBounds.top}",
            (ringsBounds.bottom - ringsBounds.top) <= 80.dp,
        )
        assertTrue("Expected Encerrar to remain within 360dp viewport height", stopBounds.bottom <= 360.dp)
    }

    @Test
    fun sessionRunScreen_pausedCompactLandscape_usesTwoPaneWithShrunkRings() {
        composeRule.setContent {
            PausaTheme {
                Box(modifier = Modifier.size(width = 800.dp, height = 360.dp)) {
                    SessionRunScreen(
                        uiState =
                            SessionRunUiState(
                                state = SessionState.USER_PAUSED,
                                elapsedActiveMs = 78_000L,
                                durationLimitSec = 180,
                                metronomeEnabled = true,
                                metronomeBpm = 45,
                                reduceMotion = true,
                                microphoneActive = false,
                            ),
                        onCancelCountdown = {},
                        onPause = {},
                        onResume = {},
                        onStop = {},
                        onDiscard = {},
                    )
                }
            }
        }

        val timerBounds = composeRule.onNodeWithText("01:42").assertIsDisplayed().getUnclippedBoundsInRoot()
        val resumeBounds = composeRule.onNodeWithText("Retomar").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stopBounds = composeRule.onNodeWithText("Encerrar").assertIsDisplayed().getUnclippedBoundsInRoot()
        val ringsBounds =
            composeRule
                .onNodeWithContentDescription("Pulso pausado, 45 BPM")
                .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected Retomar (${resumeBounds.left}) on right pane beside timer (${timerBounds.right})",
            resumeBounds.left > timerBounds.right,
        )
        assertTrue(
            "Expected paused pulse rings to shrink in 360dp landscape, got ${ringsBounds.bottom - ringsBounds.top}",
            (ringsBounds.bottom - ringsBounds.top) <= 80.dp,
        )
        assertTrue("Expected Encerrar within 360dp viewport height", stopBounds.bottom <= 360.dp)
    }

    @Test
    fun metronomeScreen_compactLandscape_usesTwoPaneWithShrunkRingsAndReachableApply() {
        var appliedBpm = 0

        composeRule.setContent {
            PausaTheme {
                Box(modifier = Modifier.size(width = 800.dp, height = 360.dp)) {
                    MetronomeScreen(
                        initialBpm = 45,
                        initialEnabled = true,
                        initialReduceMotion = true,
                        onApply = { bpm, _, _ -> appliedBpm = bpm },
                        onBack = {},
                    )
                }
            }
        }

        val ringsBounds =
            composeRule
                .onNodeWithContentDescription("Pulso visual discreto, 45 BPM")
                .assertIsDisplayed()
                .getUnclippedBoundsInRoot()
        val bpmBounds = composeRule.onNodeWithText("45 BPM").assertIsDisplayed().getUnclippedBoundsInRoot()
        val applyNode = composeRule.onNodeWithText("Aplicar")
        applyNode.performScrollTo().assertIsDisplayed()
        val applyBounds = applyNode.getUnclippedBoundsInRoot()

        assertTrue(
            "Expected two-pane layout with Aplicar (${applyBounds.left}) on right of BPM (${bpmBounds.right})",
            applyBounds.left > bpmBounds.right,
        )
        assertTrue(
            "Expected Metronome pulse rings to shrink in 360dp landscape, got ${ringsBounds.bottom - ringsBounds.top}",
            (ringsBounds.bottom - ringsBounds.top) <= 96.dp,
        )

        applyNode.performClick()
        assertEquals(45, appliedBpm)
    }

    @Test
    fun sessionInterruptedScreen_compactLandscapeAndPortrait200Percent_keepsBannersAndActionsReadable() {
        var analyzed = false

        composeRule.setContent {
            PausaTheme {
                Box(modifier = Modifier.size(width = 800.dp, height = 360.dp)) {
                    SessionInterruptedScreen(
                        interruptionReason = "Microfone indisponível",
                        elapsedActiveMs = 52_000L,
                        onAnalyzePartial = { analyzed = true },
                        onDiscard = {},
                        onNewSession = {},
                    )
                }
            }
        }

        val titleBounds = composeRule.onNodeWithText("Sessão interrompida").assertIsDisplayed().getUnclippedBoundsInRoot()
        val analyzeNode = composeRule.onNodeWithText("Analisar trecho")
        val analyzeBounds = analyzeNode.assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue(
            "Expected two-pane layout in landscape with recovery actions (${analyzeBounds.left}) beside details (${titleBounds.right})",
            analyzeBounds.left > titleBounds.right,
        )
        composeRule.onNodeWithText("Microfone indisponível").assertIsDisplayed()
        composeRule.onNodeWithText("00:52").performScrollTo().assertIsDisplayed()

        analyzeNode.performClick()
        assertTrue(analyzed)
    }

    @Test
    fun sessionInterruptedScreen_compactPortraitAt200Percent_scrollsRecoveryActionsCleanly() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                PausaTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 600.dp)) {
                        SessionInterruptedScreen(
                            interruptionReason = "Microfone indisponível",
                            elapsedActiveMs = 52_000L,
                            onAnalyzePartial = {},
                            onDiscard = {},
                            onNewSession = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Sessão interrompida").assertIsDisplayed()
        composeRule.onNodeWithText("00:52").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Analisar trecho").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Novo ensaio").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Descartar sessão").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sessionRunScreen_pausedPortraitAt200Percent_stacksResumeAboveStop() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                PausaTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                        SessionRunScreen(
                            uiState =
                                SessionRunUiState(
                                    state = SessionState.USER_PAUSED,
                                    elapsedActiveMs = 45_000L,
                                    durationLimitSec = 180,
                                    metronomeEnabled = true,
                                    metronomeBpm = 45,
                                    reduceMotion = true,
                                    microphoneActive = false,
                                ),
                            onCancelCountdown = {},
                            onPause = {},
                            onResume = {},
                            onStop = {},
                            onDiscard = {},
                        )
                    }
                }
            }
        }

        val resumeBounds = composeRule.onNodeWithText("Retomar").assertIsDisplayed().getUnclippedBoundsInRoot()
        val stopBounds = composeRule.onNodeWithText("Encerrar").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            "Expected Encerrar (${stopBounds.top}) to stack below Retomar (${resumeBounds.bottom}) at 200% font scale",
            stopBounds.top >= resumeBounds.bottom - 1.dp,
        )
    }

    @Test
    fun sessionRunScreen_discardDialog_confirmAndCancelLifecycle() {
        var discarded = false

        composeRule.setContent {
            PausaTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                    SessionRunScreen(
                        uiState =
                            SessionRunUiState(
                                state = SessionState.RECORDING,
                                elapsedActiveMs = 10_000L,
                                durationLimitSec = 180,
                                reduceMotion = true,
                                microphoneActive = true,
                            ),
                        onCancelCountdown = {},
                        onPause = {},
                        onResume = {},
                        onStop = {},
                        onDiscard = { discarded = true },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Descartar").performClick()
        composeRule.onNodeWithText("Descartar ensaio?").assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()
        assertFalse(discarded)

        composeRule.onNodeWithText("Descartar").performClick()
        composeRule.onNodeWithText("Descartar ensaio?").assertIsDisplayed()
        composeRule.onAllNodesWithText("Descartar")[1].performClick()
        assertTrue(discarded)
    }

    @Test
    fun sessionRunScreen_transitionalStates_showExpectedLabelAndCancel() {
        var cancelled = false

        composeRule.setContent {
            PausaTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                    SessionRunScreen(
                        uiState =
                            SessionRunUiState(
                                state = SessionState.ANALYZING,
                                reduceMotion = true,
                            ),
                        onCancelCountdown = { cancelled = true },
                        onPause = {},
                        onResume = {},
                        onStop = {},
                        onDiscard = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Analisando áudio…").assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()
        assertTrue(cancelled)
    }

    @Test
    fun resolveActiveRingSize_coversAllViewportBranches() {
        assertEquals(72.dp, resolveActiveRingSize(isLandscape = true, availableHeight = 360.dp, fontScale = 1.0f))
        assertEquals(96.dp, resolveActiveRingSize(isLandscape = true, availableHeight = 440.dp, fontScale = 1.0f))
        assertEquals(128.dp, resolveActiveRingSize(isLandscape = true, availableHeight = 520.dp, fontScale = 1.0f))
        assertEquals(108.dp, resolveActiveRingSize(isLandscape = false, availableHeight = 800.dp, fontScale = 1.6f))
        assertEquals(196.dp, resolveActiveRingSize(isLandscape = false, availableHeight = 800.dp, fontScale = 1.0f))
    }

    @Test
    fun sessionConfigScreen_whenMicPermissionBlocked_showsInlineBannerAndOpenSettingsCta() {
        var openedSettings = false
        var started = false

        composeRule.setContent {
            PausaTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                    SessionConfigScreen(
                        config =
                            SessionConfigState(
                                durationSec = 180,
                                micPermissionBlocked = true,
                            ),
                        onSelectDuration = {},
                        onTopicChange = {},
                        onOpenGoal = {},
                        onOpenMetronome = {},
                        onStartSession = { started = true },
                        onOpenAppSettings = { openedSettings = true },
                        onBack = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("Microfone bloqueado").assertIsDisplayed()
        composeRule.onNodeWithText("Abrir Ajustes").assertIsDisplayed().performClick()
        assertTrue(openedSettings)
        assertFalse(started)
    }

    private fun assertNoTextOverflow(text: String) {
        val node = composeRule.onNodeWithText(text).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        val getLayout = node.config.getOrElseNullable(SemanticsActions.GetTextLayoutResult) { null }
        getLayout?.action?.invoke(results)
        assertTrue("Expected TextLayoutResult for '$text'", results.isNotEmpty())
        val layout = results.first()
        val lastLine = (layout.lineCount - 1).coerceAtLeast(0)
        assertFalse(
            "Expected '$text' not to ellipsize (lines=${layout.lineCount}, size=${layout.size})",
            layout.isLineEllipsized(lastLine),
        )
        assertFalse(
            "Expected '$text' not to clip vertically (lines=${layout.lineCount}, size=${layout.size})",
            layout.didOverflowHeight,
        )
        for (line in 0 until layout.lineCount) {
            val lineWidth = layout.getLineRight(line) - layout.getLineLeft(line)
            assertTrue(
                "Expected line $line of '$text' to fit inside boxWidth=${layout.size.width} (lineWidth=$lineWidth)",
                lineWidth <= layout.size.width + 1f,
            )
        }
        assertTrue(
            "Expected all characters of '$text' to be laid out (end=${layout.getLineEnd(lastLine)}, len=${text.length})",
            layout.getLineEnd(lastLine) == text.length,
        )
    }
}
