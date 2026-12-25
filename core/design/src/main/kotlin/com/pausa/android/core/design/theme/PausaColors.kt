package com.pausa.android.core.design.theme

import androidx.compose.ui.graphics.Color

/**
 * Tokens de cor do sistema visual AMOLED do Pausa (docs/SPEC.md §7.1 e design.md).
 * A cor nunca deve ser o único portador de significado: combine sempre com ícone e texto.
 */
object PausaColors {
    val Background = Color(0xFF080909)
    val Surface = Color(0xFF141718)
    val SurfaceElevated = Color(0xFF1B2021)
    val BorderSubtle = Color(0xFF262D2E)

    val TextPrimary = Color(0xFFF1F3EF)
    val TextSecondary = Color(0xFFA8B1AE)

    val MintAccent = Color(0xFF63D8AC)
    val OnMint = Color(0xFF081410)

    val AmberWarning = Color(0xFFE9BC72)
    val CoralError = Color(0xFFF28B8C)

    // Variantes translúcidas discretas para anéis, fundos de banner e estados desabilitados
    val MintSubtleContainer = Color(0xFF13261F)
    val AmberSubtleContainer = Color(0xFF251E12)
    val CoralSubtleContainer = Color(0xFF261617)
    val DisabledContainer = Color(0xFF1D2122)
    val DisabledContent = Color(0xFF68716F)
}
