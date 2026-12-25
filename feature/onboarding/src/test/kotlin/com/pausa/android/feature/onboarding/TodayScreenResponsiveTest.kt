package com.pausa.android.feature.onboarding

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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.PausaBottomBar
import com.pausa.android.core.design.components.PausaTab
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.SessionMode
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
class TodayScreenResponsiveTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun todayScreen_at200PercentFontScale_stacksMetricRowsVerticallyWithoutClipping() {
        val state =
            TodayUiState(
                defaultDurationSec = 180,
                currentGoal =
                    GoalPreset.PAUSE_BETWEEN_IDEAS.toGoal(
                        id = "goal-1",
                        createdAtUtcMs = 1_700_000_000_000L,
                        wpmMin = 120,
                        wpmMax = 160,
                    ),
                lastSession =
                    LastSessionSummary(
                        id = "session-1",
                        mode = SessionMode.FREE_SPEECH,
                        durationActiveMs = 125_000L,
                        wpmGlobal = 142.0,
                        isAcousticOnly = false,
                        qualityState = QualityState.GOOD,
                        createdAtUtcMs = 1_700_000_000_000L,
                    ),
                isAcousticOnlyMode = false,
                reduceMotion = false,
            )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                PausaTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                        TodayScreen(
                            state = state,
                            onStartSession = {},
                            onOpenLastSession = {},
                            onOpenGoalSettings = {},
                        )
                    }
                }
            }
        }

        // NextTrainingCard: "Fala livre" and "03:00" stack vertically at 200% font scale.
        val nextTitleBounds = composeRule.onAllNodesWithText("Fala livre")[0].getUnclippedBoundsInRoot()
        val nextDurationBounds = composeRule.onNodeWithText("03:00").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected 03:00 (${nextDurationBounds.top}) to stack below Fala livre (${nextTitleBounds.bottom})",
            nextDurationBounds.top >= nextTitleBounds.bottom - 1.dp,
        )
        assertTrue("Expected 03:00 to fit within 360dp width", nextDurationBounds.right <= 360.dp)

        composeRule
            .onNodeWithText("Iniciar treino")
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)

        // LastSessionCard: duration and WPM metric stack vertically without horizontal overflow.
        composeRule.onNodeWithText("142 palavras/min").performScrollTo().assertIsDisplayed()
        val lastDurationBounds = composeRule.onNodeWithText("02:05").getUnclippedBoundsInRoot()
        val metricBounds = composeRule.onNodeWithText("142 palavras/min").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected WPM metric (${metricBounds.top}) to stack below duration (${lastDurationBounds.bottom})",
            metricBounds.top >= lastDurationBounds.bottom - 1.dp,
        )
        assertTrue("Expected WPM metric to fit within 360dp width", metricBounds.right <= 360.dp)
        assertNoTextOverflow("142 palavras/min")
    }

    @Test
    fun pausaBottomBar_at200PercentFontScaleOn360dp_displaysAllTabsWithoutEllipsis() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f),
            ) {
                PausaTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 160.dp)) {
                        PausaBottomBar(
                            selected = PausaTab.HISTORY,
                            onSelect = {},
                        )
                    }
                }
            }
        }

        PausaTab.entries.forEach { tab ->
            val node = composeRule.onNodeWithText(tab.label)
            node.assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue(
                "Expected tab '${tab.label}' (${bounds.right}) to fit within 360dp width",
                bounds.right <= 360.dp,
            )
            assertNoTextOverflow(tab.label)
        }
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
