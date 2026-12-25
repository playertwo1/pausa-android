package com.pausa.android.feature.report

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme
import kotlin.math.roundToInt

/**
 * S07 — Análise local / Processando (SPEC §2.1, §7.2, §7.3, AC12).
 * Exibe progresso determinado (0..1) ou indeterminado quando [progress] é null.
 */
@Composable
fun ProcessingScreen(
    progress: Float?,
    onUseAcousticOnly: () -> Unit,
    onKeepIncomplete: () -> Unit,
    onDiscardSession: () -> Unit,
    modifier: Modifier = Modifier,
    activeStage: ProcessingStage = ProcessingStage.TRANSCRIBING,
    statusMessage: String = activeStage.label,
) {
    var showCancelDialog by rememberSaveable { mutableStateOf(false) }
    val clampedProgress = progress?.coerceIn(0f, 1f)

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Lg),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
                Text(
                    text = "Análise local",
                    style = MaterialTheme.typography.headlineLarge,
                    color = PausaColors.TextPrimary,
                )
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = PausaColors.TextSecondary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = PausaSpacing.Md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
            ) {
                if (clampedProgress != null) {
                    CircularProgressIndicator(
                        progress = { clampedProgress },
                        modifier =
                            Modifier
                                .size(96.dp)
                                .semantics {
                                    contentDescription = "Progresso da análise: ${(clampedProgress * 100).roundToInt()} por cento"
                                },
                        color = PausaColors.MintAccent,
                        trackColor = PausaColors.BorderSubtle,
                        strokeWidth = 6.dp,
                        strokeCap = StrokeCap.Round,
                    )
                    Text(
                        text = "${(clampedProgress * 100).roundToInt()}%",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = PausaColors.MintAccent,
                    )
                    LinearProgressIndicator(
                        progress = { clampedProgress },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                        color = PausaColors.MintAccent,
                        trackColor = PausaColors.BorderSubtle,
                        strokeCap = StrokeCap.Round,
                    )
                } else {
                    CircularProgressIndicator(
                        modifier =
                            Modifier
                                .size(96.dp)
                                .semantics {
                                    contentDescription = "Analisando áudio localmente, progresso indeterminado"
                                },
                        color = PausaColors.MintAccent,
                        trackColor = PausaColors.BorderSubtle,
                        strokeWidth = 6.dp,
                        strokeCap = StrokeCap.Round,
                    )
                    Text(
                        text = "Calculando...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextSecondary,
                    )
                }
            }

            PausaCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md)) {
                    Text(
                        text = "Etapas do processamento",
                        style = MaterialTheme.typography.labelMedium,
                        color = PausaColors.TextSecondary,
                    )
                    ProcessingStage.entries.forEach { stage ->
                        val isDone = stage.ordinal < activeStage.ordinal
                        val isCurrent = stage == activeStage
                        StageRow(
                            label = stage.label,
                            isDone = isDone,
                            isCurrent = isCurrent,
                        )
                    }
                }
            }

            PausaStatusBanner(
                title = "Seu áudio permanece neste aparelho",
                message = "A detecção de pausas e a transcrição acontecem localmente, sem envio para servidores externos.",
                severity = BannerSeverity.INFO,
            )
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Lg))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
        ) {
            PausaPrimaryButton(
                text = "Usar só acústico",
                onClick = onUseAcousticOnly,
                modifier = Modifier.fillMaxWidth(),
            )
            PausaSecondaryButton(
                text = "Cancelar",
                onClick = { showCancelDialog = true },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            containerColor = PausaColors.SurfaceElevated,
            titleContentColor = PausaColors.TextPrimary,
            textContentColor = PausaColors.TextSecondary,
            title = {
                Text(
                    text = "Cancelar análise?",
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            text = {
                Text(
                    text = "Nenhum resultado falso será criado. Você pode manter a sessão marcada como incompleta para retomar depois ou descartar esta gravação.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelDialog = false
                        onKeepIncomplete()
                    },
                ) {
                    Text(
                        text = "Manter incompleta",
                        color = PausaColors.MintAccent,
                    )
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
                    TextButton(
                        onClick = { showCancelDialog = false },
                    ) {
                        Text(
                            text = "Continuar",
                            color = PausaColors.TextSecondary,
                        )
                    }
                    TextButton(
                        onClick = {
                            showCancelDialog = false
                            onDiscardSession()
                        },
                    ) {
                        Text(
                            text = "Descartar",
                            color = PausaColors.CoralError,
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun StageRow(
    label: String,
    isDone: Boolean,
    isCurrent: Boolean,
) {
    val icon =
        when {
            isDone -> Icons.Outlined.CheckCircle
            isCurrent -> Icons.Outlined.Sync
            else -> Icons.Outlined.RadioButtonUnchecked
        }
    val tint =
        when {
            isDone -> PausaColors.MintAccent
            isCurrent -> PausaColors.TextPrimary
            else -> PausaColors.TextSecondary
        }
    val stateText =
        when {
            isDone -> "Concluída"
            isCurrent -> "Em andamento"
            else -> "Aguardando"
        }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "$label: $stateText",
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style =
                    MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                color = tint,
            )
            Text(
                text = stateText,
                style = MaterialTheme.typography.bodySmall,
                color = PausaColors.TextSecondary,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun ProcessingIndeterminatePreview() {
    PausaTheme {
        ProcessingScreen(
            progress = null,
            activeStage = ProcessingStage.TRANSCRIBING,
            onUseAcousticOnly = {},
            onKeepIncomplete = {},
            onDiscardSession = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun ProcessingDeterminatePreview() {
    PausaTheme {
        ProcessingScreen(
            progress = 0.64f,
            activeStage = ProcessingStage.TRANSCRIBING,
            onUseAcousticOnly = {},
            onKeepIncomplete = {},
            onDiscardSession = {},
        )
    }
}
