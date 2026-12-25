package com.pausa.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.feature.onboarding.TodayScreen
import com.pausa.android.feature.onboarding.TodayUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class InsetOwnershipTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun scaffoldConsumeWindowInsets_preventsDoubleSystemBarPaddingOnChildScreens() {
        var childTopPx by mutableIntStateOf(-1)
        var expectedTopPx by mutableIntStateOf(-1)

        composeRule.setContent {
            val density = LocalDensity.current
            expectedTopPx = with(density) { 40.dp.toPx().roundToInt() }
            PausaTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 800.dp)) {
                    Scaffold(
                        contentWindowInsets = WindowInsets(top = 40.dp, bottom = 24.dp),
                    ) { innerPadding ->
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                                    .consumeWindowInsets(innerPadding),
                        ) {
                            TodayScreen(
                                state = TodayUiState(),
                                onStartSession = {},
                                onOpenLastSession = {},
                                modifier =
                                    Modifier
                                        .statusBarsPadding()
                                        .onGloballyPositioned { coords ->
                                            childTopPx = coords.positionInRoot().y.roundToInt()
                                        },
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(
            "Expected top inset to be applied exactly once via Scaffold + consumeWindowInsets",
            expectedTopPx,
            childTopPx,
        )
    }
}
