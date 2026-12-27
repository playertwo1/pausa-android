package com.pausa.android.core.domain.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Metas de treino oferecidas em S03/S04 (SPEC §5.3, §5.5 e §6.1, ADR-006).
 *
 * Os alvos são heurísticas iniciais de treino, não normas de fala. O usuário escolhe a meta;
 * nenhuma é ativada automaticamente.
 */
enum class GoalPreset(
    val label: String,
    val metricKey: MetricKey,
    val requiresTranscript: Boolean,
) {
    PAUSE_BETWEEN_IDEAS("Pausar entre ideias", MetricKey.PAUSE_MEDIAN_MS, requiresTranscript = false),
    PACE_IN_RANGE("Manter o ritmo na faixa", MetricKey.WPM_GLOBAL, requiresTranscript = true),
    FEWER_FILLERS("Usar menos muletas", MetricKey.FILLER_PER_MIN, requiresTranscript = true),
    ;

    fun toGoal(
        id: String,
        createdAtUtcMs: Long,
        wpmMin: Int,
        wpmMax: Int,
        mode: SessionMode = SessionMode.FREE_SPEECH,
    ): TrainingGoal =
        TrainingGoal(
            id = id,
            mode = mode,
            metricKey = metricKey,
            targetMin =
                when (this) {
                    PAUSE_BETWEEN_IDEAS -> PAUSE_MEDIAN_TARGET_MS
                    PACE_IN_RANGE -> wpmMin.toDouble()
                    FEWER_FILLERS -> null
                },
            targetMax =
                when (this) {
                    PAUSE_BETWEEN_IDEAS -> null
                    PACE_IN_RANGE -> wpmMax.toDouble()
                    FEWER_FILLERS -> FILLERS_PER_MIN_TARGET
                },
            label = label,
            createdAtUtcMs = createdAtUtcMs,
            active = true,
        )

    companion object {
        const val PAUSE_MEDIAN_TARGET_MS = 700.0
        const val FILLERS_PER_MIN_TARGET = 1.5

        fun of(goal: TrainingGoal?): GoalPreset? = entries.firstOrNull { it.metricKey == goal?.metricKey }
    }
}

enum class GoalStatus { MET, BELOW, ABOVE, NOT_EVALUATED }

enum class GoalNotEvaluatedReason { LOW_QUALITY, NO_TRANSCRIPT, FEW_WORDS, METRIC_UNAVAILABLE }

/** Fala mínima para um relatório comparável (SPEC §5.1). O motor de métricas usa o mesmo valor. */
const val MIN_COMPARABLE_SPEECH_MS = 15_000L

/**
 * Resultado de uma meta em uma sessão. [value] é null quando não avaliada ou quando nenhuma
 * pausa elegível foi encontrada: nesse caso a ausência de pausas é o resultado, não um zero.
 */
data class GoalEvaluation(
    val status: GoalStatus,
    val value: Double? = null,
    val isEstimate: Boolean = false,
    val notEvaluatedReason: GoalNotEvaluatedReason? = null,
)

/**
 * Avalia a meta apenas com métricas do motor determinístico. Usada pelo treinador e por S08.
 *
 * `INSUFFICIENT` também cobre transcrição com poucas palavras. Nesse caso, com fala suficiente,
 * só as metas que dependem de texto deixam de ser avaliadas: áudio e pausas continuam válidos.
 */
fun TrainingGoal.evaluate(
    quality: QualityState,
    speechMs: Long?,
    metrics: List<MetricResult>,
): GoalEvaluation {
    val onlyFewWords = quality == QualityState.INSUFFICIENT && (speechMs ?: 0L) >= MIN_COMPARABLE_SPEECH_MS
    if (quality in LOW_QUALITY_STATES && !onlyFewWords) return notEvaluated(GoalNotEvaluatedReason.LOW_QUALITY)

    val metric = metrics.firstOrNull { it.key == metricKey }
    val value = metric?.value
    if (onlyFewWords && metricKey in TRANSCRIPT_KEYS && value != null) {
        return notEvaluated(GoalNotEvaluatedReason.FEW_WORDS)
    }
    if (metric == null || value == null || metric.state == MetricState.UNAVAILABLE) {
        val pauseCount = metrics.firstOrNull { it.key == MetricKey.PAUSE_COUNT }
        return when {
            metricKey in PAUSE_DURATION_KEYS && targetMin != null && pauseCount?.value == 0.0 ->
                GoalEvaluation(GoalStatus.BELOW, isEstimate = pauseCount.state == MetricState.ESTIMATED)
            metricKey in TRANSCRIPT_KEYS -> notEvaluated(GoalNotEvaluatedReason.NO_TRANSCRIPT)
            else -> notEvaluated(GoalNotEvaluatedReason.METRIC_UNAVAILABLE)
        }
    }

    val min = targetMin
    val max = targetMax
    val status =
        when {
            min != null && value < min -> GoalStatus.BELOW
            max != null && value > max -> GoalStatus.ABOVE
            else -> GoalStatus.MET
        }
    return GoalEvaluation(status, value, isEstimate = metric.state == MetricState.ESTIMATED)
}

/** Alvo por extenso, por exemplo "Pausa mediana de 0,70 s ou mais". */
fun TrainingGoal.targetDescription(): String {
    val name =
        when (metricKey) {
            MetricKey.PAUSE_MEDIAN_MS -> "Pausa mediana"
            MetricKey.WPM_GLOBAL -> "Ritmo"
            MetricKey.FILLER_PER_MIN -> "Candidatos a muletas"
            else -> label
        }
    val min = targetMin
    val max = targetMax
    return when {
        min != null && max != null -> "$name entre ${formatPtBr(min, 0)} e ${formatGoalValue(max)}"
        min != null -> "$name de ${formatGoalValue(min)} ou mais"
        max != null -> "$name até ${formatGoalValue(max)}"
        else -> name
    }
}

/**
 * Formata um valor na unidade da meta. O arredondamento segue o [status] para nunca exibir
 * um número que pareça cumprir a meta quando ela não foi cumprida.
 */
fun TrainingGoal.formatGoalValue(
    value: Double,
    status: GoalStatus = GoalStatus.MET,
): String {
    val number = formatGoalNumber(value, status)
    return when (metricKey) {
        MetricKey.PAUSE_MEDIAN_MS, MetricKey.PAUSE_MEAN_MS, MetricKey.PAUSE_P90_MS -> "$number s"
        MetricKey.WPM_GLOBAL, MetricKey.WPM_SPOKEN -> "$number palavras/min"
        MetricKey.FILLER_PER_MIN -> "$number por minuto"
        else -> number
    }
}

/** Só o número de [formatGoalValue], para telas que já mostram a unidade (pausas em segundos). */
fun TrainingGoal.formatGoalNumber(
    value: Double,
    status: GoalStatus,
): String {
    val rounding =
        when (status) {
            GoalStatus.BELOW -> RoundingMode.FLOOR
            GoalStatus.ABOVE -> RoundingMode.CEILING
            else -> RoundingMode.HALF_UP
        }
    return when (metricKey) {
        MetricKey.PAUSE_MEDIAN_MS, MetricKey.PAUSE_MEAN_MS, MetricKey.PAUSE_P90_MS ->
            formatPtBr(value / 1_000.0, 2, rounding)
        MetricKey.WPM_GLOBAL, MetricKey.WPM_SPOKEN -> formatPtBr(value, 0, rounding)
        else -> formatPtBr(value, 1, rounding)
    }
}

private fun formatPtBr(
    value: Double,
    decimals: Int,
    rounding: RoundingMode = RoundingMode.HALF_UP,
): String = String.format(PT_BR, "%.${decimals}f", BigDecimal.valueOf(value).setScale(decimals, rounding))

private fun notEvaluated(reason: GoalNotEvaluatedReason) = GoalEvaluation(GoalStatus.NOT_EVALUATED, notEvaluatedReason = reason)

private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

private val LOW_QUALITY_STATES =
    setOf(QualityState.SILENT, QualityState.INSUFFICIENT, QualityState.DEGRADED, QualityState.NOISY)

private val PAUSE_DURATION_KEYS =
    setOf(MetricKey.PAUSE_MEDIAN_MS, MetricKey.PAUSE_MEAN_MS, MetricKey.PAUSE_P90_MS)

private val TRANSCRIPT_KEYS =
    setOf(
        MetricKey.WPM_GLOBAL,
        MetricKey.WPM_SPOKEN,
        MetricKey.FILLER_CANDIDATES,
        MetricKey.FILLER_PER_MIN,
        MetricKey.FILLER_PER_100_WORDS,
    )
