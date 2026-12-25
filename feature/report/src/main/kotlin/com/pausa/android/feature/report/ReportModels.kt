package com.pausa.android.feature.report

import com.pausa.android.core.design.components.BannerSeverity
import com.pausa.android.core.domain.model.CoachTip
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.GoalEvaluation
import com.pausa.android.core.domain.model.GoalNotEvaluatedReason
import com.pausa.android.core.domain.model.GoalStatus
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.formatGoalNumber
import com.pausa.android.core.domain.model.formatGoalValue
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Janela de reprodução calculada em torno de um trecho de evidência (SPEC §7.4 S09).
 */
data class PlaybackWindow(
    val startMs: Long,
    val endMs: Long,
    val focusStartMs: Long,
    val focusEndMs: Long,
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)
}

/**
 * Calcula a janela de reprodução com margem (padrão 2 s), garantindo clamp em 0
 * e em [totalDurationMs] quando informado.
 */
fun computePlaybackWindow(
    startMs: Long,
    endMs: Long,
    marginMs: Long = 2_000L,
    totalDurationMs: Long? = null,
): PlaybackWindow {
    val safeMargin = marginMs.coerceAtLeast(0L)
    val safeFocusStart = startMs.coerceAtLeast(0L)
    val safeFocusEnd = maxOf(safeFocusStart, endMs)
    val rawStart = (safeFocusStart - safeMargin).coerceAtLeast(0L)
    val rawEnd = safeFocusEnd + safeMargin

    val clampedMax = totalDurationMs?.coerceAtLeast(0L)
    val finalStart = if (clampedMax != null) rawStart.coerceAtMost(clampedMax) else rawStart
    val finalEnd = if (clampedMax != null) rawEnd.coerceAtMost(clampedMax) else rawEnd
    val clampedFocusStart = if (clampedMax != null) safeFocusStart.coerceAtMost(clampedMax) else safeFocusStart
    val clampedFocusEnd = if (clampedMax != null) safeFocusEnd.coerceAtMost(clampedMax) else safeFocusEnd

    return PlaybackWindow(
        startMs = finalStart,
        endMs = maxOf(finalStart, finalEnd),
        focusStartMs = clampedFocusStart,
        focusEndMs = maxOf(clampedFocusStart, clampedFocusEnd),
    )
}

/**
 * Etapas apresentadas em S07 (Processando / Análise local).
 */
enum class ProcessingStage(
    val label: String,
) {
    AUDIO_CAPTURED("Áudio capturado"),
    PAUSES_DETECTED("Pausas detectadas"),
    TRANSCRIBING("Transcrevendo localmente..."),
}

/**
 * Estado visual de qualidade da sessão para S08.
 */
data class QualityBadgeUi(
    val label: String,
    val description: String,
    val severity: BannerSeverity,
)

fun QualityState.toBadgeUi(): QualityBadgeUi =
    when (this) {
        QualityState.GOOD ->
            QualityBadgeUi(
                label = "Qualidade boa",
                description = "Áudio e duração suficientes para análise.",
                severity = BannerSeverity.INFO,
            )
        QualityState.DEGRADED ->
            QualityBadgeUi(
                label = "Qualidade degradada",
                description = "Há perda parcial de sinal ou clipping; interprete com cautela.",
                severity = BannerSeverity.WARNING,
            )
        QualityState.INSUFFICIENT ->
            QualityBadgeUi(
                label = "Amostra insuficiente",
                description = "Fala, palavras ou duração abaixo do mínimo para comparação.",
                severity = BannerSeverity.WARNING,
            )
        QualityState.SILENT ->
            QualityBadgeUi(
                label = "Sem fala detectada",
                description = "Não detectamos fala suficiente no áudio capturado.",
                severity = BannerSeverity.WARNING,
            )
        QualityState.NOISY ->
            QualityBadgeUi(
                label = "Ambiente ruidoso",
                description = "Ruído elevado pode afetar detecção de pausas e transcrição.",
                severity = BannerSeverity.WARNING,
            )
        QualityState.UNKNOWN ->
            QualityBadgeUi(
                label = "Qualidade não avaliada",
                description = "Não foi possível confirmar a qualidade técnica desta captura.",
                severity = BannerSeverity.WARNING,
            )
    }

fun SessionMode.displayLabelPtBr(): String =
    when (this) {
        SessionMode.FREE_SPEECH -> "Fala livre"
    }

fun FillerState.displayLabelPtBr(): String =
    when (this) {
        FillerState.CANDIDATE -> "Candidato"
        FillerState.CONFIRMED -> "Confirmado"
        FillerState.REJECTED -> "Rejeitado"
        FillerState.MANUAL -> "Manual"
    }

/**
 * Rótulo exibido em S09 quando o alinhamento temporal não é exato (SPEC §4.3, §7.4).
 */
fun TimestampQuality.approxLabelOrNull(): String? =
    when (this) {
        TimestampQuality.EXACT -> null
        TimestampQuality.APPROXIMATE,
        TimestampQuality.SEGMENT_ONLY,
        TimestampQuality.NONE,
        -> "posição aproximada"
    }

/**
 * Determina se o relatório deve ser apresentado como análise somente acústica
 * (sem transcrição / métricas textuais indisponíveis — AC01, AC06, AC12).
 */
fun isAcousticOnlyReport(
    session: Session,
    metrics: List<MetricResult>,
): Boolean {
    val textualKeys = setOf(MetricKey.WPM_GLOBAL, MetricKey.WPM_SPOKEN, MetricKey.FILLER_CANDIDATES)
    val textualMetrics = metrics.filter { it.key in textualKeys }
    // Texto digitado na revisão gera métricas mesmo quando a captura foi só acústica
    if (textualMetrics.any { it.state != MetricState.UNAVAILABLE && it.value != null }) return false
    return session.isAcousticOnly || textualMetrics.isNotEmpty()
}

/**
 * Modelo de apresentação de uma métrica individual para S08.
 * Garante que [value] seja null sempre que a métrica estiver indisponível,
 * impedindo exibição de "0 palavras/min" ou "0 muletas" falsos.
 */
data class MetricDisplayUi(
    val value: String?,
    val unit: String?,
    val unavailableReason: String?,
    val isUserEdited: Boolean = false,
)

private val ptBrLocale: Locale = Locale("pt", "BR")

fun formatClockMs(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1_000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(ptBrLocale, "%02d:%02d", minutes, seconds)
}

fun formatDurationPtBr(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1_000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return when {
        minutes == 0L -> "$seconds s"
        seconds == 0L -> "$minutes min"
        else -> "$minutes min $seconds s"
    }
}

fun formatSecondsPtBr(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1_000.0
    return String.format(ptBrLocale, "%.1f s", seconds)
}

fun formatPercentPtBr(value: Double): String = String.format(ptBrLocale, "%.1f%%", value)

fun formatWpm(value: Double): String = value.roundToInt().toString()

/** Meta da sessão já avaliada, compartilhada pelos cards e diálogos de S08. */
data class SessionGoalResult(
    val goal: TrainingGoal,
    val evaluation: GoalEvaluation,
) {
    /**
     * Número da métrica [key] com o arredondamento da meta, ou `null` se ela não é a métrica
     * avaliada. Impede que um card pareça cumprir a meta que o relatório diz não cumprida.
     */
    fun numberFor(
        key: MetricKey,
        value: Double,
    ): String? =
        if (key == goal.metricKey && evaluation.status != GoalStatus.NOT_EVALUATED) {
            goal.formatGoalNumber(value, evaluation.status)
        } else {
            null
        }
}

fun wpmText(
    value: Double,
    goalResult: SessionGoalResult?,
): String = goalResult?.numberFor(MetricKey.WPM_GLOBAL, value) ?: formatWpm(value)

fun pauseMedianText(
    value: Double,
    goalResult: SessionGoalResult?,
): String = goalResult?.numberFor(MetricKey.PAUSE_MEDIAN_MS, value)?.let { "$it s" } ?: formatSecondsPtBr(value.toLong())

/** Sem texto e sem transcrição anterior não há o que revisar; salvar criaria uma transcrição vazia. */
fun canSaveRevision(
    editedText: String,
    previousTranscript: TranscriptRevision?,
): Boolean = editedText.isNotBlank() || previousTranscript != null

fun unavailableReasonToPtBr(
    reason: String?,
    fallback: String,
): String =
    when (reason) {
        null, "" -> fallback
        "NO_SPEECH_DETECTED" -> "Não detectamos fala nesta gravação"
        "NO_ELIGIBLE_PAUSES" -> "Sem pausas elegíveis (≥ 300 ms) entre trechos de fala"
        "ASR_EMPTY_WITH_SPEECH" -> "Transcrição não retornou palavras apesar da fala detectada"
        "NO_TRANSCRIPT" -> "Sessão sem transcrição (modo acústico)"
        "VAD_NOT_VALIDATED" -> "Estimativa acústica (detector de fala ainda não validado no aparelho)"
        "NOISY_ENVIRONMENT" -> "Ambiente muito ruidoso — pausas e fala indisponíveis"
        "NO_AUDIO_SAMPLES" -> "Sem amostras de áudio disponíveis"
        "ACOUSTIC_ONLY" -> "Sem transcrição local nesta sessão."
        "INSUFFICIENT_SPEECH" -> "Tempo de fala insuficiente para estimativa."
        "INSUFFICIENT_WORDS" -> "Poucas palavras reconhecidas para estimativa."
        "NO_SPEECH" -> "Não detectamos fala suficiente."
        "NO_PAUSES" -> "Nenhuma pausa interna elegível detectada."
        "NOT_IMPLEMENTED" -> "Métrica ainda não implementada nesta versão."
        "ASR_FAILED" -> "A transcrição local falhou nesta sessão."
        "ZERO_DENOMINATOR" -> "Duração ativa insuficiente para cálculo."
        "LOW_COVERAGE" -> "Cobertura baixa de fala ou palavras."
        "NO_AUDIO_LEVEL" -> "Nível de áudio indisponível."
        else -> fallback
    }

fun resolveMetricDisplay(
    metric: MetricResult?,
    acousticOnly: Boolean,
    formatter: (Double) -> String,
    unit: String?,
    defaultUnavailableReason: String,
): MetricDisplayUi {
    if (metric == null || metric.state == MetricState.UNAVAILABLE || metric.value == null) {
        val reason =
            if (acousticOnly && metric?.reason.isNullOrBlank()) {
                "Sem transcrição local — análise acústica."
            } else {
                unavailableReasonToPtBr(metric?.reason, defaultUnavailableReason)
            }
        return MetricDisplayUi(
            value = null,
            unit = null,
            unavailableReason = reason,
            isUserEdited = false,
        )
    }

    return MetricDisplayUi(
        value = formatter(metric.value!!),
        unit = unit,
        unavailableReason = null,
        isUserEdited = metric.state == MetricState.USER_EDITED,
    )
}

fun resolveSpeechTimeDisplay(
    speechMs: Long?,
    speechRatioMetric: MetricResult?,
): MetricDisplayUi {
    if (speechRatioMetric?.state == MetricState.UNAVAILABLE) {
        return MetricDisplayUi(
            value = null,
            unit = null,
            unavailableReason =
                unavailableReasonToPtBr(
                    speechRatioMetric.reason,
                    "Tempo de fala indisponível nesta sessão.",
                ),
        )
    }
    val hasRatio =
        speechRatioMetric != null &&
            speechRatioMetric.value != null
    val effectiveMs = speechMs?.takeIf { it > 0L }
    return when {
        effectiveMs != null ->
            MetricDisplayUi(
                value = formatDurationPtBr(effectiveMs),
                unit = if (hasRatio) "(${formatPercentPtBr(speechRatioMetric!!.value!!)})" else null,
                unavailableReason = null,
            )
        hasRatio ->
            MetricDisplayUi(
                value = formatPercentPtBr(speechRatioMetric!!.value!!),
                unit = "do tempo ativo",
                unavailableReason = null,
            )
        else ->
            MetricDisplayUi(
                value = null,
                unit = null,
                unavailableReason =
                    unavailableReasonToPtBr(
                        speechRatioMetric?.reason,
                        "Tempo de fala indisponível nesta sessão.",
                    ),
            )
    }
}

/**
 * Informações científicas e metodológicas exibidas no diálogo de detalhes de cada métrica.
 */
data class MetricInfoDetail(
    val title: String,
    val formula: String,
    val version: String,
    val extraItems: List<Pair<String, String>>,
    val limitation: String,
)

fun buildWpmInfoDetail(
    detail: SessionDetail,
    wpmGlobal: MetricResult?,
    wpmSpoken: MetricResult?,
    goalResult: SessionGoalResult? = null,
): MetricInfoDetail {
    val spokenValue =
        if (
            wpmSpoken != null &&
            wpmSpoken.state != MetricState.UNAVAILABLE &&
            wpmSpoken.value != null
        ) {
            "${formatWpm(wpmSpoken.value!!)} palavras/min"
        } else {
            "Indisponível"
        }
    val globalValue =
        if (
            wpmGlobal != null &&
            wpmGlobal.state != MetricState.UNAVAILABLE &&
            wpmGlobal.value != null
        ) {
            "${wpmText(wpmGlobal.value!!, goalResult)} palavras/min"
        } else {
            "Indisponível"
        }
    return MetricInfoDetail(
        title = "Ritmo estimado (WPM)",
        formula = "WPM global = 60 × palavras / duração ativa (s). Pausas manuais são excluídas.",
        version = wpmGlobal?.algorithmVersion ?: detail.session.metricsVersion,
        extraItems =
            listOf(
                "WPM global" to globalValue,
                "WPM falado (apenas intervalos de fala)" to spokenValue,
                "Duração ativa" to formatDurationPtBr(detail.session.durationActiveMs),
            ),
        limitation = "Estimativa dependente da qualidade da transcrição local. Não é medida de dicção, fluência ou competência comunicativa.",
    )
}

fun buildSpeechTimeInfoDetail(
    detail: SessionDetail,
    speechRatio: MetricResult?,
): MetricInfoDetail {
    val speechUnavailable = speechRatio?.state == MetricState.UNAVAILABLE
    val ratioText =
        if (
            speechRatio != null &&
            !speechUnavailable &&
            speechRatio.value != null
        ) {
            formatPercentPtBr(speechRatio.value!!)
        } else {
            "Indisponível"
        }
    val spokenTimeText =
        if (speechUnavailable) {
            "Indisponível"
        } else {
            detail.session.speechMs
                ?.takeIf { it > 0L }
                ?.let(::formatDurationPtBr) ?: "Indisponível"
        }
    return MetricInfoDetail(
        title = "Tempo de fala",
        formula = "Proporção de fala = segundos com fala detectada (VAD) / duração ativa (s) × 100.",
        version = speechRatio?.algorithmVersion ?: detail.session.metricsVersion,
        extraItems =
            listOf(
                "Tempo falado" to spokenTimeText,
                "Duração ativa" to formatDurationPtBr(detail.session.durationActiveMs),
                "Proporção de fala" to ratioText,
            ),
        limitation = "Silêncio medido por detector acústico de atividade de voz (VAD). Ruído de fundo ou respirações fortes podem afetar a detecção.",
    )
}

fun buildPauseInfoDetail(
    detail: SessionDetail,
    pauseMedian: MetricResult?,
    pauseMean: MetricResult?,
    pauseP90: MetricResult?,
    pauseCount: MetricResult?,
    goalResult: SessionGoalResult? = null,
): MetricInfoDetail {
    fun fmtPause(
        metric: MetricResult?,
        format: (Double) -> String = { formatSecondsPtBr(it.toLong()) },
    ): String =
        if (
            metric != null &&
            metric.state != MetricState.UNAVAILABLE &&
            metric.value != null
        ) {
            format(metric.value!!)
        } else {
            "Indisponível"
        }

    val countText =
        if (
            pauseCount != null &&
            pauseCount.state != MetricState.UNAVAILABLE &&
            pauseCount.value != null
        ) {
            pauseCount.value!!.roundToInt().toString()
        } else {
            "Indisponível"
        }

    return MetricInfoDetail(
        title = "Pausas internas",
        formula = "Intervalos internos entre regiões de fala ≥ 300 ms, excluindo bordas inicial/final e pausas manuais.",
        version = pauseMedian?.algorithmVersion ?: detail.session.metricsVersion,
        extraItems =
            listOf(
                "Mediana" to fmtPause(pauseMedian) { pauseMedianText(it, goalResult) },
                "Média" to fmtPause(pauseMean),
                "Percentil 90 (P90)" to fmtPause(pauseP90),
                "Contagem de pausas elegíveis" to countText,
            ),
        limitation = "Pausas fazem parte da fala natural. A mediana é exibida em destaque por sofrer menos distorção de pausas isoladas muito longas.",
    )
}

fun buildFillerInfoDetail(
    detail: SessionDetail,
    fillerCount: MetricResult?,
    fillerPerMin: MetricResult?,
    fillerPer100: MetricResult?,
    goalResult: SessionGoalResult? = null,
): MetricInfoDetail {
    fun fmtRate(
        metric: MetricResult?,
        suffix: String,
    ): String =
        if (
            metric != null &&
            metric.state != MetricState.UNAVAILABLE &&
            metric.value != null
        ) {
            val number =
                goalResult?.numberFor(metric.key, metric.value!!)
                    ?: String.format(ptBrLocale, "%.1f", metric.value!!)
            "$number $suffix"
        } else {
            "Indisponível"
        }

    val confirmed = detail.fillers.count { it.state == FillerState.CONFIRMED || it.state == FillerState.MANUAL }
    val candidates = detail.fillers.count { it.state == FillerState.CANDIDATE }
    val rejected = detail.fillers.count { it.state == FillerState.REJECTED }

    return MetricInfoDetail(
        title = "Candidatos a muletas",
        formula = "Correspondência por regras sobre termos versionados na transcrição local. Revisões do usuário atualizam a contagem como USER_EDITED.",
        version = fillerCount?.algorithmVersion ?: detail.session.metricsVersion,
        extraItems =
            listOf(
                "Candidatos em aberto" to candidates.toString(),
                "Confirmados / manuais" to confirmed.toString(),
                "Rejeitados" to rejected.toString(),
                "Por minuto ativo" to fmtRate(fillerPerMin, "/min"),
                "Por 100 palavras" to fmtRate(fillerPer100, "/100 palavras"),
            ),
        limitation = "Alguns termos (ex.: \"tipo\", \"então\", \"é\") podem ter uso semântico legítimo. Revise no trecho antes de interpretar como hábito.",
    )
}

/**
 * Atualiza a classificação de um [FillerEvent] na lista em memória para revisão (AC07).
 */
fun updateFillerState(
    fillers: List<FillerEvent>,
    targetId: String,
    newState: FillerState,
): List<FillerEvent> =
    fillers.map { filler ->
        if (filler.id == targetId) {
            filler.copy(
                state = newState,
                source = FillerSource.USER,
            )
        } else {
            filler
        }
    }

/**
 * Tenta localizar um intervalo aproximado de âncora para o card PRÓXIMO TREINO.
 */
fun resolveCoachTipAnchor(
    tip: CoachTip,
    fillers: List<FillerEvent>,
): Interval? {
    val referenced =
        fillers.firstOrNull {
            it.id.isNotBlank() &&
                tip.evidenceRefsJson.contains("\"${it.id}\"") &&
                it.startMs != null &&
                it.endMs != null
        }
    return referenced?.let { Interval(it.startMs!!, maxOf(it.startMs!!, it.endMs!!)) }
}

/**
 * Determina a qualidade temporal exibida em S09 para o trecho selecionado.
 */
fun resolveTimestampQualityForFiller(
    detail: SessionDetail,
    filler: FillerEvent?,
): TimestampQuality {
    val words = detail.latestTranscript?.words.orEmpty()
    if (words.isEmpty() || filler == null) return TimestampQuality.APPROXIMATE
    val match = words.getOrNull(filler.tokenStart)
    return match?.timestampQuality ?: TimestampQuality.APPROXIMATE
}

/** Resultado da meta por extenso em S08. A situação está sempre no texto, nunca só na cor. */
fun goalResultText(
    goal: TrainingGoal,
    evaluation: GoalEvaluation,
): String {
    val estimate = if (evaluation.isEstimate) " (estimativa)" else ""
    val value = evaluation.value?.let { ": ${goal.formatGoalValue(it, evaluation.status)}" }
    return when (evaluation.status) {
        GoalStatus.MET -> "Dentro da meta${value.orEmpty()}$estimate"
        GoalStatus.ABOVE -> "Acima da meta${value.orEmpty()}$estimate"
        GoalStatus.BELOW ->
            if (value != null) {
                "Abaixo da meta$value$estimate"
            } else {
                "Abaixo da meta: nenhuma pausa de 0,3 s ou mais identificada$estimate"
            }
        GoalStatus.NOT_EVALUATED ->
            when (evaluation.notEvaluatedReason) {
                GoalNotEvaluatedReason.LOW_QUALITY -> "Não avaliada: a gravação não teve qualidade ou duração suficiente."
                GoalNotEvaluatedReason.FEW_WORDS -> "Não avaliada: a transcrição tem poucas palavras."
                GoalNotEvaluatedReason.NO_TRANSCRIPT -> "Não avaliada: esta meta precisa de transcrição."
                else -> "Não avaliada: medida indisponível nesta sessão."
            }
    }
}
