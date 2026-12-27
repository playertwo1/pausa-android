package com.pausa.android.core.design.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PausaDarkColorScheme =
    darkColorScheme(
        primary = PausaColors.MintAccent,
        onPrimary = PausaColors.OnMint,
        primaryContainer = PausaColors.MintSubtleContainer,
        onPrimaryContainer = PausaColors.MintAccent,
        secondary = PausaColors.TextSecondary,
        onSecondary = PausaColors.Background,
        secondaryContainer = PausaColors.SurfaceElevated,
        onSecondaryContainer = PausaColors.TextPrimary,
        tertiary = PausaColors.AmberWarning,
        onTertiary = PausaColors.OnMint,
        tertiaryContainer = PausaColors.AmberSubtleContainer,
        onTertiaryContainer = PausaColors.AmberWarning,
        background = PausaColors.Background,
        onBackground = PausaColors.TextPrimary,
        surface = PausaColors.Surface,
        onSurface = PausaColors.TextPrimary,
        surfaceVariant = PausaColors.SurfaceElevated,
        onSurfaceVariant = PausaColors.TextSecondary,
        surfaceContainerLowest = PausaColors.Background,
        surfaceContainerLow = PausaColors.Surface,
        surfaceContainer = PausaColors.Surface,
        surfaceContainerHigh = PausaColors.SurfaceElevated,
        surfaceContainerHighest = PausaColors.SurfaceElevated,
        outline = PausaColors.BorderSubtle,
        outlineVariant = PausaColors.BorderSubtle,
        error = PausaColors.CoralError,
        onError = PausaColors.OnMint,
        errorContainer = PausaColors.CoralSubtleContainer,
        onErrorContainer = PausaColors.CoralError,
    )

private val PausaShapes =
    Shapes(
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(PausaSpacing.ButtonRadius),
        large = RoundedCornerShape(PausaSpacing.CardRadius),
    )

@Composable
fun PausaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PausaDarkColorScheme,
        typography = PausaTypography,
        shapes = PausaShapes,
        content = content,
    )
}
