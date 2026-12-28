package com.pausa.android.core.design.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTextStyles

@Composable
fun PausaCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(PausaSpacing.CardRadius),
        color = if (elevated) PausaColors.SurfaceElevated else PausaColors.Surface,
        contentColor = PausaColors.TextPrimary,
        border = BorderStroke(PausaSpacing.BorderWidth, PausaColors.BorderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(PausaSpacing.Md),
            content = content,
        )
    }
}

/**
 * Cartão de métrica. Quando [value] é null, exibe explicitamente "Indisponível"
 * e o motivo em âmbar, nunca exibindo "0" como substituto.
 */
@Composable
fun PausaMetricCard(
    label: String,
    value: String?,
    unit: String? = null,
    unavailableReason: String? = null,
    onClickInfo: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    PausaCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = PausaColors.TextSecondary,
                modifier = Modifier.weight(1f),
            )
            if (onClickInfo != null) {
                IconButton(
                    onClick = onClickInfo,
                    modifier = Modifier.size(PausaSpacing.MinTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Detalhes sobre $label",
                        tint = PausaColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Xs))

        if (value == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = "Métrica indisponível",
                    tint = PausaColors.AmberWarning,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Indisponível",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PausaColors.AmberWarning,
                )
            }
            if (!unavailableReason.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(PausaSpacing.Xs))
                Text(
                    text = unavailableReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.AmberWarning,
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = value,
                    style = PausaTextStyles.MetricValueStyle,
                    color = PausaColors.TextPrimary,
                )
                if (!unit.isNullOrBlank()) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextSecondary,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
        }
    }
}
