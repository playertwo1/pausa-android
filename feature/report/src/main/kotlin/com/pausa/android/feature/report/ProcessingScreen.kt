package com.pausa.android.feature.report

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
    errorMessage: String? = null,
    failedStage: ProcessingStage? = null,
    isAcousticFallbackFailure: Boolean = false,
    onRetry: (() -> Unit)? = null,
    showCancelDialog: Boolean? = null,
    onShowCancelDialogChange: ((Boolean) -> Unit)? = null,
) {
    var internalShowCancelDialog by rememberSaveable { mutableStateOf(false) }
    val isCancelDialogVisible = showCancelDialog ?: internalShowCancelDialog
    val setCancelDialogVisible: (Boolean) -> Unit = { visible ->
        if (onShowCancelDialogChange != null) {
            onShowCancelDialogChange(visible)
        } else {
            internalShowCancelDialog = visible
        }
    }

    val isError = !errorMessage.isNullOrBlank()
    val effectiveFailedStage = if (isError) (failedStage ?: activeStage) else null
    val clampedProgress = progress?.coerceIn(0f, 1f)

    val subtitleText =
        when {
            isError && isAcousticFallbackFailure ->
                "Falha na análise local. Sua gravação continua salva neste aparelho."
            isError ->
                "Falha na transcrição local. Sua gravação continua salva neste aparelho."
            else -> statusMessage
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Md),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
                IconButton(
                    onClick = { setCancelDialogVisible(true) },
                    modifier = Modifier.size(PausaSpacing.MinTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Voltar e cancelar análise",
                        tint = PausaColors.TextSecondary,
                    )
                }
                Text(
                    text = "Análise local",
                    style = MaterialTheme.typography.headlineLarge,
                    color = PausaColors.TextPrimary,
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = PausaColors.TextSecondary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            if (isError) {
                PausaStatusBanner(
                    title =
                        if (isAcousticFallbackFailure) {
                            "Não foi possível concluir a análise acústica"
                        } else {
                            "Não foi possível transcrever o áudio"
                        },
                    message = errorMessage!!,
                    severity = BannerSeverity.ERROR,
                )
            } else {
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
            }

            PausaCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md)) {
                    Text(
                        text = "Etapas do processamento",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = PausaColors.TextPrimary,
                    )
                    val stages = ProcessingStage.entries
                    val referenceStage = effectiveFailedStage ?: activeStage
                    stages.forEachIndexed { index, stage ->
                        val isDone = stage.ordinal < referenceStage.ordinal
                        val isFailed = effectiveFailedStage == stage
                        val isCurrent = !isError && stage == activeStage
                        StageRow(
                            label = stage.label,
                            isDone = isDone,
                            isCurrent = isCurrent,
                            isFailed = isFailed,
                        )
                        if (index < stages.lastIndex) {
                            HorizontalDivider(
                                thickness = PausaSpacing.BorderWidth,
                                color = PausaColors.BorderSubtle,
                            )
                        }
                    }
                }
            }

            PausaStatusBanner(
                title = "Seu áudio permanece neste aparelho",
                message =
                    if (isError) {
                        "Nenhuma gravação é descartada sem sua confirmação."
                    } else {
                        "A detecção de pausas e a transcrição acontecem localmente, sem envio para servidores externos."
                    },
                severity = BannerSeverity.INFO,
            )
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Lg))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
        ) {
            if (isError) {
                PausaPrimaryButton(
                    text = "Tentar novamente",
                    onClick = { onRetry?.invoke() },
                    enabled = onRetry != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!isAcousticFallbackFailure) {
                    PausaSecondaryButton(
                        text = "Usar só acústico",
                        onClick = onUseAcousticOnly,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(
                    onClick = { setCancelDialogVisible(true) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Cancelar ou manter incompleta",
                        style = MaterialTheme.typography.labelLarge,
                        color = PausaColors.TextSecondary,
                    )
                }
            } else {
                PausaPrimaryButton(
                    text = "Usar só acústico",
                    onClick = onUseAcousticOnly,
                    modifier = Modifier.fillMaxWidth(),
                )
                PausaSecondaryButton(
                    text = "Cancelar",
                    onClick = { setCancelDialogVisible(true) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (isCancelDialogVisible) {
        AlertDialog(
            onDismissRequest = { setCancelDialogVisible(false) },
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
                        setCancelDialogVisible(false)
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
                        onClick = { setCancelDialogVisible(false) },
                    ) {
                        Text(
                            text = "Continuar",
                            color = PausaColors.TextSecondary,
                        )
                    }
                    TextButton(
                        onClick = {
                            setCancelDialogVisible(false)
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
    isFailed: Boolean = false,
) {
    val icon =
        when {
            isFailed -> Icons.Outlined.ErrorOutline
            isDone -> Icons.Outlined.CheckCircle
            isCurrent -> Icons.Outlined.Sync
            else -> Icons.Outlined.RadioButtonUnchecked
        }
    val iconTint =
        when {
            isFailed -> PausaColors.CoralError
            isDone -> PausaColors.MintAccent
            isCurrent -> PausaColors.TextPrimary
            else -> PausaColors.TextSecondary
        }
    val labelColor =
        when {
            isFailed || isDone || isCurrent -> PausaColors.TextPrimary
            else -> PausaColors.TextSecondary
        }
    val stateText =
        when {
            isFailed -> "Falhou"
            isDone -> "Concluída"
            isCurrent -> "Em andamento"
            else -> "Aguardando"
        }
    val stateColor =
        when {
            isFailed -> PausaColors.CoralError
            isDone -> PausaColors.MintAccent
            else -> PausaColors.TextSecondary
        }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = "$label: $stateText",
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style =
                MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isCurrent || isFailed) FontWeight.SemiBold else FontWeight.Normal,
                ),
            color = labelColor,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stateText,
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isFailed || isDone) FontWeight.SemiBold else FontWeight.Medium,
                ),
            color = stateColor,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun ProcessingFailurePreview() {
    PausaTheme {
        ProcessingScreen(
            progress = null,
            activeStage = ProcessingStage.TRANSCRIBING,
            errorMessage = "O modelo local encontrou uma falha. Você pode tentar novamente ou gerar o relatório apenas com métricas acústicas.",
            failedStage = ProcessingStage.TRANSCRIBING,
            onRetry = {},
            onUseAcousticOnly = {},
            onKeepIncomplete = {},
            onDiscardSession = {},
        )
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
