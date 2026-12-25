package com.pausa.android.feature.session

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaPulseRings
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTextStyles
import com.pausa.android.core.design.theme.PausaTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * S06 — Metrônomo silencioso.
 * Preview ao vivo com [PausaPulseRings] respeitando [reduceMotion],
 * controle de BPM (30–90, default 45), sem som e sem vibração.
 * Usa relógio monotônico sem enfileirar pulsos atrasados (SPEC §5.4).
 */
@Composable
fun MetronomeScreen(
    initialBpm: Int = DEFAULT_METRONOME_BPM,
    initialEnabled: Boolean = true,
    initialReduceMotion: Boolean = false,
    onApply: (bpm: Int, enabled: Boolean, reduceMotion: Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var bpm by remember(initialBpm) { mutableIntStateOf(clampMetronomeBpm(initialBpm)) }
    var enabled by remember(initialEnabled) { mutableStateOf(initialEnabled) }
    var reduceMotion by remember(initialReduceMotion) { mutableStateOf(initialReduceMotion) }
    var pulseTick by remember { mutableLongStateOf(0L) }

    // Relógio monotônico sem drift e sem fila de pulsos atrasados
    LaunchedEffect(enabled, bpm, reduceMotion) {
        if (!enabled || reduceMotion) return@LaunchedEffect
        val intervalMs = (60_000L / clampMetronomeBpm(bpm).toLong()).coerceAtLeast(1L)
        val intervalNs = intervalMs * 1_000_000L
        var nextPulseNs = System.nanoTime()
        while (true) {
            pulseTick += 1L
            nextPulseNs += intervalNs
            val nowNs = System.nanoTime()
            if (nextPulseNs <= nowNs) {
                // Descarta pulsos atrasados em vez de enfileirar
                nextPulseNs = nowNs + intervalNs
            }
            val waitMs = ((nextPulseNs - nowNs) / 1_000_000L).coerceAtLeast(1L)
            delay(waitMs)
        }
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .statusBarsPadding()
                .navigationBarsPadding(),
    ) {
        // Cabeçalho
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
                text = "Metrônomo",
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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Lg),
        ) {
            // Preview ao vivo
            PausaPulseRings(
                bpm = bpm,
                active = enabled,
                paused = false,
                reduceMotion = reduceMotion,
                pulseTick = pulseTick,
                modifier = Modifier.size(180.dp),
            )

            // Leitura de BPM com dígitos tabulares
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$bpm BPM",
                    style =
                        PausaTextStyles.MetricValueStyle.copy(
                            color = PausaColors.TextPrimary,
                        ),
                )
                Spacer(modifier = Modifier.height(PausaSpacing.Xs))
                Text(
                    text = "Pulso silencioso · sem som e sem vibração",
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.TextSecondary,
                )
            }

            // Controle de BPM (30–90)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs),
            ) {
                Slider(
                    value = bpm.toFloat(),
                    onValueChange = { raw ->
                        bpm = clampMetronomeBpm(raw.roundToInt())
                    },
                    valueRange = MIN_METRONOME_BPM.toFloat()..MAX_METRONOME_BPM.toFloat(),
                    enabled = enabled,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = PausaSpacing.MinTouchTarget)
                            .semantics {
                                contentDescription = "Frequência do pulso visual em batidas por minuto"
                                stateDescription = "$bpm BPM"
                            },
                    colors =
                        SliderDefaults.colors(
                            thumbColor = PausaColors.MintAccent,
                            activeTrackColor = PausaColors.MintAccent,
                            inactiveTrackColor = PausaColors.BorderSubtle,
                            disabledThumbColor = PausaColors.DisabledContent,
                            disabledActiveTrackColor = PausaColors.DisabledContainer,
                            disabledInactiveTrackColor = PausaColors.BorderSubtle.copy(alpha = 0.5f),
                        ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "$MIN_METRONOME_BPM BPM",
                        style = MaterialTheme.typography.labelSmall,
                        color = PausaColors.TextSecondary,
                    )
                    Text(
                        text = "$MAX_METRONOME_BPM BPM",
                        style = MaterialTheme.typography.labelSmall,
                        color = PausaColors.TextSecondary,
                    )
                }
            }

            // Switches agrupados em um único card
            PausaCard(modifier = Modifier.fillMaxWidth()) {
                SwitchRow(
                    title = "Pulso visual",
                    subtitle = "Ligado ou desligado, sem som e sem vibração",
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = PausaSpacing.Sm),
                    thickness = PausaSpacing.BorderWidth,
                    color = PausaColors.BorderSubtle,
                )
                SwitchRow(
                    title = "Reduzir movimento",
                    subtitle = "Troca a expansão dos anéis por indicador discreto",
                    checked = reduceMotion,
                    onCheckedChange = { reduceMotion = it },
                )
            }

            Spacer(modifier = Modifier.height(PausaSpacing.Sm))
        }

        // Botão Aplicar
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = PausaSpacing.ScreenHorizontalPadding,
                        vertical = PausaSpacing.Md,
                    ),
        ) {
            PausaPrimaryButton(
                text = "Aplicar",
                onClick = { onApply(clampMetronomeBpm(bpm), enabled, reduceMotion) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .clickable(role = Role.Switch) { onCheckedChange(!checked) }
                .padding(vertical = PausaSpacing.Xs),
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
                color = PausaColors.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = PausaColors.TextSecondary,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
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

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun MetronomePreview() {
    PausaTheme {
        MetronomeScreen(
            initialBpm = 45,
            initialEnabled = true,
            initialReduceMotion = false,
            onApply = { _, _, _ -> },
            onBack = {},
        )
    }
}
