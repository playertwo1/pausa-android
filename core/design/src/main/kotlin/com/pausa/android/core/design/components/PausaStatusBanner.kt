package com.pausa.android.core.design.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing

enum class BannerSeverity {
    INFO,
    WARNING,
    ERROR,
}

/**
 * Banner de status acessível: sempre acompanha ícone + título + mensagem,
 * nunca dependendo apenas da cor para comunicar severidade.
 *
 * Passe [liveRegion] apenas para banners dinâmicos de feedback (ex.: erro ou confirmação
 * recém-disparados); banners estáticos devem permanecer sem `liveRegion`.
 */
@Composable
fun PausaStatusBanner(
    title: String,
    message: String,
    severity: BannerSeverity,
    modifier: Modifier = Modifier,
    liveRegion: LiveRegionMode? = null,
    onDismiss: (() -> Unit)? = null,
    dismissLabel: String = "Fechar",
) {
    val accentColor: Color
    val containerColor: Color
    val icon: ImageVector

    when (severity) {
        BannerSeverity.INFO -> {
            accentColor = PausaColors.MintAccent
            containerColor = PausaColors.MintSubtleContainer
            icon = Icons.Outlined.Info
        }
        BannerSeverity.WARNING -> {
            accentColor = PausaColors.AmberWarning
            containerColor = PausaColors.AmberSubtleContainer
            icon = Icons.Outlined.WarningAmber
        }
        BannerSeverity.ERROR -> {
            accentColor = PausaColors.CoralError
            containerColor = PausaColors.CoralSubtleContainer
            icon = Icons.Outlined.ErrorOutline
        }
    }

    val bannerModifier =
        if (liveRegion != null) {
            modifier
                .fillMaxWidth()
                .semantics { this.liveRegion = liveRegion }
        } else {
            modifier.fillMaxWidth()
        }

    Surface(
        modifier = bannerModifier,
        shape = RoundedCornerShape(PausaSpacing.BannerRadius),
        color = containerColor,
        border = BorderStroke(PausaSpacing.BorderWidth, accentColor.copy(alpha = 0.4f)),
    ) {
        Column(modifier = Modifier.padding(PausaSpacing.Md)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription =
                        when (severity) {
                            BannerSeverity.INFO -> "Informação"
                            BannerSeverity.WARNING -> "Aviso"
                            BannerSeverity.ERROR -> "Erro"
                        },
                    tint = accentColor,
                    modifier =
                        Modifier
                            .padding(top = 2.dp)
                            .size(20.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = accentColor,
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextPrimary,
                    )
                }
            }
            if (onDismiss != null) {
                Spacer(modifier = Modifier.height(PausaSpacing.Xs))
                TextButton(
                    onClick = onDismiss,
                    modifier =
                        Modifier
                            .align(Alignment.End)
                            .heightIn(min = PausaSpacing.MinTouchTarget),
                ) {
                    Text(
                        text = dismissLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = accentColor,
                    )
                }
            }
        }
    }
}
