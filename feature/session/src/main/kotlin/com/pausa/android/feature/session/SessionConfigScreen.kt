package com.pausa.android.feature.session

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.pausa.android.core.domain.model.targetDescription

/**
 * S04 — Configurar sessão (Fala livre).
 * Permite escolher duração (60/180/300 s), tema opcional e meta de treino,
 * ajustar o pulso visual (abre S06) e iniciar a sessão.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SessionConfigScreen(
    config: SessionConfigState,
    onSelectDuration: (Int) -> Unit,
    onTopicChange: (String) -> Unit,
    onOpenGoal: () -> Unit,
    onOpenMetronome: () -> Unit,
    onStartSession: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAppSettings: () -> Unit = {},
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .imePadding(),
    ) {
        // Cabeçalho com botão voltar acessível (>= 48dp)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PausaSpacing.Sm, vertical = PausaSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(PausaSpacing.MinTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Voltar",
                    tint = PausaColors.TextPrimary,
                )
            }
            Spacer(modifier = Modifier.width(PausaSpacing.Xs))
            Text(
                text = "Fala livre",
                style = MaterialTheme.typography.headlineMedium,
                color = PausaColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PausaSpacing.ScreenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
        ) {
            // Duração da sessão
            Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
                Text(
                    text = "Duração",
                    style = MaterialTheme.typography.titleSmall,
                    color = PausaColors.TextSecondary,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                    verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                ) {
                    SESSION_DURATION_OPTIONS_SEC.forEach { optionSec ->
                        val isSelected = config.durationSec == optionSec
                        DurationOptionButton(
                            label = formatDurationOptionLabel(optionSec),
                            isSelected = isSelected,
                            onClick = { onSelectDuration(optionSec) },
                            modifier = Modifier.widthIn(min = 96.dp),
                        )
                    }
                }
            }

            // Tema opcional
            Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
                Text(
                    text = "Tema",
                    style = MaterialTheme.typography.titleSmall,
                    color = PausaColors.TextSecondary,
                )
                OutlinedTextField(
                    value = config.topic,
                    onValueChange = onTopicChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            text = "Tema opcional — ex.: apresentar uma ideia",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PausaColors.TextSecondary,
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = PausaColors.TextPrimary),
                    singleLine = true,
                    shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PausaColors.MintAccent,
                            unfocusedBorderColor = PausaColors.BorderSubtle,
                            focusedContainerColor = PausaColors.Surface,
                            unfocusedContainerColor = PausaColors.Surface,
                            cursorColor = PausaColors.MintAccent,
                        ),
                )
            }

            // Meta atual, com troca em diálogo
            PausaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Flag,
                        contentDescription = null,
                        tint = PausaColors.MintAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Meta atual",
                        style = MaterialTheme.typography.labelMedium,
                        color = PausaColors.TextSecondary,
                    )
                }
                Spacer(modifier = Modifier.height(PausaSpacing.Xs))
                Text(
                    text = config.goal?.label ?: NO_GOAL_LABEL,
                    style = MaterialTheme.typography.titleMedium,
                    color = PausaColors.TextPrimary,
                )
                config.goal?.let { goal ->
                    Text(
                        text = goal.targetDescription(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextSecondary,
                    )
                }
                goalRequiresTranscriptWarning(config.goal, config.isAcousticOnly)?.let { warning ->
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.AmberWarning,
                    )
                }
                Spacer(modifier = Modifier.height(PausaSpacing.Sm))
                PausaSecondaryButton(
                    text = if (config.goal == null) "Escolher meta" else "Trocar meta",
                    onClick = onOpenGoal,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Card de Pulso visual que abre S06
            val pulseStatusText =
                if (config.metronomeEnabled) {
                    "Ligado · ${config.sanitizedBpm} BPM"
                } else {
                    "Desligado · ${config.sanitizedBpm} BPM"
                }
            val pulseIcon =
                if (config.metronomeEnabled) {
                    Icons.Outlined.RadioButtonChecked
                } else {
                    Icons.Outlined.RadioButtonUnchecked
                }

            Surface(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = PausaSpacing.MinTouchTarget)
                        .semantics {
                            contentDescription = "Pulso visual. $pulseStatusText. Toque para configurar o metrônomo silencioso."
                        }.clickable(role = Role.Button, onClick = onOpenMetronome),
                shape = RoundedCornerShape(PausaSpacing.CardRadius),
                color = PausaColors.Surface,
                border = BorderStroke(PausaSpacing.BorderWidth, PausaColors.BorderSubtle),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(PausaSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = pulseIcon,
                        contentDescription = null,
                        tint = if (config.metronomeEnabled) PausaColors.MintAccent else PausaColors.TextSecondary,
                        modifier = Modifier.size(24.dp),
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Pulso visual",
                            style = MaterialTheme.typography.titleMedium,
                            color = PausaColors.TextPrimary,
                        )
                        Text(
                            text =
                                if (config.reduceMotion && config.metronomeEnabled) {
                                    "$pulseStatusText · movimento reduzido"
                                } else {
                                    pulseStatusText
                                },
                            style = MaterialTheme.typography.bodyMedium,
                            color = PausaColors.TextSecondary,
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = PausaColors.TextSecondary,
                    )
                }
            }

            // Aviso inline de recuperação quando o microfone foi bloqueado permanentemente
            if (config.micPermissionBlocked) {
                PausaStatusBanner(
                    title = "Microfone bloqueado",
                    message = "A permissão do microfone foi negada permanentemente. Habilite o acesso nos Ajustes do aparelho para iniciar o ensaio.",
                    severity = BannerSeverity.ERROR,
                    liveRegion = LiveRegionMode.Assertive,
                )
            }

            // Aviso discreto caso esteja no modo acústico (sem modelo)
            if (config.isAcousticOnly) {
                PausaStatusBanner(
                    title = "Modo só acústico",
                    message = "Sem modelo local instalado, pausas e nível serão medidos. Texto, WPM e muletas ficarão indisponíveis.",
                    severity = BannerSeverity.INFO,
                )
            }

            Spacer(modifier = Modifier.height(PausaSpacing.Sm))
        }

        // Botão primário sempre alcançável na base
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = PausaSpacing.ScreenHorizontalPadding,
                        vertical = PausaSpacing.Md,
                    ),
        ) {
            if (config.micPermissionBlocked) {
                PausaPrimaryButton(
                    text = "Abrir Ajustes",
                    onClick = onOpenAppSettings,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                PausaPrimaryButton(
                    text = "Iniciar sessão",
                    onClick = onStartSession,
                    icon = Icons.Outlined.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun DurationOptionButton(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isSelected) PausaColors.MintSubtleContainer else PausaColors.Surface
    val borderColor = if (isSelected) PausaColors.MintAccent else PausaColors.BorderSubtle
    val textColor = if (isSelected) PausaColors.MintAccent else PausaColors.TextPrimary

    Surface(
        modifier =
            modifier
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .semantics {
                    selected = isSelected
                }.clickable(role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
        color = containerColor,
        border =
            BorderStroke(
                width = if (isSelected) 1.5.dp else PausaSpacing.BorderWidth,
                color = borderColor,
            ),
    ) {
        Text(
            text = label,
            style =
                MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                ),
            color = textColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Clip,
            modifier =
                Modifier
                    .padding(horizontal = 12.dp, vertical = 14.dp),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun SessionConfigPreview() {
    PausaTheme {
        SessionConfigScreen(
            config = SessionConfigState(isAcousticOnly = true),
            onSelectDuration = {},
            onTopicChange = {},
            onOpenGoal = {},
            onOpenMetronome = {},
            onStartSession = {},
            onBack = {},
        )
    }
}
