package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionMode

/**
 * Chave de compatibilidade de série histórica (AC10 e ADR-005).
 * Nunca mistura modos, modelos ASR ou versões de algoritmo diferentes.
 */
data class SeriesKey(
    val mode: SessionMode,
    val modelId: String?,
    val metricsVersion: String,
)

/**
 * Entrada para cálculo de baseline pessoal.
 */
data class BaselineEntry(
    val session: Session,
    val report: AnalysisReport,
)

/**
 * Baseline calculado pela mediana das 3 primeiras sessões qualificadas comparáveis (AC10).
 */
data class BaselineSummary(
    val seriesKey: SeriesKey,
    val sampleSessionIds: List<String>,
    val medians: Map<MetricKey, Double>,
)

/**
 * Calculadora de linha de base pessoal (SPEC §5.3 e AC10).
 *
 * - Usa as 3 primeiras sessões qualificadas (`qualityState == GOOD`) ordenadas por `createdAtUtcMs`.
 * - Exige compatibilidade exata de `mode`, `modelId` e `metricsVersion`.
 * - Retorna `null` se houver menos de 3 sessões válidas compatíveis.
 */
object BaselineCalculator {
    const val REQUIRED_SESSIONS = 3

    fun calculate(
        entries: List<BaselineEntry>,
        seriesKey: SeriesKey,
        includeUserEdited: Boolean = false,
    ): BaselineSummary? {
        val eligible =
            entries
                .filter { entry ->
                    entry.session.mode == seriesKey.mode &&
                        entry.session.modelId == seriesKey.modelId &&
                        entry.session.metricsVersion == seriesKey.metricsVersion &&
                        entry.report.metricsVersion == seriesKey.metricsVersion &&
                        entry.session.qualityState == QualityState.GOOD &&
                        entry.report.qualityState == QualityState.GOOD
                }.sortedBy { it.session.createdAtUtcMs }
                .take(REQUIRED_SESSIONS)

        if (eligible.size < REQUIRED_SESSIONS) return null

        val allKeys =
            eligible
                .flatMap { it.report.metrics }
                .map { it.key }
                .toSet()

        val medians = mutableMapOf<MetricKey, Double>()
        for (key in allKeys) {
            val values =
                eligible.mapNotNull { entry ->
                    val metric = entry.report.metrics.firstOrNull { it.key == key }
                    if (metric == null || metric.state == MetricState.UNAVAILABLE || metric.value == null) {
                        null
                    } else if (!includeUserEdited && metric.state == MetricState.USER_EDITED) {
                        null
                    } else {
                        metric.value
                    }
                }
            if (values.size == REQUIRED_SESSIONS) {
                medians[key] = DeterministicMetricsEngine.percentile(values.sorted(), 0.5)
            }
        }

        return BaselineSummary(
            seriesKey = seriesKey,
            sampleSessionIds = eligible.map { it.session.id },
            medians = medians,
        )
    }

    /**
     * Separa entradas em séries incompatíveis agrupando por [SeriesKey].
     */
    fun groupCompatibleSeries(entries: List<BaselineEntry>): Map<SeriesKey, List<BaselineEntry>> =
        entries.groupBy { entry ->
            SeriesKey(
                mode = entry.session.mode,
                modelId = entry.session.modelId,
                metricsVersion = entry.session.metricsVersion,
            )
        }
}
