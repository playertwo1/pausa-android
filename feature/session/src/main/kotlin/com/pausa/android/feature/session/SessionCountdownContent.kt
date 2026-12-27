package com.pausa.android.feature.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTextStyles

@Composable
internal fun CountdownContent(
    uiState: SessionRunUiState,
    metrics: SessionViewportMetrics,
    onCancel: () -> Unit,
) {
    val count = uiState.countdownSec.coerceAtLeast(1)
    val ringSize = metrics.resolveCountdownRingSize()

    if (metrics.isLandscape) {
        AdaptiveTwoPaneLayout(
            leftPane = {
                if (uiState.metronomeEnabled) {
                    SessionPulseVisual(
                        bpm = uiState.sanitizedBpm,
                        active = true,
                        paused = false,
                        reduceMotion = uiState.reduceMotion,
                        pulseTick = uiState.pulseTick,
                        ringSize = ringSize,
                    ) {
                        Text(
                            text = count.toString(),
                            style = PausaTextStyles.TimerStyle.copy(fontSize = 72.sp, lineHeight = 80.sp),
                            color = PausaColors.TextPrimary,
                        )
                    }
                } else {
                    Text(
                        text = count.toString(),
                        style = PausaTextStyles.TimerStyle.copy(fontSize = 72.sp, lineHeight = 80.sp),
                        color = PausaColors.TextPrimary,
                    )
                }
            },
            rightPane = {
                Text(
                    text = "Prepare-se",
                    style = MaterialTheme.typography.headlineMedium,
                    color = PausaColors.TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "A gravação começará em $count ${if (count == 1) "segundo" else "segundos"}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PausaColors.TextSecondary,
                    textAlign = TextAlign.Center,
                )
                SessionTopicPill(topic = uiState.topic)
                PausaSecondaryButton(
                    text = "Cancelar",
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        )
    } else {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md, Alignment.CenterVertically),
            ) {
                Text(
                    text = "Prepare-se",
                    style = MaterialTheme.typography.headlineMedium,
                    color = PausaColors.TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Iniciando fala livre",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PausaColors.TextSecondary,
                    textAlign = TextAlign.Center,
                )
                if (!uiState.topic.isNullOrBlank()) {
                    SessionTopicPill(topic = uiState.topic)
                }

                Box(
                    modifier = Modifier.padding(vertical = PausaSpacing.Md),
                    contentAlignment = Alignment.Center,
                ) {
                    if (uiState.metronomeEnabled) {
                        SessionPulseVisual(
                            bpm = uiState.sanitizedBpm,
                            active = true,
                            paused = false,
                            reduceMotion = uiState.reduceMotion,
                            pulseTick = uiState.pulseTick,
                            ringSize = ringSize,
                        ) {
                            Text(
                                text = count.toString(),
                                style = PausaTextStyles.TimerStyle.copy(fontSize = 84.sp, lineHeight = 92.sp),
                                color = PausaColors.TextPrimary,
                            )
                        }
                    } else {
                        Text(
                            text = count.toString(),
                            style = PausaTextStyles.TimerStyle.copy(fontSize = 84.sp, lineHeight = 92.sp),
                            color = PausaColors.TextPrimary,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(PausaSpacing.Md))

            PausaSecondaryButton(
                text = "Cancelar",
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
