package com.pausa.android.feature.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTextStyles
import com.pausa.android.core.design.theme.PausaTheme
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * S11 — Evolução (SPEC §§5.3, 7.2, 7.3, 7.4, AC10 e G8).
 *
 * Exibe evolução de WPM global por série comparável `(mode, modelId, metricsVersion)`.
 * Quando há menos de 3 sessões qualificadas, exibe estado insuficiente honesto sem
 * desenhar gráfico falso nem interpolar valores inexistentes.
 * Sempre inclui alternativa tabular acessível (TalkBack e fonte 200%).
 */
@Composable
fun EvolutionScreen(
    seriesList: List<EvolutionSeries>,
    selectedSeriesKey: String?,
    onSelectSeries: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    targetWpmMin: Int = PERSONAL_TARGET_WPM_MIN.roundToInt(),
    targetWpmMax: Int = PERSONAL_TARGET_WPM_MAX.roundToInt(),
) {
    val safeTargetMin = minOf(targetWpmMin, targetWpmMax).coerceAtLeast(1)
    val safeTargetMax = maxOf(targetWpmMin, targetWpmMax).coerceAtLeast(safeTargetMin)
    val activeSeries =
        seriesList.firstOrNull { it.key == selectedSeriesKey }
            ?: seriesList.firstOrNull()

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = PausaSpacing.ScreenHorizontalPadding,
                    vertical = PausaSpacing.Md,
                ),
        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(PausaSpacing.MinTouchTarget),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Voltar ao histórico",
                    tint = PausaColors.TextPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Evolução",
                    style = MaterialTheme.typography.headlineMedium,
                    color = PausaColors.TextPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "WPM global estimado",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PausaColors.TextSecondary,
                )
            }
        }

        if (isLoading) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(240.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(
                    color = PausaColors.MintAccent,
                    modifier =
                        Modifier.semantics {
                            contentDescription = "Carregando evolução"
                        },
                )
            }
        } else {
            if (seriesList.size > 1) {
                PausaStatusBanner(
                    title = "Comparabilidade entre modelos",
                    message = "As séries são separadas por modo, modelo e versão de métricas para evitar comparações incompatíveis.",
                    severity = BannerSeverity.WARNING,
                )

                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                ) {
                    seriesList.forEach { series ->
                        val isSelected = series.key == activeSeries?.key
                        Surface(
                            modifier =
                                Modifier
                                    .heightIn(min = PausaSpacing.MinTouchTarget)
                                    .selectable(
                                        selected = isSelected,
                                        role = Role.Tab,
                                        onClick = { onSelectSeries(series.key) },
                                    ),
                            shape = RoundedCornerShape(PausaSpacing.ButtonRadius),
                            color = if (isSelected) PausaColors.MintSubtleContainer else PausaColors.Surface,
                            border =
                                BorderStroke(
                                    PausaSpacing.BorderWidth,
                                    if (isSelected) PausaColors.MintAccent.copy(alpha = 0.5f) else PausaColors.BorderSubtle,
                                ),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = PausaSpacing.Md, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = series.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isSelected) PausaColors.MintAccent else PausaColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            val baseline = activeSeries?.baselineMedianWpm
            if (activeSeries == null || activeSeries.points.size < MIN_BASELINE_SESSIONS || baseline == null) {
                InsufficientEvolutionState(
                    validCount = activeSeries?.points?.size ?: 0,
                    seriesLabel = activeSeries?.label,
                )
            } else {
                BaselineSummaryCard(
                    baselineMedianWpm = baseline,
                    validCount = activeSeries.points.size,
                    seriesLabel = activeSeries.label,
                    targetWpmMin = safeTargetMin,
                    targetWpmMax = safeTargetMax,
                )

                EvolutionLineChartCard(
                    points = activeSeries.points,
                    baselineMedianWpm = baseline,
                    targetWpmMin = safeTargetMin,
                    targetWpmMax = safeTargetMax,
                )

                EvolutionTableCard(
                    points = activeSeries.points,
                    baselineMedianWpm = baseline,
                )
            }
        }

        Spacer(modifier = Modifier.height(PausaSpacing.Md))
    }
}

@Composable
private fun InsufficientEvolutionState(
    validCount: Int,
    seriesLabel: String?,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = PausaSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            horizontalAlignment = Alignment.Start,
        ) {
            Icon(
                imageVector = Icons.Outlined.Timeline,
                contentDescription = null,
                tint = PausaColors.AmberWarning,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = "Dados insuficientes para evolução",
                style = MaterialTheme.typography.titleMedium,
                color = PausaColors.TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Faça pelo menos 3 sessões válidas com o mesmo modelo para construir sua linha de base.",
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextSecondary,
            )
            Text(
                text = "$validCount de $MIN_BASELINE_SESSIONS sessões válidas nesta série.",
                style = MaterialTheme.typography.labelMedium,
                color = PausaColors.AmberWarning,
            )
            if (!seriesLabel.isNullOrBlank()) {
                Text(
                    text = seriesLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun BaselineSummaryCard(
    baselineMedianWpm: Double,
    validCount: Int,
    seriesLabel: String,
    targetWpmMin: Int,
    targetWpmMax: Int,
) {
    val baselineRounded = baselineMedianWpm.roundToInt()
    PausaCard(
        modifier = Modifier.fillMaxWidth(),
        elevated = true,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
            Text(
                text = "LINHA DE BASE (MEDIANA DAS 3 PRIMEIRAS)",
                style = MaterialTheme.typography.labelSmall,
                color = PausaColors.TextSecondary,
                modifier = Modifier.semantics { heading() },
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                Text(
                    text = "Base: $baselineRounded WPM",
                    style = PausaTextStyles.MetricValueStyle,
                    color = PausaColors.MintAccent,
                )
            }
            Text(
                text = "Meta pessoal: $targetWpmMin–$targetWpmMax WPM — sem ritmo universal",
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextPrimary,
            )
            Text(
                text = "$validCount sessões válidas · $seriesLabel",
                style = MaterialTheme.typography.bodySmall,
                color = PausaColors.TextSecondary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EvolutionLineChartCard(
    points: List<EvolutionPoint>,
    baselineMedianWpm: Double,
    targetWpmMin: Int,
    targetWpmMax: Int,
) {
    val density = LocalDensity.current
    val chartHeight = if (density.fontScale >= 1.5f) 240.dp else 180.dp
    var yAxisWidthPx by remember { mutableIntStateOf(0) }
    val xAxisStartPadding = with(density) { yAxisWidthPx.toDp() }

    val targetMinDouble = targetWpmMin.toDouble()
    val targetMaxDouble = targetWpmMax.toDouble()
    val rawValues = points.map { it.wpmGlobal } + listOf(baselineMedianWpm)
    val dataMin = rawValues.minOrNull() ?: targetMinDouble
    val dataMax = rawValues.maxOrNull() ?: targetMaxDouble
    val yMin = (floor((minOf(dataMin, targetMinDouble) - 10.0) / 10.0) * 10.0).coerceAtLeast(0.0)
    val yMax = ceil((maxOf(dataMax, targetMaxDouble) + 10.0) / 10.0) * 10.0
    val yMid = (yMin + yMax) / 2.0

    val firstDate = formatHistoryDate(points.first().createdAtUtcMs)
    val lastDate = formatHistoryDate(points.last().createdAtUtcMs)
    val chartDescription =
        "Gráfico de evolução em palavras por minuto de $firstDate a $lastDate, " +
            "com ${points.size} sessões válidas e linha de base em ${baselineMedianWpm.roundToInt()} WPM. " +
            "Consulte a tabela abaixo para os valores exatos."

    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            Text(
                text = "Ritmo (palavras/min)",
                style = MaterialTheme.typography.titleSmall,
                color = PausaColors.TextPrimary,
                modifier = Modifier.semantics { heading() },
            )

            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(chartHeight),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Eixo Y com rótulos acessíveis que acompanham o tamanho da fonte
                Column(
                    modifier =
                        Modifier
                            .height(chartHeight)
                            .onSizeChanged { yAxisWidthPx = it.width }
                            .padding(end = PausaSpacing.Sm),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = "${yMax.roundToInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PausaColors.TextSecondary,
                    )
                    Text(
                        text = "${yMid.roundToInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PausaColors.TextSecondary,
                    )
                    Text(
                        text = "${yMin.roundToInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PausaColors.TextSecondary,
                    )
                }

                Canvas(
                    modifier =
                        Modifier
                            .weight(1f)
                            .height(chartHeight)
                            .semantics { contentDescription = chartDescription },
                ) {
                    val range = (yMax - yMin).coerceAtLeast(1.0)

                    fun yFor(value: Double): Float {
                        val normalized = ((value - yMin) / range).coerceIn(0.0, 1.0)
                        return (size.height * (1.0 - normalized)).toFloat()
                    }

                    // Faixa pessoal configurada pelo usuário
                    val bandTop = yFor(targetMaxDouble)
                    val bandBottom = yFor(targetMinDouble)
                    drawRect(
                        color = PausaColors.MintSubtleContainer.copy(alpha = 0.7f),
                        topLeft = Offset(0f, bandTop),
                        size = Size(size.width, (bandBottom - bandTop).coerceAtLeast(0f)),
                    )

                    // Guias horizontais
                    val axisColor = PausaColors.BorderSubtle
                    listOf(yMin, yMid, yMax).forEach { tick ->
                        val y = yFor(tick)
                        drawLine(
                            color = axisColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }

                    // Linha de base mediana tracejada
                    val baseY = yFor(baselineMedianWpm)
                    drawLine(
                        color = PausaColors.AmberWarning,
                        start = Offset(0f, baseY),
                        end = Offset(size.width, baseY),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                    )

                    // Segmentos retos apenas entre pontos medidos (sem interpolação inventada)
                    val horizontalPadding = 8.dp.toPx()
                    val usableWidth = (size.width - horizontalPadding * 2f).coerceAtLeast(1f)
                    val stepX = if (points.size > 1) usableWidth / (points.size - 1) else 0f

                    val linePath = Path()
                    val coords =
                        points.mapIndexed { index, point ->
                            Offset(
                                x = horizontalPadding + index * stepX,
                                y = yFor(point.wpmGlobal),
                            )
                        }

                    coords.forEachIndexed { index, offset ->
                        if (index == 0) {
                            linePath.moveTo(offset.x, offset.y)
                        } else {
                            linePath.lineTo(offset.x, offset.y)
                        }
                    }

                    drawPath(
                        path = linePath,
                        color = PausaColors.MintAccent,
                        style =
                            Stroke(
                                width = 2.5.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                    )

                    coords.forEach { offset ->
                        drawCircle(
                            color = PausaColors.Background,
                            radius = 6.dp.toPx(),
                            center = offset,
                        )
                        drawCircle(
                            color = PausaColors.MintAccent,
                            radius = 4.dp.toPx(),
                            center = offset,
                        )
                    }
                }
            }

            // Rótulos do eixo X alinhados dinamicamente à largura do eixo Y
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(start = xAxisStartPadding),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = firstDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = PausaColors.TextSecondary,
                )
                Text(
                    text = lastDate,
                    style = MaterialTheme.typography.labelSmall,
                    color = PausaColors.TextSecondary,
                )
            }

            // Legenda textual com quebra de linha adaptativa (cor nunca é única informação)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs),
            ) {
                LegendItem(
                    symbol = "●",
                    text = "Sessão",
                    color = PausaColors.MintAccent,
                )
                LegendItem(
                    symbol = "—",
                    text = "Base: ${baselineMedianWpm.roundToInt()}",
                    color = PausaColors.AmberWarning,
                )
                LegendItem(
                    symbol = "▪",
                    text = "Faixa $targetWpmMin–$targetWpmMax",
                    color = PausaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun LegendItem(
    symbol: String,
    text: String,
    color: androidx.compose.ui.graphics.Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = symbol,
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = PausaColors.TextSecondary,
        )
    }
}

/**
 * Alternativa tabular acessível obrigatória (G8):
 * compatível com TalkBack e fonte 200%.
 */
@Composable
private fun EvolutionTableCard(
    points: List<EvolutionPoint>,
    baselineMedianWpm: Double,
) {
    val stackRows = LocalDensity.current.fontScale >= 1.5f

    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
            Text(
                text = "Tabela de evolução",
                style = MaterialTheme.typography.titleSmall,
                color = PausaColors.TextPrimary,
                modifier = Modifier.semantics { heading() },
            )

            if (!stackRows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                ) {
                    Text(
                        text = "Data",
                        style = MaterialTheme.typography.labelMedium,
                        color = PausaColors.TextSecondary,
                        modifier = Modifier.weight(1.2f),
                    )
                    Text(
                        text = "WPM",
                        style = MaterialTheme.typography.labelMedium,
                        color = PausaColors.TextSecondary,
                        modifier = Modifier.weight(0.9f),
                    )
                    Text(
                        text = "vs Base",
                        style = MaterialTheme.typography.labelMedium,
                        color = PausaColors.TextSecondary,
                        modifier = Modifier.weight(0.9f),
                    )
                }

                HorizontalDivider(
                    thickness = PausaSpacing.BorderWidth,
                    color = PausaColors.BorderSubtle,
                )
            }

            points.forEachIndexed { index, point ->
                val dateLabel = formatHistoryDate(point.createdAtUtcMs)
                val wpmRounded = point.wpmGlobal.roundToInt()
                val delta = point.wpmGlobal - baselineMedianWpm
                val deltaLabel = formatBaselineDelta(delta)
                val deltaDescription = describeBaselineDelta(delta)
                val deltaColor =
                    when {
                        delta.roundToInt() > 0 -> PausaColors.AmberWarning
                        delta.roundToInt() < 0 -> PausaColors.MintAccent
                        else -> PausaColors.TextSecondary
                    }

                if (stackRows) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 36.dp)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "$dateLabel: $wpmRounded palavras por minuto, $deltaDescription"
                                },
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PausaColors.TextPrimary,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "$wpmRounded WPM",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = PausaColors.TextPrimary,
                            )
                            Text(
                                text = "· $deltaLabel vs base",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = deltaColor,
                            )
                        }
                    }
                } else {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 36.dp)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "$dateLabel: $wpmRounded palavras por minuto, $deltaDescription"
                                },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
                    ) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PausaColors.TextPrimary,
                            modifier = Modifier.weight(1.2f),
                        )
                        Text(
                            text = "$wpmRounded",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = PausaColors.TextPrimary,
                            modifier = Modifier.weight(0.9f),
                        )
                        Text(
                            text = deltaLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = deltaColor,
                            modifier = Modifier.weight(0.9f),
                        )
                    }
                }

                if (index < points.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = PausaColors.BorderSubtle.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun EvolutionScreenPreview() {
    val baseTime = 1_766_000_000_000L
    val series =
        listOf(
            EvolutionSeries(
                key = "FREE_SPEECH|whisper-base-q5|1.0.0",
                label = "Fala livre · whisper-base-q5 · v1.0.0",
                modelId = "whisper-base-q5",
                metricsVersion = "1.0.0",
                points =
                    listOf(
                        EvolutionPoint("1", baseTime, 172.0, "whisper-base-q5", "1.0.0"),
                        EvolutionPoint("2", baseTime + 2 * 86_400_000L, 154.0, "whisper-base-q5", "1.0.0"),
                        EvolutionPoint("3", baseTime + 4 * 86_400_000L, 160.0, "whisper-base-q5", "1.0.0"),
                        EvolutionPoint("4", baseTime + 6 * 86_400_000L, 142.0, "whisper-base-q5", "1.0.0"),
                    ),
                baselineMedianWpm = 160.0,
            ),
        )

    PausaTheme {
        EvolutionScreen(
            seriesList = series,
            selectedSeriesKey = series.first().key,
            onSelectSeries = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun EvolutionScreenInsufficientPreview() {
    val series =
        listOf(
            EvolutionSeries(
                key = "FREE_SPEECH|whisper-base-q5|1.0.0",
                label = "Fala livre · whisper-base-q5 · v1.0.0",
                modelId = "whisper-base-q5",
                metricsVersion = "1.0.0",
                points =
                    listOf(
                        EvolutionPoint("1", 1_766_000_000_000L, 150.0, "whisper-base-q5", "1.0.0"),
                        EvolutionPoint("2", 1_766_100_000_000L, 145.0, "whisper-base-q5", "1.0.0"),
                    ),
                baselineMedianWpm = null,
            ),
        )

    PausaTheme {
        EvolutionScreen(
            seriesList = series,
            selectedSeriesKey = series.first().key,
            onSelectSeries = {},
            onBack = {},
        )
    }
}
