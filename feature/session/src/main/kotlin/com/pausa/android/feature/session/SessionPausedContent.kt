package com.pausa.android.feature.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.domain.format.formatDurationMsMmSs

@Composable
internal fun PausedContent(
    uiState: SessionRunUiState,
    metrics: SessionViewportMetrics,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRequestDiscard: () -> Unit,
) {
    val formattedTime = formatDurationMsMmSs(uiState.remainingMs)
    val ringSize = metrics.resolveActiveRingSize()
    val pulseLabel =
        if (uiState.metronomeEnabled) {
            "Fala livre · pulso visual ligado"
        } else {
            "Fala livre · pulso visual desligado"
        }
    val subtitle =
        if (uiState.isAcousticOnly) {
            "$pulseLabel · só acústico"
        } else {
            pulseLabel
        }

    if (metrics.isLandscape) {
        AdaptiveTwoPaneLayout(
            leftVerticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm, Alignment.CenterVertically),
            leftPane = {
                PausedHeader(subtitle = subtitle, topic = uiState.topic)
                SessionTimerBlock(
                    formattedTime = formattedTime,
                    caption = "restantes",
                )
                SessionPulseVisual(
                    bpm = uiState.sanitizedBpm,
                    active = uiState.metronomeEnabled,
                    paused = true,
                    reduceMotion = uiState.reduceMotion,
                    pulseTick = uiState.pulseTick,
                    ringSize = ringSize,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Pause,
                        contentDescription = null,
                        tint = PausaColors.MintAccent,
                        modifier = Modifier.size(36.dp),
                    )
                }
            },
            rightPane = {
                if (!uiState.microphoneActive) {
                    MicInactiveIndicator()
                }
                SessionControlBar(
                    primaryText = "Retomar",
                    onPrimaryClick = onResume,
                    primaryIcon = Icons.Outlined.PlayArrow,
                    secondaryText = "Encerrar",
                    onSecondaryClick = onStop,
                    secondaryIcon = Icons.Outlined.Stop,
                    destructiveText = "Descartar",
                    onDestructiveClick = onRequestDiscard,
                    stackActions = true,
                )
            },
        )
    } else {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
            ) {
                PausedHeader(subtitle = subtitle, topic = uiState.topic)

                SessionTimerBlock(
                    formattedTime = formattedTime,
                    caption = "restantes",
                )

                SessionPulseVisual(
                    bpm = uiState.sanitizedBpm,
                    active = uiState.metronomeEnabled,
                    paused = true,
                    reduceMotion = uiState.reduceMotion,
                    pulseTick = uiState.pulseTick,
                    ringSize = ringSize,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Pause,
                        contentDescription = null,
                        tint = PausaColors.MintAccent,
                        modifier = Modifier.size(36.dp),
                    )
                }

                if (!uiState.microphoneActive) {
                    MicInactiveIndicator()
                }
            }

            Spacer(modifier = Modifier.height(PausaSpacing.Md))

            SessionControlBar(
                primaryText = "Retomar",
                onPrimaryClick = onResume,
                primaryIcon = Icons.Outlined.PlayArrow,
                secondaryText = "Encerrar",
                onSecondaryClick = onStop,
                secondaryIcon = Icons.Outlined.Stop,
                destructiveText = "Descartar",
                onDestructiveClick = onRequestDiscard,
                stackActions = metrics.stackPortraitActions,
            )
        }
    }
}

@Composable
private fun PausedHeader(
    subtitle: String,
    topic: String?,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
        ) {
            Icon(
                imageVector = Icons.Outlined.Pause,
                contentDescription = null,
                tint = PausaColors.TextPrimary,
                modifier = Modifier.size(28.dp),
            )
            Text(
                text = "Ensaio pausado",
                style = MaterialTheme.typography.headlineMedium,
                color = PausaColors.TextPrimary,
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = PausaColors.TextSecondary,
        )
        if (!topic.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(PausaSpacing.Xs))
            SessionTopicPill(topic = topic)
        }
    }
}

@Composable
private fun MicInactiveIndicator() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.MicOff,
            contentDescription = null,
            tint = PausaColors.MintAccent,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = "Microfone inativo",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = PausaColors.MintAccent,
        )
    }
}
