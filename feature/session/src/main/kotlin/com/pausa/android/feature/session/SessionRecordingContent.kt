package com.pausa.android.feature.session

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.PausaWaveformBars
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.domain.format.formatDurationMsMmSs

@Composable
internal fun RecordingContent(
    uiState: SessionRunUiState,
    metrics: SessionViewportMetrics,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onRequestDiscard: () -> Unit,
) {
    val formattedTime = formatDurationMsMmSs(uiState.remainingMs)
    val ringSize = metrics.resolveActiveRingSize()

    if (metrics.isLandscape) {
        AdaptiveTwoPaneLayout(
            leftPane = {
                RecordingStatusHeader(uiState = uiState)
                Spacer(modifier = Modifier.height(PausaSpacing.Sm))
                SessionTimerBlock(
                    formattedTime = formattedTime,
                    caption = "restantes",
                )
                if (uiState.metronomeEnabled) {
                    Spacer(modifier = Modifier.height(PausaSpacing.Sm))
                    SessionPulseVisual(
                        bpm = uiState.sanitizedBpm,
                        active = true,
                        paused = false,
                        reduceMotion = uiState.reduceMotion,
                        pulseTick = uiState.pulseTick,
                        ringSize = ringSize,
                    )
                }
            },
            rightPane = {
                if (uiState.amplitudes.isNotEmpty()) {
                    PausaWaveformBars(
                        amplitudes = uiState.amplitudes,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                    )
                }
                if (uiState.metronomeEnabled) {
                    Text(
                        text = "Pulso ${uiState.sanitizedBpm} BPM",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
                SessionControlBar(
                    primaryText = "Pausar",
                    onPrimaryClick = onPause,
                    primaryIcon = Icons.Outlined.Pause,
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
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
            ) {
                RecordingStatusHeader(uiState = uiState)

                Spacer(modifier = Modifier.height(PausaSpacing.Xs))

                SessionTimerBlock(
                    formattedTime = formattedTime,
                    caption = "restantes",
                )

                if (uiState.metronomeEnabled) {
                    SessionPulseVisual(
                        bpm = uiState.sanitizedBpm,
                        active = true,
                        paused = false,
                        reduceMotion = uiState.reduceMotion,
                        pulseTick = uiState.pulseTick,
                        ringSize = ringSize,
                        modifier = Modifier.padding(vertical = PausaSpacing.Sm),
                    )
                }

                if (uiState.amplitudes.isNotEmpty()) {
                    PausaWaveformBars(
                        amplitudes = uiState.amplitudes,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                    )
                }

                if (uiState.metronomeEnabled) {
                    Text(
                        text = "Pulso ${uiState.sanitizedBpm} BPM · sem som",
                        style = MaterialTheme.typography.bodySmall,
                        color = PausaColors.TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            Spacer(modifier = Modifier.height(PausaSpacing.Md))

            SessionControlBar(
                primaryText = "Pausar",
                onPrimaryClick = onPause,
                primaryIcon = Icons.Outlined.Pause,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecordingStatusHeader(uiState: SessionRunUiState) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs),
        ) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.CenterVertically)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(PausaColors.CoralError),
            )
            Text(
                text = "Gravando",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = PausaColors.TextPrimary,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            if (uiState.isAcousticOnly) {
                Text(
                    text = "· Só acústico",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PausaColors.AmberWarning,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (uiState.microphoneActive) Icons.Outlined.Mic else Icons.Outlined.MicOff,
                contentDescription = null,
                tint = if (uiState.microphoneActive) PausaColors.MintAccent else PausaColors.TextSecondary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (uiState.microphoneActive) "Microfone ativo" else "Microfone inativo",
                style = MaterialTheme.typography.bodyMedium,
                color = if (uiState.microphoneActive) PausaColors.MintAccent else PausaColors.TextSecondary,
            )
        }
        if (!uiState.topic.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(PausaSpacing.Xs))
            SessionTopicPill(topic = uiState.topic)
        }
    }
}
