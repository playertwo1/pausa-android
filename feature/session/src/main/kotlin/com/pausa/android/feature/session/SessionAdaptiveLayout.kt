package com.pausa.android.feature.session

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaPulseRings
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing

internal data class SessionViewportMetrics(
    val isLandscape: Boolean,
    val availableHeight: Dp,
    val fontScale: Float,
) {
    val isCompactPortrait: Boolean
        get() = !isLandscape && (availableHeight < 640.dp || fontScale >= 1.5f)

    val stackPortraitActions: Boolean
        get() = fontScale >= 1.5f

    fun resolveCountdownRingSize(): Dp =
        when {
            isLandscape && availableHeight < 400.dp -> 88.dp
            isLandscape -> 128.dp
            fontScale >= 1.5f || availableHeight < 600.dp -> 120.dp
            else -> 200.dp
        }

    fun resolveActiveRingSize(): Dp =
        resolveActiveRingSize(
            isLandscape = isLandscape,
            availableHeight = availableHeight,
            fontScale = fontScale,
        )

    fun resolveMetronomeRingSize(): Dp =
        when {
            isLandscape && availableHeight < 340.dp -> 80.dp
            isLandscape && availableHeight < 420.dp -> 104.dp
            isLandscape -> 132.dp
            fontScale >= 1.5f -> 120.dp
            else -> 180.dp
        }
}

internal fun resolveActiveRingSize(
    isLandscape: Boolean,
    availableHeight: Dp,
    fontScale: Float,
): Dp =
    when {
        isLandscape && availableHeight < 400.dp -> 72.dp
        isLandscape && availableHeight < 480.dp -> 96.dp
        isLandscape -> 128.dp
        fontScale >= 1.5f -> 108.dp
        else -> 196.dp
    }

@Composable
internal fun AdaptiveSessionScaffold(
    modifier: Modifier = Modifier,
    content: @Composable (SessionViewportMetrics) -> Unit,
) {
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background),
    ) {
        val metrics =
            SessionViewportMetrics(
                isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp,
                availableHeight = maxHeight,
                fontScale = LocalDensity.current.fontScale,
            )
        content(metrics)
    }
}

@Composable
internal fun AdaptiveTwoPaneLayout(
    modifier: Modifier = Modifier,
    leftWeight: Float = 1f,
    rightWeight: Float = 1f,
    verticalPadding: Dp = PausaSpacing.Md,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    leftHorizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    rightHorizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    leftVerticalArrangement: Arrangement.Vertical = Arrangement.Center,
    rightVerticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(PausaSpacing.Md, Alignment.CenterVertically),
    leftPane: @Composable ColumnScope.() -> Unit,
    rightPane: @Composable ColumnScope.() -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = verticalPadding),
        verticalAlignment = verticalAlignment,
        horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
    ) {
        Column(
            modifier =
                Modifier
                    .weight(leftWeight)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
            horizontalAlignment = leftHorizontalAlignment,
            verticalArrangement = leftVerticalArrangement,
            content = leftPane,
        )
        Column(
            modifier =
                Modifier
                    .weight(rightWeight)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
            horizontalAlignment = rightHorizontalAlignment,
            verticalArrangement = rightVerticalArrangement,
            content = rightPane,
        )
    }
}

@Composable
internal fun SessionControlBar(
    primaryText: String,
    onPrimaryClick: () -> Unit,
    secondaryText: String,
    onSecondaryClick: () -> Unit,
    destructiveText: String,
    onDestructiveClick: () -> Unit,
    stackActions: Boolean,
    modifier: Modifier = Modifier,
    primaryIcon: ImageVector? = null,
    secondaryIcon: ImageVector? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
    ) {
        if (stackActions) {
            PausaPrimaryButton(
                text = primaryText,
                onClick = onPrimaryClick,
                icon = primaryIcon,
                modifier = Modifier.fillMaxWidth(),
            )
            PausaSecondaryButton(
                text = secondaryText,
                onClick = onSecondaryClick,
                icon = secondaryIcon,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
            ) {
                PausaPrimaryButton(
                    text = primaryText,
                    onClick = onPrimaryClick,
                    icon = primaryIcon,
                    modifier = Modifier.weight(1f),
                )
                PausaSecondaryButton(
                    text = secondaryText,
                    onClick = onSecondaryClick,
                    icon = secondaryIcon,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        PausaSecondaryButton(
            text = destructiveText,
            onClick = onDestructiveClick,
            isDestructive = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun SessionPulseVisual(
    bpm: Int,
    active: Boolean,
    paused: Boolean,
    reduceMotion: Boolean,
    pulseTick: Long,
    ringSize: Dp,
    modifier: Modifier = Modifier,
    centerOverlay: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        PausaPulseRings(
            bpm = bpm,
            active = active,
            paused = paused,
            reduceMotion = reduceMotion,
            pulseTick = pulseTick,
            modifier = Modifier.size(ringSize),
        )
        centerOverlay?.invoke()
    }
}
