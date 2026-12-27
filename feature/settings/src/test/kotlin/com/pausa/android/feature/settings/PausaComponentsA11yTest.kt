package com.pausa.android.core.design

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaBottomBar
import com.pausa.android.core.design.components.PausaCheckboxRow
import com.pausa.android.core.design.components.PausaPulseRings
import com.pausa.android.core.design.components.PausaRadioRow
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.components.PausaSwitchRow
import com.pausa.android.core.design.components.PausaTab
import com.pausa.android.core.design.theme.PausaTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class PausaComponentsA11yTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun statusBanner_dynamicLiveRegionAndDismissActionWork() {
        var dismissed = false
        composeRule.setContent {
            PausaTheme {
                PausaStatusBanner(
                    title = "Erro ao exportar",
                    message = "Não foi possível salvar o arquivo.",
                    severity = BannerSeverity.ERROR,
                    liveRegion = LiveRegionMode.Assertive,
                    onDismiss = { dismissed = true },
                )
            }
        }

        composeRule
            .onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive),
            ).assertIsDisplayed()

        composeRule
            .onNodeWithText("Fechar")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(dismissed)
    }

    @Test
    fun reusableSwitchRadioCheckboxRows_exposeAccessibleSemanticsAndTouchTargets() {
        var switched = false
        var radioSelected = false
        var checked = false

        composeRule.setContent {
            PausaTheme {
                Column(modifier = Modifier.selectableGroup()) {
                    PausaSwitchRow(
                        title = "Reduzir movimento",
                        subtitle = "Usa indicador discreto",
                        checked = switched,
                        onCheckedChange = { switched = it },
                    )
                    PausaRadioRow(
                        title = "24 horas",
                        selected = radioSelected,
                        onClick = { radioSelected = true },
                    )
                    PausaCheckboxRow(
                        title = "Incluir transcrição",
                        checked = checked,
                        onCheckedChange = { checked = it },
                    )
                }
            }
        }

        composeRule
            .onNodeWithText("Reduzir movimento")
            .assertIsOff()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(switched)

        composeRule
            .onNodeWithText("24 horas")
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(radioSelected)

        composeRule
            .onNodeWithText("Incluir transcrição")
            .assertIsOff()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(checked)
    }

    @Test
    fun bottomBar_hasSelectableGroupAndSelectedTab() {
        composeRule.setContent {
            PausaTheme {
                PausaBottomBar(selected = PausaTab.HISTORY, onSelect = {})
            }
        }

        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
            .assertIsDisplayed()
        composeRule.onNodeWithText("Histórico").assertIsSelected()
    }

    @Test
    fun pulseRings_honorsSystemAnimatorDurationScaleZero() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        try {
            composeRule.setContent {
                PausaTheme {
                    PausaPulseRings(
                        bpm = 45,
                        active = true,
                        paused = false,
                        reduceMotion = false,
                        pulseTick = 1L,
                        modifier = Modifier.size(120.dp),
                    )
                }
            }

            composeRule
                .onNodeWithContentDescription("Pulso visual discreto, 45 BPM")
                .assertIsDisplayed()
        } finally {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }
}
