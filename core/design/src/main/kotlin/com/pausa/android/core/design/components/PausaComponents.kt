package com.pausa.android.core.design.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTextStyles
import com.pausa.android.core.design.theme.PausaTheme

enum class BannerSeverity {
    INFO,
    WARNING,
    ERROR,
}

enum class PausaTab(
    val label: String,
) {
    TODAY("Hoje"),
    HISTORY("Histórico"),
    SETTINGS("Ajustes"),
}

@Composable
fun PausaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .heightIn(min = PausaSpacing.PrimaryButtonMinHeight)
                .widthIn(min = PausaSpacing.MinTouchTarget),
        shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = PausaColors.MintAccent,
                contentColor = PausaColors.OnMint,
                disabledContainerColor = PausaColors.DisabledContainer,
                disabledContentColor = PausaColors.DisabledContent,
            ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(PausaSpacing.Sm))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            softWrap = true,
            maxLines = 4,
            overflow = TextOverflow.Clip,
        )
    }
}

@Composable
fun PausaSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    icon: ImageVector? = null,
) {
    val contentColor = if (isDestructive) PausaColors.CoralError else PausaColors.TextPrimary
    val borderColor = if (isDestructive) PausaColors.CoralError.copy(alpha = 0.45f) else PausaColors.BorderSubtle

    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .widthIn(min = PausaSpacing.MinTouchTarget),
        shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
        border =
            BorderStroke(
                width = PausaSpacing.BorderWidth,
                color = if (enabled) borderColor else PausaColors.BorderSubtle.copy(alpha = 0.5f),
            ),
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor = PausaColors.Surface,
                contentColor = contentColor,
                disabledContainerColor = PausaColors.Surface.copy(alpha = 0.6f),
                disabledContentColor = PausaColors.DisabledContent,
            ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(PausaSpacing.Sm))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            softWrap = true,
            maxLines = 4,
            overflow = TextOverflow.Clip,
        )
    }
}

@Composable
fun PausaCard(
    modifier: Modifier = Modifier,
    elevated: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(PausaSpacing.CardRadius),
        color = if (elevated) PausaColors.SurfaceElevated else PausaColors.Surface,
        contentColor = PausaColors.TextPrimary,
        border = BorderStroke(PausaSpacing.BorderWidth, PausaColors.BorderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(PausaSpacing.Md),
            content = content,
        )
    }
}

/**
 * Combina a preferência do usuário com a configuração global do sistema Android
 * (`Settings.Global.ANIMATOR_DURATION_SCALE == 0f`) para respeitar "Remover animações".
 */
@Composable
fun rememberEffectiveReduceMotion(userReduceMotion: Boolean): Boolean {
    if (userReduceMotion) return true
    val context = LocalContext.current
    return remember(context, userReduceMotion) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Anéis concêntricos suaves em verde menta que respondem a [pulseTick].
 * Quando [reduceMotion] (ou a escala de animações do sistema) ou [paused] é verdadeiro
 * (ou [active] é falso), exibe apenas um indicador discreto estático sem expansão animada.
 */
@Composable
fun PausaPulseRings(
    bpm: Int,
    active: Boolean,
    paused: Boolean,
    reduceMotion: Boolean,
    pulseTick: Long,
    modifier: Modifier = Modifier,
) {
    val effectiveReduceMotion = rememberEffectiveReduceMotion(reduceMotion)
    val pulseProgress = remember { Animatable(0f) }

    LaunchedEffect(pulseTick, active, paused, effectiveReduceMotion) {
        if (active && !paused && !effectiveReduceMotion && pulseTick > 0L) {
            pulseProgress.snapTo(1f)
            pulseProgress.animateTo(
                targetValue = 0f,
                animationSpec =
                    tween(
                        durationMillis = (60_000 / bpm.coerceIn(30, 90)).coerceIn(350, 900),
                        easing = FastOutSlowInEasing,
                    ),
            )
        } else if (paused || !active || effectiveReduceMotion) {
            pulseProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 180, easing = LinearOutSlowInEasing),
            )
        }
    }

    val stateDescription =
        when {
            paused -> "Pulso pausado, $bpm BPM"
            !active -> "Pulso desligado"
            effectiveReduceMotion -> "Pulso visual discreto, $bpm BPM"
            else -> "Pulso visual ativo, $bpm BPM"
        }

    Box(
        modifier =
            modifier.semantics {
                contentDescription = stateDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val progress = if (active && !paused && !effectiveReduceMotion) pulseProgress.value else 0f

            val baseRatios = listOf(0.46f, 0.34f, 0.22f)
            val baseAlphas = listOf(0.14f, 0.24f, 0.42f)

            baseRatios.forEachIndexed { index, ratio ->
                val expansion =
                    if (active && !paused && !effectiveReduceMotion) {
                        progress * (0.04f - index * 0.008f)
                    } else {
                        0f
                    }
                val ringAlpha =
                    when {
                        paused -> baseAlphas[index] * 0.55f
                        !active -> baseAlphas[index] * 0.35f
                        effectiveReduceMotion -> baseAlphas[index] * 0.8f
                        else -> (baseAlphas[index] + progress * 0.2f).coerceAtMost(1f)
                    }
                drawCircle(
                    color = PausaColors.MintAccent.copy(alpha = ringAlpha),
                    radius = minDim * (ratio + expansion),
                    center = center,
                    style = Stroke(width = if (index == 2) 2.5.dp.toPx() else 1.5.dp.toPx()),
                )
            }

            // Núcleo discreto
            val dotAlpha =
                when {
                    paused -> 0.45f
                    !active -> 0.25f
                    effectiveReduceMotion -> 0.75f
                    else -> 0.65f + progress * 0.35f
                }
            val dotRadius = minDim * if (effectiveReduceMotion || paused || !active) 0.032f else (0.03f + progress * 0.012f)
            drawCircle(
                color = PausaColors.MintAccent.copy(alpha = dotAlpha),
                radius = dotRadius,
                center = center,
            )
        }
    }
}

/**
 * Exibe barras verticais proporcionais somente quando [amplitudes] não estiver vazio.
 * Nunca desenha barras decorativas ou fictícias na ausência de amostras reais.
 */
@Composable
fun PausaWaveformBars(
    amplitudes: List<Float>,
    modifier: Modifier = Modifier,
) {
    if (amplitudes.isEmpty()) return

    Canvas(
        modifier =
            modifier.semantics {
                contentDescription = "Nível de áudio com ${amplitudes.size} amostras"
            },
    ) {
        val count = amplitudes.size
        val barSpacing = 3.dp.toPx()
        val totalSpacing = barSpacing * (count - 1).coerceAtLeast(0)
        val barWidth = ((size.width - totalSpacing) / count).coerceAtLeast(2.dp.toPx())
        val maxBarHeight = size.height
        val minBarHeight = 3.dp.toPx()
        val centerY = size.height / 2f

        amplitudes.forEachIndexed { index, rawAmp ->
            val clamped = rawAmp.coerceIn(0f, 1f)
            val barHeight = (minBarHeight + (maxBarHeight - minBarHeight) * clamped)
            val left = index * (barWidth + barSpacing)
            val top = centerY - barHeight / 2f

            drawRoundRect(
                color = PausaColors.MintAccent.copy(alpha = 0.45f + clamped * 0.55f),
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

/**
 * Banner de status acessível: sempre acompanha ícone + título + mensagem,
 * nunca dependendo apenas da cor para comunicar severidade.
 *
 * Passe [liveRegion] apenas para banners dinâmicos de feedback (ex.: erro ou confirmação
 * recém-disparados); banners estáticos devem permanecer sem `liveRegion`.
 */
@Composable
fun PausaStatusBanner(
    title: String,
    message: String,
    severity: BannerSeverity,
    modifier: Modifier = Modifier,
    liveRegion: LiveRegionMode? = null,
    onDismiss: (() -> Unit)? = null,
    dismissLabel: String = "Fechar",
) {
    val accentColor: Color
    val containerColor: Color
    val icon: ImageVector

    when (severity) {
        BannerSeverity.INFO -> {
            accentColor = PausaColors.MintAccent
            containerColor = PausaColors.MintSubtleContainer
            icon = Icons.Outlined.Info
        }
        BannerSeverity.WARNING -> {
            accentColor = PausaColors.AmberWarning
            containerColor = PausaColors.AmberSubtleContainer
            icon = Icons.Outlined.WarningAmber
        }
        BannerSeverity.ERROR -> {
            accentColor = PausaColors.CoralError
            containerColor = PausaColors.CoralSubtleContainer
            icon = Icons.Outlined.ErrorOutline
        }
    }

    val bannerModifier =
        if (liveRegion != null) {
            modifier
                .fillMaxWidth()
                .semantics { this.liveRegion = liveRegion }
        } else {
            modifier.fillMaxWidth()
        }

    Surface(
        modifier = bannerModifier,
        shape = RoundedCornerShape(PausaSpacing.BannerRadius),
        color = containerColor,
        border = BorderStroke(PausaSpacing.BorderWidth, accentColor.copy(alpha = 0.4f)),
    ) {
        Column(modifier = Modifier.padding(PausaSpacing.Md)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription =
                        when (severity) {
                            BannerSeverity.INFO -> "Informação"
                            BannerSeverity.WARNING -> "Aviso"
                            BannerSeverity.ERROR -> "Erro"
                        },
                    tint = accentColor,
                    modifier =
                        Modifier
                            .padding(top = 2.dp)
                            .size(20.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = accentColor,
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextPrimary,
                    )
                }
            }
            if (onDismiss != null) {
                Spacer(modifier = Modifier.height(PausaSpacing.Xs))
                TextButton(
                    onClick = onDismiss,
                    modifier =
                        Modifier
                            .align(Alignment.End)
                            .heightIn(min = PausaSpacing.MinTouchTarget),
                ) {
                    Text(
                        text = dismissLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = accentColor,
                    )
                }
            }
        }
    }
}

/**
 * Cartão de métrica. Quando [value] é null, exibe explicitamente "Indisponível"
 * e o motivo em âmbar, nunca exibindo "0" como substituto.
 */
@Composable
fun PausaMetricCard(
    label: String,
    value: String?,
    unit: String? = null,
    unavailableReason: String? = null,
    onClickInfo: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    PausaCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = PausaColors.TextSecondary,
                modifier = Modifier.weight(1f),
            )
            if (onClickInfo != null) {
                IconButton(
                    onClick = onClickInfo,
                    modifier = Modifier.size(PausaSpacing.MinTouchTarget),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "Detalhes sobre $label",
                        tint = PausaColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Xs))

        if (value == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = "Métrica indisponível",
                    tint = PausaColors.AmberWarning,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Indisponível",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PausaColors.AmberWarning,
                )
            }
            if (!unavailableReason.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(PausaSpacing.Xs))
                Text(
                    text = unavailableReason,
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.AmberWarning,
                )
            }
        } else {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = value,
                    style = PausaTextStyles.MetricValueStyle,
                    color = PausaColors.TextPrimary,
                )
                if (!unit.isNullOrBlank()) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextSecondary,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun PausaBottomBar(
    selected: PausaTab,
    onSelect: (PausaTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .background(PausaColors.Background)
                .navigationBarsPadding(),
    ) {
        HorizontalDivider(
            thickness = PausaSpacing.BorderWidth,
            color = PausaColors.BorderSubtle,
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .padding(horizontal = PausaSpacing.Xs, vertical = PausaSpacing.Xs),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PausaTab.entries.forEach { tab ->
                val isSelected = tab == selected
                val contentColor = if (isSelected) PausaColors.MintAccent else PausaColors.TextSecondary
                val icon =
                    when (tab) {
                        PausaTab.TODAY -> Icons.Outlined.Home
                        PausaTab.HISTORY -> Icons.Outlined.History
                        PausaTab.SETTINGS -> Icons.Outlined.Settings
                    }

                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = PausaSpacing.MinTouchTarget)
                            .selectable(
                                selected = isSelected,
                                role = Role.Tab,
                                onClick = { onSelect(tab) },
                            ).padding(horizontal = 2.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = tab.label,
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                        color = contentColor,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Clip,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun PausaDesignPreview() {
    PausaTheme {
        Column(
            modifier =
                Modifier
                    .background(PausaColors.Background)
                    .padding(PausaSpacing.ScreenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
        ) {
            PausaPulseRings(
                bpm = 45,
                active = true,
                paused = false,
                reduceMotion = false,
                pulseTick = 1L,
                modifier =
                    Modifier
                        .size(160.dp)
                        .align(Alignment.CenterHorizontally),
            )
            PausaWaveformBars(
                amplitudes = listOf(0.2f, 0.5f, 0.8f, 0.4f, 0.9f, 0.3f, 0.6f, 0.25f),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(36.dp),
            )
            PausaMetricCard(
                label = "RITMO ESTIMADO",
                value = "142",
                unit = "palavras/min",
                onClickInfo = {},
            )
            PausaMetricCard(
                label = "RITMO ESTIMADO",
                value = null,
                unavailableReason = "Transcrição local indisponível nesta sessão.",
            )
            PausaStatusBanner(
                title = "Somente análise acústica",
                message = "As pausas serão medidas localmente sem transcrição.",
                severity = BannerSeverity.WARNING,
            )
            PausaPrimaryButton(
                text = "Iniciar sessão",
                onClick = {},
                modifier = Modifier.fillMaxWidth(),
            )
            PausaSecondaryButton(
                text = "Encerrar",
                onClick = {},
                isDestructive = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PausaBottomBar(
                selected = PausaTab.TODAY,
                onSelect = {},
            )
        }
    }
}

/**
 * Linha acessível com Switch, alvo mínimo de 48dp e semântica `toggleable(Role.Switch)`.
 */
@Composable
fun PausaSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange,
                ).padding(vertical = PausaSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) PausaColors.TextPrimary else PausaColors.DisabledContent,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.TextSecondary,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors =
                SwitchDefaults.colors(
                    checkedThumbColor = PausaColors.OnMint,
                    checkedTrackColor = PausaColors.MintAccent,
                    uncheckedThumbColor = PausaColors.TextSecondary,
                    uncheckedTrackColor = PausaColors.SurfaceElevated,
                    uncheckedBorderColor = PausaColors.BorderSubtle,
                ),
        )
    }
}

/**
 * Linha acessível com RadioButton, alvo mínimo de 48dp e semântica `selectable(Role.RadioButton)`.
 * Deve ser envolvida por um container com `Modifier.selectableGroup()`.
 */
@Composable
fun PausaRadioRow(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick,
                ).padding(vertical = PausaSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors =
                RadioButtonDefaults.colors(
                    selectedColor = PausaColors.MintAccent,
                    unselectedColor = PausaColors.TextSecondary,
                ),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) PausaColors.TextPrimary else PausaColors.DisabledContent,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.TextSecondary,
                )
            }
        }
    }
}

/**
 * Linha acessível com Checkbox, alvo mínimo de 48dp e semântica `toggleable(Role.Checkbox)`.
 */
@Composable
fun PausaCheckboxRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = onCheckedChange,
                ).padding(vertical = PausaSpacing.Xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors =
                CheckboxDefaults.colors(
                    checkedColor = PausaColors.MintAccent,
                    uncheckedColor = PausaColors.TextSecondary,
                    checkmarkColor = PausaColors.OnMint,
                ),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) PausaColors.TextPrimary else PausaColors.DisabledContent,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.TextSecondary,
                )
            }
        }
    }
}
