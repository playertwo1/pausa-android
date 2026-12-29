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
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaActionDialog
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaDialogAction
import com.pausa.android.core.design.components.PausaDialogActionTone
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTextStyles
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.format.formatDurationMsMmSs

enum class InterruptedExitIntent {
    BACK_TO_TODAY,
    DISCARD_TO_TODAY,
    NEW_SESSION,
}

/**
 * S14 — Erros e interrupção.
 * Distingue claramente uma interrupção técnica ou de permissão de uma pausa voluntária.
 * Exibe motivo acionável em português (nunca stacktrace), tempo capturado recuperável
 * e opções explícitas para analisar trecho, descartar ou iniciar novo ensaio.
 */
@Composable
fun SessionInterruptedScreen(
    interruptionReason: String?,
    elapsedActiveMs: Long,
    onAnalyzePartial: () -> Unit,
    onDiscard: () -> Unit,
    onNewSession: () -> Unit,
    modifier: Modifier = Modifier,
    pendingExitIntent: InterruptedExitIntent? = null,
    onPendingExitIntentChange: ((InterruptedExitIntent?) -> Unit)? = null,
) {
    val safeReason = sanitizeInterruptionReason(interruptionReason)
    val capturedTimeFormatted = formatDurationMsMmSs(elapsedActiveMs)
    val hasRecoverableAudio = elapsedActiveMs > 0L

    var internalPendingExitIntent by rememberSaveable { mutableStateOf<InterruptedExitIntent?>(null) }
    val activeExitIntent =
        if (onPendingExitIntentChange != null) pendingExitIntent else internalPendingExitIntent
    val setPendingExitIntent: (InterruptedExitIntent?) -> Unit = { intent ->
        if (onPendingExitIntentChange != null) {
            onPendingExitIntentChange(intent)
        } else {
            internalPendingExitIntent = intent
        }
    }

    val handleDiscardClick: () -> Unit = {
        if (hasRecoverableAudio) {
            setPendingExitIntent(InterruptedExitIntent.DISCARD_TO_TODAY)
        } else {
            onDiscard()
        }
    }
    val handleNewSessionClick: () -> Unit = {
        if (hasRecoverableAudio) {
            setPendingExitIntent(InterruptedExitIntent.NEW_SESSION)
        } else {
            onNewSession()
        }
    }

    AdaptiveSessionScaffold(modifier = modifier) { metrics ->
        when {
            metrics.isLandscape -> {
                AdaptiveTwoPaneLayout(
                    leftWeight = 1.2f,
                    rightWeight = 0.8f,
                    verticalPadding = PausaSpacing.Md,
                    verticalAlignment = Alignment.Top,
                    leftHorizontalAlignment = Alignment.Start,
                    rightHorizontalAlignment = Alignment.Start,
                    leftVerticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
                    rightVerticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm, Alignment.CenterVertically),
                    leftPane = {
                        InterruptedDetailsContent(
                            safeReason = safeReason,
                            capturedTimeFormatted = capturedTimeFormatted,
                            hasRecoverableAudio = hasRecoverableAudio,
                        )
                        Spacer(modifier = Modifier.height(PausaSpacing.Sm))
                    },
                    rightPane = {
                        InterruptedRecoveryActions(
                            hasRecoverableAudio = hasRecoverableAudio,
                            onAnalyzePartial = onAnalyzePartial,
                            onNewSession = handleNewSessionClick,
                            onDiscard = handleDiscardClick,
                        )
                    },
                )
            }

            metrics.isCompactPortrait -> {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(
                                horizontal = PausaSpacing.ScreenHorizontalPadding,
                                vertical = PausaSpacing.Lg,
                            ),
                    verticalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
                ) {
                    InterruptedDetailsContent(
                        safeReason = safeReason,
                        capturedTimeFormatted = capturedTimeFormatted,
                        hasRecoverableAudio = hasRecoverableAudio,
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                    ) {
                        InterruptedRecoveryActions(
                            hasRecoverableAudio = hasRecoverableAudio,
                            onAnalyzePartial = onAnalyzePartial,
                            onNewSession = handleNewSessionClick,
                            onDiscard = handleDiscardClick,
                        )
                    }
                }
            }

            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(
                                    horizontal = PausaSpacing.ScreenHorizontalPadding,
                                    vertical = PausaSpacing.Lg,
                                ),
                        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
                    ) {
                        InterruptedDetailsContent(
                            safeReason = safeReason,
                            capturedTimeFormatted = capturedTimeFormatted,
                            hasRecoverableAudio = hasRecoverableAudio,
                        )
                        Spacer(modifier = Modifier.height(PausaSpacing.Sm))
                    }

                    // Ações de recuperação
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = PausaSpacing.ScreenHorizontalPadding,
                                    vertical = PausaSpacing.Md,
                                ),
                        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                    ) {
                        InterruptedRecoveryActions(
                            hasRecoverableAudio = hasRecoverableAudio,
                            onAnalyzePartial = onAnalyzePartial,
                            onNewSession = handleNewSessionClick,
                            onDiscard = handleDiscardClick,
                        )
                    }
                }
            }
        }
    }

    if (hasRecoverableAudio && activeExitIntent != null) {
        val isNewSession = activeExitIntent == InterruptedExitIntent.NEW_SESSION
        PausaActionDialog(
            title = "Descartar trecho gravado?",
            message =
                if (isNewSession) {
                    "Iniciar um novo ensaio descarta permanentemente o trecho capturado de $capturedTimeFormatted. Você pode analisar esse trecho antes de sair."
                } else {
                    "Sair agora descarta permanentemente o trecho capturado de $capturedTimeFormatted. Você pode analisar esse trecho antes de sair."
                },
            onDismissRequest = { setPendingExitIntent(null) },
            actions =
                listOf(
                    PausaDialogAction(
                        label = "Analisar trecho",
                        tone = PausaDialogActionTone.PRIMARY,
                        onClick = {
                            setPendingExitIntent(null)
                            onAnalyzePartial()
                        },
                    ),
                    PausaDialogAction(
                        label = "Cancelar",
                        tone = PausaDialogActionTone.NEUTRAL,
                        onClick = { setPendingExitIntent(null) },
                    ),
                    PausaDialogAction(
                        label = if (isNewSession) "Descartar e novo ensaio" else "Descartar",
                        tone = PausaDialogActionTone.DESTRUCTIVE,
                        onClick = {
                            setPendingExitIntent(null)
                            if (isNewSession) {
                                onNewSession()
                            } else {
                                onDiscard()
                            }
                        },
                    ),
                ),
        )
    }
}

@Composable
private fun InterruptedDetailsContent(
    safeReason: String,
    capturedTimeFormatted: String,
    hasRecoverableAudio: Boolean,
) {
    // Título distinto da pausa voluntária
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
    ) {
        Icon(
            imageVector = Icons.Outlined.WarningAmber,
            contentDescription = "Interrupção",
            tint = PausaColors.CoralError,
            modifier = Modifier.size(32.dp),
        )
        Text(
            text = "Sessão interrompida",
            style = MaterialTheme.typography.headlineMedium,
            color = PausaColors.TextPrimary,
            modifier = Modifier.semantics { heading() },
        )
    }

    // Motivo acionável
    PausaStatusBanner(
        title = safeReason,
        message = "Esta não é uma pausa manual. A sessão foi marcada como incompleta.",
        severity = BannerSeverity.ERROR,
    )

    // Tempo capturado recuperável
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "TEMPO CAPTURADO",
            style = MaterialTheme.typography.labelMedium,
            color = PausaColors.TextSecondary,
        )
        Spacer(modifier = Modifier.height(PausaSpacing.Xs))
        Text(
            text = capturedTimeFormatted,
            style = PausaTextStyles.MetricValueStyle,
            color = PausaColors.TextPrimary,
            modifier =
                Modifier.semantics {
                    contentDescription = "Tempo capturado: $capturedTimeFormatted"
                },
        )
        Spacer(modifier = Modifier.height(PausaSpacing.Xs))
        Text(
            text =
                if (hasRecoverableAudio) {
                    "O trecho capturado pode ser analisado localmente ou descartado. Nenhuma gravação é descartada sem sua confirmação."
                } else {
                    "Nenhum trecho utilizável foi capturado antes da interrupção."
                },
            style = MaterialTheme.typography.bodyMedium,
            color = PausaColors.TextSecondary,
        )
    }

    // Aviso explícito de não retomada automática
    PausaStatusBanner(
        title = "Microfone desligado",
        message = "A gravação não será retomada automaticamente.",
        severity = BannerSeverity.WARNING,
    )
}

@Composable
private fun InterruptedRecoveryActions(
    hasRecoverableAudio: Boolean,
    onAnalyzePartial: () -> Unit,
    onNewSession: () -> Unit,
    onDiscard: () -> Unit,
) {
    if (hasRecoverableAudio) {
        PausaPrimaryButton(
            text = "Analisar trecho",
            onClick = onAnalyzePartial,
            modifier = Modifier.fillMaxWidth(),
        )
        PausaSecondaryButton(
            text = "Novo ensaio",
            onClick = onNewSession,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        PausaPrimaryButton(
            text = "Novo ensaio",
            onClick = onNewSession,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    PausaSecondaryButton(
        text = "Descartar sessão",
        onClick = onDiscard,
        isDestructive = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun SessionInterruptedPreview() {
    PausaTheme {
        SessionInterruptedScreen(
            interruptionReason = "Microfone indisponível",
            elapsedActiveMs = 52_000L,
            onAnalyzePartial = {},
            onDiscard = {},
            onNewSession = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun SessionInterruptedEmptyPreview() {
    PausaTheme {
        SessionInterruptedScreen(
            interruptionReason = "Permissão revogada",
            elapsedActiveMs = 0L,
            onAnalyzePartial = {},
            onDiscard = {},
            onNewSession = {},
        )
    }
}
