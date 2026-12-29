package com.pausa.android.feature.session

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.model.SessionState

/**
 * S05 — Tela imersiva de contagem regressiva, ensaio e pausa voluntária.
 * SEM barra inferior de navegação (SPEC §7.1, §7.4).
 *
 * - Durante `COUNTDOWN`: contagem 3, 2, 1 e botão `Cancelar`.
 * - Durante `RECORDING`: indicador `● Gravando`, `Microfone ativo`, timer tabular
 *   com leitura acessível sob demanda (sem liveRegion automático a cada segundo),
 *   `PausaPulseRings` quando habilitado, `PausaWaveformBars` apenas com amostras reais,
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
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.state) {
        if (uiState.state != SessionState.RECORDING && uiState.state != SessionState.USER_PAUSED) {
            showDiscardDialog = false
        }
    }

    AdaptiveSessionScaffold(modifier = modifier) { metrics ->
        when (uiState.state) {
            SessionState.COUNTDOWN -> {
                CountdownContent(
                    uiState = uiState,
                    metrics = metrics,
                    onCancel = onCancelCountdown,
                )
            }
            SessionState.USER_PAUSED -> {
                PausedContent(
                    uiState = uiState,
                    metrics = metrics,
                    onResume = onResume,
                    onStop = onStop,
                    onRequestDiscard = { showDiscardDialog = true },
                )
            }
            SessionState.RECORDING -> {
                RecordingContent(
                    uiState = uiState,
                    metrics = metrics,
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
        DiscardSessionDialog(
            onDismiss = { showDiscardDialog = false },
            onConfirmDiscard = {
                showDiscardDialog = false
                onDiscard()
            },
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
