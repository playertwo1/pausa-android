package com.pausa.android.feature.session

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaPulseRings
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaWaveformBars
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTextStyles
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.format.formatDurationMsMmSs
import com.pausa.android.core.domain.model.SessionState

/**
 * S05 — Tela imersiva de contagem regressiva, ensaio e pausa voluntária.
 * SEM barra inferior de navegação (SPEC §7.1, §7.4).
 *
 * - Durante `COUNTDOWN`: contagem 3, 2, 1 e botão `Cancelar`.
 * - Durante `RECORDING`: indicador `● Gravando`, `Microfone ativo`, timer tabular
 *   com leitura acessível sob demanda (sem liveRegion automático a cada segundo),
 *   [PausaPulseRings] quando habilitado, [PausaWaveformBars] apenas com amostras reais,
 *   e NUNCA exibe WPM falso durante a gravação.
 * - Durante `USER_PAUSED`: `II Ensaio pausado`, timer e anéis congelados,
 *   `Microfone inativo` somente quando `!microphoneActive`, e botões `Retomar` e `Encerrar`.
 */
@Composable
fun SessionRunScreen(
    uiState: SessionRunUiState,
    onCancelCountdown: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDiscardDialog by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.state) {
        if (uiState.state != SessionState.RECORDING && uiState.state != SessionState.USER_PAUSED) {
            showDiscardDialog = false
        }
    }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background),
    ) {
        val isLandscape = maxWidth > maxHeight && maxWidth >= 560.dp
        val availableHeight = maxHeight
        val fontScale = LocalDensity.current.fontScale

        when (uiState.state) {
            SessionState.COUNTDOWN -> {
                CountdownContent(
                    uiState = uiState,
                    isLandscape = isLandscape,
                    availableHeight = availableHeight,
                    fontScale = fontScale,
                    onCancel = onCancelCountdown,
                )
            }
            SessionState.USER_PAUSED -> {
                PausedContent(
                    uiState = uiState,
                    isLandscape = isLandscape,
                    availableHeight = availableHeight,
                    fontScale = fontScale,
                    onResume = onResume,
                    onStop = onStop,
                    onRequestDiscard = { showDiscardDialog = true },
                )
            }
            SessionState.RECORDING -> {
                RecordingContent(
                    uiState = uiState,
                    isLandscape = isLandscape,
                    availableHeight = availableHeight,
                    fontScale = fontScale,
                    onPause = onPause,
                    onStop = onStop,
                    onRequestDiscard = { showDiscardDialog = true },
                )
            }
            else -> {
                TransitionalContent(
                    uiState = uiState,
                    onCancel = onCancelCountdown,
                )
            }
        }
    }

    if (showDiscardDialog && (uiState.state == SessionState.RECORDING || uiState.state == SessionState.USER_PAUSED)) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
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
                    onClick = { showDiscardDialog = false },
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
                    onClick = {
                        showDiscardDialog = false
                        onDiscard()
                    },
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
}

@Composable
private fun CountdownContent(
    uiState: SessionRunUiState,
    isLandscape: Boolean,
    availableHeight: Dp,
    fontScale: Float,
    onCancel: () -> Unit,
) {
    val count = uiState.countdownSec.coerceAtLeast(1)
    val ringSize: Dp =
        when {
            isLandscape && availableHeight < 400.dp -> 88.dp
            isLandscape -> 128.dp
            fontScale >= 1.5f || availableHeight < 600.dp -> 120.dp
            else -> 200.dp
        }

    if (isLandscape) {
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (uiState.metronomeEnabled) {
                        PausaPulseRings(
                            bpm = uiState.sanitizedBpm,
                            active = true,
                            paused = false,
                            reduceMotion = uiState.reduceMotion,
                            pulseTick = uiState.pulseTick,
                            modifier = Modifier.size(ringSize),
                        )
                    }
                    Text(
                        text = count.toString(),
                        style = PausaTextStyles.TimerStyle.copy(fontSize = 72.sp, lineHeight = 80.sp),
                        color = PausaColors.TextPrimary,
                    )
                }
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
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
            }
        }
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
                        PausaPulseRings(
                            bpm = uiState.sanitizedBpm,
                            active = true,
                            paused = false,
                            reduceMotion = uiState.reduceMotion,
                            pulseTick = uiState.pulseTick,
                            modifier = Modifier.size(ringSize),
                        )
                    }
                    Text(
                        text = count.toString(),
                        style = PausaTextStyles.TimerStyle.copy(fontSize = 84.sp, lineHeight = 92.sp),
                        color = PausaColors.TextPrimary,
                    )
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

@Composable
private fun RecordingContent(
    uiState: SessionRunUiState,
    isLandscape: Boolean,
    availableHeight: Dp,
    fontScale: Float,
    onPause: () -> Unit,
    onStop: () -> Unit,
    onRequestDiscard: () -> Unit,
) {
    val formattedTime = formatDurationMsMmSs(uiState.remainingMs)
    val ringSize: Dp =
        resolveActiveRingSize(
            isLandscape = isLandscape,
            availableHeight = availableHeight,
            fontScale = fontScale,
        )
    val stackPortraitActions = fontScale >= 1.5f

    if (isLandscape) {
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                RecordingStatusHeader(uiState = uiState)
                Spacer(modifier = Modifier.height(PausaSpacing.Sm))
                SessionTimerBlock(
                    formattedTime = formattedTime,
                    caption = "restantes",
                )
                if (uiState.metronomeEnabled) {
                    Spacer(modifier = Modifier.height(PausaSpacing.Sm))
                    PausaPulseRings(
                        bpm = uiState.sanitizedBpm,
                        active = true,
                        paused = false,
                        reduceMotion = uiState.reduceMotion,
                        pulseTick = uiState.pulseTick,
                        modifier = Modifier.size(ringSize),
                    )
                }
            }

            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md, Alignment.CenterVertically),
            ) {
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
                PausaPrimaryButton(
                    text = "Pausar",
                    onClick = onPause,
                    icon = Icons.Outlined.Pause,
                    modifier = Modifier.fillMaxWidth(),
                )
                PausaSecondaryButton(
                    text = "Encerrar",
                    onClick = onStop,
                    icon = Icons.Outlined.Stop,
                    modifier = Modifier.fillMaxWidth(),
                )
                PausaSecondaryButton(
                    text = "Descartar",
                    onClick = onRequestDiscard,
                    isDestructive = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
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
                    Box(
                        modifier = Modifier.padding(vertical = PausaSpacing.Sm),
                        contentAlignment = Alignment.Center,
                    ) {
                        PausaPulseRings(
                            bpm = uiState.sanitizedBpm,
                            active = true,
                            paused = false,
                            reduceMotion = uiState.reduceMotion,
                            pulseTick = uiState.pulseTick,
                            modifier = Modifier.size(ringSize),
                        )
                    }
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

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                if (stackPortraitActions) {
                    PausaPrimaryButton(
                        text = "Pausar",
                        onClick = onPause,
                        icon = Icons.Outlined.Pause,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PausaSecondaryButton(
                        text = "Encerrar",
                        onClick = onStop,
                        icon = Icons.Outlined.Stop,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
                    ) {
                        PausaPrimaryButton(
                            text = "Pausar",
                            onClick = onPause,
                            icon = Icons.Outlined.Pause,
                            modifier = Modifier.weight(1f),
                        )
                        PausaSecondaryButton(
                            text = "Encerrar",
                            onClick = onStop,
                            icon = Icons.Outlined.Stop,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                PausaSecondaryButton(
                    text = "Descartar",
                    onClick = onRequestDiscard,
                    isDestructive = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun resolveActiveRingSize(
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

@Composable
private fun PausedContent(
    uiState: SessionRunUiState,
    isLandscape: Boolean,
    availableHeight: Dp,
    fontScale: Float,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRequestDiscard: () -> Unit,
) {
    val formattedTime = formatDurationMsMmSs(uiState.remainingMs)
    val ringSize: Dp =
        resolveActiveRingSize(
            isLandscape = isLandscape,
            availableHeight = availableHeight,
            fontScale = fontScale,
        )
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

    if (isLandscape) {
        Row(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
        ) {
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                PausedHeader(subtitle = subtitle, topic = uiState.topic)
                SessionTimerBlock(
                    formattedTime = formattedTime,
                    caption = "restantes",
                )
                PausedRings(
                    bpm = uiState.sanitizedBpm,
                    metronomeEnabled = uiState.metronomeEnabled,
                    reduceMotion = uiState.reduceMotion,
                    pulseTick = uiState.pulseTick,
                    ringSize = ringSize,
                )
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
            ) {
                if (!uiState.microphoneActive) {
                    MicInactiveIndicator()
                }
                PausaPrimaryButton(
                    text = "Retomar",
                    onClick = onResume,
                    icon = Icons.Outlined.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                )
                PausaSecondaryButton(
                    text = "Encerrar",
                    onClick = onStop,
                    icon = Icons.Outlined.Stop,
                    modifier = Modifier.fillMaxWidth(),
                )
                PausaSecondaryButton(
                    text = "Descartar",
                    onClick = onRequestDiscard,
                    isDestructive = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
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

                PausedRings(
                    bpm = uiState.sanitizedBpm,
                    metronomeEnabled = uiState.metronomeEnabled,
                    reduceMotion = uiState.reduceMotion,
                    pulseTick = uiState.pulseTick,
                    ringSize = ringSize,
                )

                if (!uiState.microphoneActive) {
                    MicInactiveIndicator()
                }
            }

            Spacer(modifier = Modifier.height(PausaSpacing.Md))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
                ) {
                    PausaPrimaryButton(
                        text = "Retomar",
                        onClick = onResume,
                        icon = Icons.Outlined.PlayArrow,
                        modifier = Modifier.weight(1f),
                    )
                    PausaSecondaryButton(
                        text = "Encerrar",
                        onClick = onStop,
                        icon = Icons.Outlined.Stop,
                        modifier = Modifier.weight(1f),
                    )
                }
                PausaSecondaryButton(
                    text = "Descartar",
                    onClick = onRequestDiscard,
                    isDestructive = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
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
private fun SessionTopicPill(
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
private fun PausedRings(
    bpm: Int,
    metronomeEnabled: Boolean,
    reduceMotion: Boolean,
    pulseTick: Long,
    ringSize: Dp,
) {
    Box(contentAlignment = Alignment.Center) {
        PausaPulseRings(
            bpm = bpm,
            active = metronomeEnabled,
            paused = true,
            reduceMotion = reduceMotion,
            pulseTick = pulseTick,
            modifier = Modifier.size(ringSize),
        )
        Icon(
            imageVector = Icons.Outlined.Pause,
            contentDescription = null,
            tint = PausaColors.MintAccent,
            modifier = Modifier.size(36.dp),
        )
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

@Composable
private fun SessionTimerBlock(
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
private fun TransitionalContent(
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

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun SessionRunRecordingPreview() {
    PausaTheme {
        SessionRunScreen(
            uiState =
                SessionRunUiState(
                    state = SessionState.RECORDING,
                    elapsedActiveMs = 78_000L,
                    durationLimitSec = 180,
                    amplitudes = listOf(0.2f, 0.45f, 0.7f, 0.35f, 0.85f, 0.5f, 0.3f, 0.65f, 0.4f),
                    metronomeEnabled = true,
                    metronomeBpm = 45,
                    microphoneActive = true,
                    topic = "Proposta comercial em 60s",
                ),
            onCancelCountdown = {},
            onPause = {},
            onResume = {},
            onStop = {},
            onDiscard = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun SessionRunPausedPreview() {
    PausaTheme {
        SessionRunScreen(
            uiState =
                SessionRunUiState(
                    state = SessionState.USER_PAUSED,
                    elapsedActiveMs = 78_000L,
                    durationLimitSec = 180,
                    metronomeEnabled = true,
                    metronomeBpm = 45,
                    microphoneActive = false,
                    topic = "Proposta comercial em 60s",
                ),
            onCancelCountdown = {},
            onPause = {},
            onResume = {},
            onStop = {},
            onDiscard = {},
        )
    }
}
