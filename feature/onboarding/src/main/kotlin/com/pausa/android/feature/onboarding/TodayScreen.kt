package com.pausa.android.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTextStyles
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.format.formatDurationMmSs
import com.pausa.android.core.domain.format.formatDurationMsMmSs
import com.pausa.android.core.domain.format.formatModeLabel
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.targetDescription

/**
 * S03 — Hoje (SPEC §§2.1, 7.2, 7.3).
 * Primeira visita sem dados exibe estado vazio honesto, nunca números fictícios.
 * Rolagem vertical para fonte 200% e telas pequenas (G8).
 */
@Composable
fun TodayScreen(
    state: TodayUiState,
    onStartSession: () -> Unit,
    onOpenLastSession: (String) -> Unit,
    onOpenGoalSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = PausaSpacing.ScreenHorizontalPadding,
                    vertical = PausaSpacing.Lg,
                ),
        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
            Text(
                text = "Pausa",
                style = MaterialTheme.typography.headlineLarge,
                color = PausaColors.TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Seu próximo treino",
                style = MaterialTheme.typography.bodyLarge,
                color = PausaColors.TextSecondary,
            )
        }

        if (state.isAcousticOnlyMode) {
            PausaStatusBanner(
                title = "Modo somente acústico",
                message = "Sem modelo instalado: pausas e tempo de fala serão analisados localmente; transcrição e WPM ficam indisponíveis.",
                severity = BannerSeverity.INFO,
            )
        }

        NextTrainingCard(
            defaultDurationSec = state.defaultDurationSec,
            onStartSession = onStartSession,
        )

        CurrentGoalCard(
            goal = state.currentGoal,
            onOpenGoalSettings = onOpenGoalSettings,
        )

        LastSessionCard(
            lastSession = state.lastSession,
            onOpenLastSession = onOpenLastSession,
        )

        Spacer(modifier = Modifier.height(PausaSpacing.Sm))
    }
}

@Composable
private fun NextTrainingCard(
    defaultDurationSec: Int,
    onStartSession: () -> Unit,
) {
    PausaCard(
        modifier = Modifier.fillMaxWidth(),
        elevated = true,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            Text(
                text = "PRÓXIMO TREINO",
                style = MaterialTheme.typography.labelMedium,
                color = PausaColors.TextSecondary,
            )

            val stackMetricsVertically = LocalDensity.current.fontScale >= 1.5f
            if (stackMetricsVertically) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs),
                ) {
                    Text(
                        text = "Fala livre",
                        style = MaterialTheme.typography.titleLarge,
                        color = PausaColors.TextPrimary,
                    )
                    Text(
                        text = formatDurationMmSs(defaultDurationSec),
                        style = PausaTextStyles.MetricValueStyle,
                        color = PausaColors.MintAccent,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        text = "Fala livre",
                        style = MaterialTheme.typography.titleLarge,
                        color = PausaColors.TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = formatDurationMmSs(defaultDurationSec),
                        style = PausaTextStyles.MetricValueStyle,
                        color = PausaColors.MintAccent,
                    )
                }
            }

            Text(
                text = "Pratique sem pressa e observe pausas e ritmo ao final.",
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextSecondary,
            )

            Spacer(modifier = Modifier.height(PausaSpacing.Xs))

            PausaPrimaryButton(
                text = "Iniciar treino",
                onClick = onStartSession,
                icon = Icons.Outlined.Mic,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CurrentGoalCard(
    goal: TrainingGoal?,
    onOpenGoalSettings: (() -> Unit)?,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
            Text(
                text = "META ATUAL",
                style = MaterialTheme.typography.labelMedium,
                color = PausaColors.TextSecondary,
            )
            Text(
                text = goal?.label ?: "Nenhuma meta escolhida",
                style = MaterialTheme.typography.titleMedium,
                color = PausaColors.TextPrimary,
            )
            if (goal != null) {
                Text(
                    text = goal.targetDescription(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = PausaColors.TextSecondary,
                )
            }
            if (onOpenGoalSettings != null) {
                Spacer(modifier = Modifier.height(PausaSpacing.Xs))
                PausaSecondaryButton(
                    text = if (goal == null) "Escolher meta" else "Trocar meta",
                    onClick = onOpenGoalSettings,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun LastSessionCard(
    lastSession: LastSessionSummary?,
    onOpenLastSession: (String) -> Unit,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            Text(
                text = "ÚLTIMA SESSÃO",
                style = MaterialTheme.typography.labelMedium,
                color = PausaColors.TextSecondary,
            )

            if (lastSession == null) {
                Text(
                    text = TODAY_EMPTY_SESSION_MESSAGE,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PausaColors.TextSecondary,
                )
            } else {
                val stackMetricsVertically = LocalDensity.current.fontScale >= 1.5f
                val metricColor =
                    if (lastSession.isAcousticOnly || lastSession.wpmGlobal == null) {
                        PausaColors.AmberWarning
                    } else {
                        PausaColors.MintAccent
                    }
                if (stackMetricsVertically) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs),
                    ) {
                        Text(
                            text = formatModeLabel(lastSession.mode),
                            style = MaterialTheme.typography.titleMedium,
                            color = PausaColors.TextPrimary,
                        )
                        Text(
                            text = formatDurationMsMmSs(lastSession.durationActiveMs),
                            style = MaterialTheme.typography.bodyMedium,
                            color = PausaColors.TextSecondary,
                        )
                        Text(
                            text = formatLastSessionMetricLabel(lastSession),
                            style = MaterialTheme.typography.labelLarge,
                            color = metricColor,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = formatModeLabel(lastSession.mode),
                                style = MaterialTheme.typography.titleMedium,
                                color = PausaColors.TextPrimary,
                            )
                            Text(
                                text = formatDurationMsMmSs(lastSession.durationActiveMs),
                                style = MaterialTheme.typography.bodyMedium,
                                color = PausaColors.TextSecondary,
                            )
                        }
                        Text(
                            text = formatLastSessionMetricLabel(lastSession),
                            style = MaterialTheme.typography.labelLarge,
                            color = metricColor,
                        )
                    }
                }

                PausaSecondaryButton(
                    text = "Ver resultado",
                    onClick = { onOpenLastSession(lastSession.id) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun TodayScreenEmptyPreview() {
    PausaTheme {
        TodayScreen(
            state = TodayUiState(),
            onStartSession = {},
            onOpenLastSession = {},
        )
    }
}
