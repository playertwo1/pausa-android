package com.pausa.android.feature.session

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTextStyles
import com.pausa.android.core.domain.model.SessionState

@Composable
internal fun SessionTopicPill(
    topic: String?,
    modifier: Modifier = Modifier,
) {
    val trimmed = topic?.trim().orEmpty()
    if (trimmed.isEmpty()) return

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = PausaColors.Surface,
        border = BorderStroke(PausaSpacing.BorderWidth, PausaColors.BorderSubtle),
    ) {
        Text(
            text = "Tema: $trimmed",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = PausaColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
internal fun SessionTimerBlock(
    formattedTime: String,
    caption: String,
) {
    // Sem liveRegion: leitura acessível sob demanda no TalkBack, sem anúncio a cada segundo (SPEC §7.4).
    Column(
        modifier =
            Modifier.semantics(mergeDescendants = true) {
                contentDescription = "Tempo $caption: $formattedTime"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = formattedTime,
            style = PausaTextStyles.TimerStyle,
            color = PausaColors.TextPrimary,
        )
        Spacer(modifier = Modifier.height(PausaSpacing.Xs))
        Text(
            text = caption,
            style = MaterialTheme.typography.bodyMedium,
            color = PausaColors.TextSecondary,
        )
    }
}

@Composable
internal fun TransitionalContent(
    uiState: SessionRunUiState,
    onCancel: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text =
                when (uiState.state) {
                    SessionState.PREPARING -> "Preparando microfone…"
                    SessionState.FINALIZING -> "Finalizando gravação…"
                    SessionState.ANALYZING -> "Analisando áudio…"
                    else -> "Aguarde…"
                },
            style = MaterialTheme.typography.titleLarge,
            color = PausaColors.TextPrimary,
        )
        Spacer(modifier = Modifier.height(PausaSpacing.Lg))
        PausaSecondaryButton(
            text = "Cancelar",
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun DiscardSessionDialog(
    onDismiss: () -> Unit,
    onConfirmDiscard: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PausaColors.SurfaceElevated,
        titleContentColor = PausaColors.TextPrimary,
        textContentColor = PausaColors.TextSecondary,
        title = {
            Text(
                text = "Descartar ensaio?",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Text(
                text = "A gravação atual será descartada e nenhuma sessão será salva.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
            ) {
                Text(
                    text = "Cancelar",
                    color = PausaColors.TextPrimary,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirmDiscard,
                modifier = Modifier.heightIn(min = PausaSpacing.MinTouchTarget),
            ) {
                Text(
                    text = "Descartar",
                    color = PausaColors.CoralError,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
    )
}
