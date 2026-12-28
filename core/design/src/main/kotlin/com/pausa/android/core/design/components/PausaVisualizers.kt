package com.pausa.android.core.design.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.theme.PausaColors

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
