package com.pausa.android.feature.report

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.design.components.PausaCard
import com.pausa.android.core.design.components.PausaMetricCard
import com.pausa.android.core.design.components.PausaPrimaryButton
import com.pausa.android.core.design.components.PausaSecondaryButton
import com.pausa.android.core.design.components.PausaStatusBanner
import com.pausa.android.core.design.components.PausaWaveformBars
import com.pausa.android.core.design.theme.PausaColors
import com.pausa.android.core.design.theme.PausaSpacing
import com.pausa.android.core.design.theme.PausaTheme
import com.pausa.android.core.domain.format.formatDurationMsMmSs
import com.pausa.android.core.domain.format.formatModeLabel
import com.pausa.android.core.domain.model.CoachTip
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.GoalEvaluation
import com.pausa.android.core.domain.model.GoalStatus
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.evaluate
import com.pausa.android.core.domain.model.targetDescription
import kotlin.math.roundToInt

/**
 * S08 — Resultado completo e S08-acústico (SPEC §2.1, §5.1, §5.5, §7.2–7.4, design.md).
 */
@Composable
fun ReportScreen(
    detail: SessionDetail,
    onOpenReview: () -> Unit,
    onRepeatWithGoal: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onSelectFiller: ((FillerEvent) -> Unit)? = null,
    waveformAmplitudes: List<Float> = emptyList(),
    goal: TrainingGoal? = null,
) {
    val metricsByKey = remember(detail.metrics) { detail.metrics.associateBy { it.key } }
    val acousticOnly =
        remember(detail.session, detail.metrics) {
            isAcousticOnlyReport(detail.session, detail.metrics)
        }

    val wpmGlobal = metricsByKey[MetricKey.WPM_GLOBAL]
    val wpmSpoken = metricsByKey[MetricKey.WPM_SPOKEN]
    val speechRatio = metricsByKey[MetricKey.SPEECH_RATIO]
    val pauseMedian = metricsByKey[MetricKey.PAUSE_MEDIAN_MS]
    val pauseMean = metricsByKey[MetricKey.PAUSE_MEAN_MS]
    val pauseP90 = metricsByKey[MetricKey.PAUSE_P90_MS]
    val pauseCount = metricsByKey[MetricKey.PAUSE_COUNT]
    val fillerCount = metricsByKey[MetricKey.FILLER_CANDIDATES]
    val fillerPerMin = metricsByKey[MetricKey.FILLER_PER_MIN]
    val fillerPer100 = metricsByKey[MetricKey.FILLER_PER_100_WORDS]

    val goalResult =
        remember(goal, detail.session, detail.metrics) {
            goal?.let {
                SessionGoalResult(it, it.evaluate(detail.session.qualityState, detail.session.speechMs, detail.metrics))
            }
        }

    val wpmDisplay =
        resolveMetricDisplay(
            metric = wpmGlobal,
            acousticOnly = acousticOnly,
            formatter = { wpmText(it, goalResult) },
            unit = "palavras/min",
            defaultUnavailableReason = "Transcrição local indisponível nesta sessão.",
        )
    val speechDisplay =
        resolveSpeechTimeDisplay(
            speechMs = detail.session.speechMs,
            speechRatioMetric = speechRatio,
        )
    val pauseMedianDisplay =
        resolveMetricDisplay(
            metric = pauseMedian,
            acousticOnly = false,
            formatter = { pauseMedianText(it, goalResult) },
            unit = null,
            defaultUnavailableReason = "Nenhuma pausa interna elegível detectada.",
        )
    val fillerDisplay =
        resolveMetricDisplay(
            metric = fillerCount,
            acousticOnly = acousticOnly,
            formatter = { it.roundToInt().toString() },
            unit = "candidatos",
            defaultUnavailableReason = "Transcrição local indisponível nesta sessão.",
        )

    val qualityBadge = detail.session.qualityState.toBadgeUi()
    val hasUnvalidatedVadEstimate =
        remember(speechRatio, pauseMedian, pauseMean, pauseP90, pauseCount) {
            listOf(speechRatio, pauseMedian, pauseMean, pauseP90, pauseCount).any {
                it?.state == MetricState.ESTIMATED && it.reason == "VAD_NOT_VALIDATED"
            }
        }
    var activeMetricInfoKey by rememberSaveable { mutableStateOf<MetricInfoKey?>(null) }
    val activeMetricInfo: MetricInfoDetail? =
        when (activeMetricInfoKey) {
            MetricInfoKey.WPM -> buildWpmInfoDetail(detail, wpmGlobal, wpmSpoken, goalResult)
            MetricInfoKey.SPEECH_TIME -> buildSpeechTimeInfoDetail(detail, speechRatio)
            MetricInfoKey.PAUSE ->
                buildPauseInfoDetail(
                    detail = detail,
                    pauseMedian = pauseMedian,
                    pauseMean = pauseMean,
                    pauseP90 = pauseP90,
                    pauseCount = pauseCount,
                    goalResult = goalResult,
                )
            MetricInfoKey.FILLER ->
                buildFillerInfoDetail(
                    detail = detail,
                    fillerCount = fillerCount,
                    fillerPerMin = fillerPerMin,
                    fillerPer100 = fillerPer100,
                    goalResult = goalResult,
                )
            null -> null
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(PausaColors.Background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PausaSpacing.ScreenHorizontalPadding, vertical = PausaSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(PausaSpacing.Md),
    ) {
        // Cabeçalho
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
            if (onBack != null) {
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
            }
            Text(
                text = "Sessão concluída",
                style = MaterialTheme.typography.headlineLarge,
                color = PausaColors.TextPrimary,
                modifier = Modifier.semantics { heading() },
            )
            val subtitlePrefix =
                if (acousticOnly) {
                    "Análise acústica"
                } else {
                    formatModeLabel(detail.session.mode)
                }
            Text(
                text = "$subtitlePrefix · ${formatDurationPtBr(detail.session.durationActiveMs)}",
                style = MaterialTheme.typography.bodyLarge,
                color = PausaColors.TextSecondary,
            )
            Spacer(modifier = Modifier.height(PausaSpacing.Xs))
            QualityChip(badge = qualityBadge)
        }

        // Banner acústico / sem transcrição (AC01/AC06/AC12)
        if (acousticOnly) {
            val speechUnavailable = speechRatio?.state == MetricState.UNAVAILABLE
            val acousticMessage =
                if (speechUnavailable) {
                    "As métricas textuais (WPM e candidatos a muletas) ficam indisponíveis nesta sessão, não zero. A detecção de fala e pausas também ficou indisponível devido à qualidade do áudio."
                } else {
                    "As métricas textuais (WPM e candidatos a muletas) ficam indisponíveis nesta sessão, não zero. Tempo de fala e pausas foram estimados localmente."
                }
            PausaStatusBanner(
                title = "Sem transcrição — análise acústica",
                message = acousticMessage,
                severity = BannerSeverity.WARNING,
            )
        }
        if (detail.session.qualityState != QualityState.GOOD) {
            PausaStatusBanner(
                title = qualityBadge.label,
                message = qualityBadge.description,
                severity = qualityBadge.severity,
            )
        }

        // Aviso discreto em âmbar quando M03/M04 usam estimativa de VAD ainda não validado
        if (hasUnvalidatedVadEstimate) {
            PausaStatusBanner(
                title = "Estimativa aproximada de fala e pausas",
                message = "A medida de tempo de fala e pausas é aproximada enquanto a calibração do detector de fala não estiver concluída neste aparelho.",
                severity = BannerSeverity.WARNING,
            )
        }

        // Cards de métricas
        if (!acousticOnly) {
            PausaMetricCard(
                label = "RITMO ESTIMADO",
                value = wpmDisplay.value,
                unit = wpmDisplay.unit,
                unavailableReason = wpmDisplay.unavailableReason,
                onClickInfo = {
                    activeMetricInfoKey = MetricInfoKey.WPM
                },
            )
        }

        PausaMetricCard(
            label = "TEMPO DE FALA",
            value = speechDisplay.value,
            unit = speechDisplay.unit,
            unavailableReason = speechDisplay.unavailableReason,
            onClickInfo = {
                activeMetricInfoKey = MetricInfoKey.SPEECH_TIME
            },
        )

        PausaMetricCard(
            label = "PAUSA MEDIANA",
            value = pauseMedianDisplay.value,
            unit = pauseMedianDisplay.unit,
            unavailableReason = pauseMedianDisplay.unavailableReason,
            onClickInfo = {
                activeMetricInfoKey = MetricInfoKey.PAUSE
            },
        )

        if (!acousticOnly) {
            PausaMetricCard(
                label = "CANDIDATOS A MULETAS",
                value = fillerDisplay.value,
                unit = fillerDisplay.unit,
                unavailableReason = fillerDisplay.unavailableReason,
                onClickInfo = {
                    activeMetricInfoKey = MetricInfoKey.FILLER
                },
            )
        } else {
            PausaMetricCard(
                label = "RITMO E MULETAS",
                value = null,
                unavailableReason = "Indisponível sem transcrição local.",
                onClickInfo = {
                    activeMetricInfoKey = MetricInfoKey.WPM
                },
            )
        }

        // Onda apenas se houver amostras reais (design.md)
        if (waveformAmplitudes.isNotEmpty()) {
            PausaWaveformBars(
                amplitudes = waveformAmplitudes,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(vertical = PausaSpacing.Xs),
            )
        }

        // Lista de candidatos a muletas em ordem de ocorrência
        if (!acousticOnly && detail.fillers.isNotEmpty()) {
            PausaCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm)) {
                    Text(
                        text = "OCORRÊNCIAS EM ORDEM",
                        style = MaterialTheme.typography.labelMedium,
                        color = PausaColors.TextSecondary,
                        modifier = Modifier.semantics { heading() },
                    )
                    detail.fillers
                        .sortedBy { it.startMs ?: it.tokenStart.toLong() }
                        .forEachIndexed { index, filler ->
                            if (index > 0) {
                                HorizontalDivider(
                                    thickness = PausaSpacing.BorderWidth,
                                    color = PausaColors.BorderSubtle,
                                )
                            }
                            FillerSummaryRow(
                                filler = filler,
                                onClick = {
                                    if (onSelectFiller != null) {
                                        onSelectFiller(filler)
                                    } else {
                                        onOpenReview()
                                    }
                                },
                            )
                        }
                }
            }
        }

        if (goalResult != null) {
            GoalResultCard(goal = goalResult.goal, evaluation = goalResult.evaluation)
        }

        // Card PRÓXIMO TREINO — ação única (SPEC §5.5)
        NextTrainingCard(
            tip = detail.tip,
            fillers = detail.fillers,
            acousticOnly = acousticOnly,
        )

        Spacer(modifier = Modifier.height(PausaSpacing.Xs))

        // Ações finais
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
        ) {
            PausaPrimaryButton(
                text = if (goal != null) "Repetir com esta meta" else "Repetir treino",
                onClick = onRepeatWithGoal,
                modifier = Modifier.fillMaxWidth(),
            )
            PausaSecondaryButton(
                text = "Ouvir trecho / Revisar",
                onClick = onOpenReview,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    activeMetricInfo?.let { info ->
        MetricInfoDialog(
            info = info,
            onDismiss = { activeMetricInfoKey = null },
        )
    }
}

@Composable
private fun QualityChip(badge: QualityBadgeUi) {
    val accentColor =
        when (badge.severity) {
            BannerSeverity.INFO -> PausaColors.MintAccent
            BannerSeverity.WARNING -> PausaColors.AmberWarning
            BannerSeverity.ERROR -> PausaColors.CoralError
        }
    val containerColor =
        when (badge.severity) {
            BannerSeverity.INFO -> PausaColors.MintSubtleContainer
            BannerSeverity.WARNING -> PausaColors.AmberSubtleContainer
            BannerSeverity.ERROR -> PausaColors.CoralSubtleContainer
        }
    val icon =
        when (badge.severity) {
            BannerSeverity.INFO -> Icons.Outlined.CheckCircle
            BannerSeverity.WARNING -> Icons.Outlined.WarningAmber
            BannerSeverity.ERROR -> Icons.Outlined.ErrorOutline
        }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(PausaSpacing.BorderWidth, accentColor.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = badge.label,
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
            )
        }
    }
}

@Composable
private fun FillerSummaryRow(
    filler: FillerEvent,
    onClick: () -> Unit,
) {
    val badgeColor =
        when (filler.state) {
            FillerState.CONFIRMED, FillerState.MANUAL -> PausaColors.MintAccent
            FillerState.CANDIDATE -> PausaColors.AmberWarning
            FillerState.REJECTED -> PausaColors.TextSecondary
        }

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = PausaSpacing.MinTouchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "“${filler.label}”",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = PausaColors.TextPrimary,
            )
            val timeText =
                if (filler.startMs != null) {
                    "~ ${formatDurationMsMmSs(filler.startMs!!)}"
                } else {
                    "Posição aproximada"
                }
            Text(
                text = timeText,
                style = MaterialTheme.typography.bodySmall,
                color = PausaColors.TextSecondary,
            )
        }
        Text(
            text = filler.state.displayLabelPtBr(),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = badgeColor,
        )
    }
}

@Composable
private fun GoalResultCard(
    goal: TrainingGoal,
    evaluation: GoalEvaluation,
) {
    PausaCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(PausaSpacing.Xs)) {
            Text(
                text = "META DESTA SESSÃO",
                style = MaterialTheme.typography.labelMedium,
                color = PausaColors.TextSecondary,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = goal.label,
                style = MaterialTheme.typography.titleMedium,
                color = PausaColors.TextPrimary,
            )
            Text(
                text = goal.targetDescription(),
                style = MaterialTheme.typography.bodyMedium,
                color = PausaColors.TextSecondary,
            )
            Text(
                text = goalResultText(goal, evaluation),
                style = MaterialTheme.typography.bodyLarge,
                color =
                    when (evaluation.status) {
                        GoalStatus.MET -> PausaColors.MintAccent
                        GoalStatus.NOT_EVALUATED -> PausaColors.TextSecondary
                        else -> PausaColors.AmberWarning
                    },
            )
        }
    }
}

@Composable
private fun NextTrainingCard(
    tip: CoachTip?,
    fillers: List<FillerEvent>,
    acousticOnly: Boolean,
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
                modifier = Modifier.semantics { heading() },
            )
            if (tip != null) {
                Text(
                    text = tip.text,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PausaColors.TextPrimary,
                )
                if (tip.exercise.isNotBlank()) {
                    Text(
                        text = tip.exercise,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PausaColors.TextSecondary,
                    )
                }
                val anchor = resolveCoachTipAnchor(tip, fillers)
                if (anchor != null) {
                    Text(
                        text = "Trecho aproximado: ${formatDurationMsMmSs(anchor.startMs)} – ${formatDurationMsMmSs(anchor.endMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = PausaColors.MintAccent,
                    )
                }
            } else {
                Text(
                    text =
                        if (acousticOnly) {
                            "Faça uma pausa entre ideias."
                        } else {
                            "Ouça o trecho principal e repita com uma meta simples."
                        },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = PausaColors.TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun MetricInfoDialog(
    info: MetricInfoDetail,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PausaColors.SurfaceElevated,
        titleContentColor = PausaColors.TextPrimary,
        textContentColor = PausaColors.TextSecondary,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = PausaColors.MintAccent,
            )
        },
        title = {
            Text(
                text = info.title,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(PausaSpacing.Sm),
            ) {
                Text(
                    text = info.formula,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PausaColors.TextPrimary,
                )
                if (info.extraItems.isNotEmpty()) {
                    HorizontalDivider(
                        thickness = PausaSpacing.BorderWidth,
                        color = PausaColors.BorderSubtle,
                    )
                    info.extraItems.forEach { (label, value) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                color = PausaColors.TextSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = PausaColors.TextPrimary,
                            )
                        }
                    }
                }
                HorizontalDivider(
                    thickness = PausaSpacing.BorderWidth,
                    color = PausaColors.BorderSubtle,
                )
                Text(
                    text = info.limitation,
                    style = MaterialTheme.typography.bodySmall,
                    color = PausaColors.AmberWarning,
                )
                Text(
                    text = "Versão do algoritmo: ${info.version}",
                    style = MaterialTheme.typography.labelSmall,
                    color = PausaColors.TextSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Entendi",
                    color = PausaColors.MintAccent,
                )
            }
        },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun ReportAcousticPreview() {
    val detail =
        SessionDetail(
            session =
                Session(
                    id = "s-acoustic",
                    createdAtUtcMs = 1_766_500_000_000L,
                    mode = SessionMode.FREE_SPEECH,
                    durationActiveMs = 180_000L,
                    speechMs = 132_000L,
                    status = SessionStatus.REVIEW,
                    metricsVersion = "1.0.0",
                    qualityState = QualityState.GOOD,
                    isAcousticOnly = true,
                ),
            audioAsset = null,
            segments = emptyList(),
            latestTranscript = null,
            speechIntervals = listOf(Interval(0, 60_000)),
            metrics =
                listOf(
                    MetricResult(MetricKey.WPM_GLOBAL, null, "words/min", null, MetricState.UNAVAILABLE, "ACOUSTIC_ONLY"),
                    MetricResult(MetricKey.FILLER_CANDIDATES, null, "count", null, MetricState.UNAVAILABLE, "ACOUSTIC_ONLY"),
                    MetricResult(MetricKey.SPEECH_RATIO, 73.3, "%", 1.0, MetricState.MEASURED),
                    MetricResult(MetricKey.PAUSE_MEDIAN_MS, 1_200.0, "ms", 1.0, MetricState.MEASURED),
                    MetricResult(MetricKey.PAUSE_MEAN_MS, 1_400.0, "ms", 1.0, MetricState.MEASURED),
                    MetricResult(MetricKey.PAUSE_P90_MS, 2_100.0, "ms", 1.0, MetricState.MEASURED),
                    MetricResult(MetricKey.PAUSE_COUNT, 7.0, "count", 1.0, MetricState.MEASURED),
                ),
            fillers = emptyList(),
            tip =
                CoachTip(
                    id = "tip-1",
                    sessionId = "s-acoustic",
                    ruleVersion = "1.0.0",
                    text = "Faça uma pausa entre ideias.",
                    exercise = "Ao concluir uma frase principal, conte um pulso visual antes de retomar.",
                    evidenceRefsJson = "[]",
                    createdAtUtcMs = 1_766_500_000_000L,
                ),
        )

    PausaTheme {
        ReportScreen(
            detail = detail,
            onOpenReview = {},
            onRepeatWithGoal = {},
            waveformAmplitudes = listOf(0.2f, 0.45f, 0.7f, 0.3f, 0.8f, 0.25f, 0.1f, 0.1f, 0.6f, 0.85f, 0.35f, 0.2f),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF080909)
@Composable
private fun ReportFullPreview() {
    val detail =
        SessionDetail(
            session =
                Session(
                    id = "s-full",
                    createdAtUtcMs = 1_766_500_000_000L,
                    mode = SessionMode.FREE_SPEECH,
                    durationActiveMs = 180_000L,
                    speechMs = 120_000L,
                    status = SessionStatus.REVIEW,
                    metricsVersion = "1.0.0",
                    qualityState = QualityState.GOOD,
                    isAcousticOnly = false,
                ),
            audioAsset = null,
            segments = emptyList(),
            latestTranscript = null,
            speechIntervals = listOf(Interval(0, 120_000)),
            metrics =
                listOf(
                    MetricResult(MetricKey.WPM_GLOBAL, 142.0, "words/min", 1.0, MetricState.ESTIMATED),
                    MetricResult(MetricKey.WPM_SPOKEN, 168.0, "words/min", 1.0, MetricState.ESTIMATED),
                    MetricResult(MetricKey.SPEECH_RATIO, 66.7, "%", 1.0, MetricState.MEASURED),
                    MetricResult(MetricKey.PAUSE_MEDIAN_MS, 1_000.0, "ms", 1.0, MetricState.MEASURED),
                    MetricResult(MetricKey.PAUSE_MEAN_MS, 1_150.0, "ms", 1.0, MetricState.MEASURED),
                    MetricResult(MetricKey.PAUSE_P90_MS, 1_800.0, "ms", 1.0, MetricState.MEASURED),
                    MetricResult(MetricKey.PAUSE_COUNT, 5.0, "count", 1.0, MetricState.MEASURED),
                    MetricResult(MetricKey.FILLER_CANDIDATES, 2.0, "count", 1.0, MetricState.ESTIMATED),
                ),
            fillers =
                listOf(
                    FillerEvent("f1", "s-full", "t1", 4, 4, 70_000L, 71_000L, "né", FillerState.CANDIDATE, FillerSource.AUTO_RULE),
                    FillerEvent("f2", "s-full", "t1", 12, 12, 92_000L, 93_000L, "tipo", FillerState.CONFIRMED, FillerSource.USER),
                ),
            tip =
                CoachTip(
                    id = "tip-2",
                    sessionId = "s-full",
                    ruleVersion = "1.0.0",
                    text = "Observe o trecho em que “né” se repetiu e faça uma pausa curta antes de retomar.",
                    exercise = "Ouça a passagem e repita o argumento em uma frase direta.",
                    evidenceRefsJson = "[\"f1\"]",
                    createdAtUtcMs = 1_766_500_000_000L,
                ),
        )

    PausaTheme {
        ReportScreen(
            detail = detail,
            onOpenReview = {},
            onRepeatWithGoal = {},
        )
    }
}
