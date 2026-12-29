package com.pausa.android.feature.history

import com.pausa.android.core.domain.format.PT_BR_LOCALE
import com.pausa.android.core.domain.format.formatModeLabel
import com.pausa.android.core.domain.format.formatModelDisplayName
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

const val MIN_BASELINE_SESSIONS = 3
const val PERSONAL_TARGET_WPM_MIN = 120.0
const val PERSONAL_TARGET_WPM_MAX = 160.0
private const val MILLIS_PER_DAY = 86_400_000L

private val shortDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM", PT_BR_LOCALE)

enum class HistoryPeriodFilter(
    val label: String,
    val days: Int?,
) {
    DAYS_7("7 dias", 7),
    DAYS_30("30 dias", 30),
    ALL("Todos", null),
}

data class HistoryItemUi(
    val session: Session,
    val wpmGlobal: Double?,
    val pauseMedianMs: Double?,
    val isAcousticOnly: Boolean,
) {
    companion object {
        fun fromSessionSummary(summary: SessionSummary): HistoryItemUi =
            HistoryItemUi(
                session = summary.session,
                wpmGlobal = summary.wpmGlobal,
                pauseMedianMs = summary.pauseMedianMs,
                isAcousticOnly = summary.session.isAcousticOnly || summary.wpmGlobal == null,
            )
    }
}

data class EvolutionPoint(
    val sessionId: String,
    val createdAtUtcMs: Long,
    val wpmGlobal: Double,
    val modelId: String?,
    val metricsVersion: String,
)

data class EvolutionSeries(
    val key: String,
    val label: String,
    val modelId: String?,
    val metricsVersion: String,
    val points: List<EvolutionPoint>,
    val baselineMedianWpm: Double?,
)

private data class SeriesGroupKey(
    val mode: SessionMode,
    val modelId: String?,
    val metricsVersion: String,
)

/**
 * Constrói séries de evolução separando estritamente por (mode, modelId, metricsVersion)
 * para nunca misturar sessões incompatíveis (SPEC §5.3 e AC10).
 *
 * Considera apenas sessões com [HistoryItemUi.wpmGlobal] finito/não-nulo e
 * [QualityState.GOOD]. Calcula [EvolutionSeries.baselineMedianWpm] como a mediana
 * real das 3 primeiras sessões qualificadas em ordem cronológica (ou `null` se < 3).
 */
fun buildEvolutionSeries(items: List<HistoryItemUi>): List<EvolutionSeries> {
    val qualified =
        items.filter { item ->
            val wpm = item.wpmGlobal
            !item.isAcousticOnly &&
                wpm != null &&
                wpm.isFinite() &&
                item.session.qualityState == QualityState.GOOD
        }

    if (qualified.isEmpty()) return emptyList()

    return qualified
        .groupBy { item ->
            SeriesGroupKey(
                mode = item.session.mode,
                modelId = item.session.modelId,
                metricsVersion = item.session.metricsVersion,
            )
        }.entries
        .map { (groupKey, groupItems) ->
            val sortedItems =
                groupItems.sortedWith(
                    compareBy<HistoryItemUi>({ it.session.createdAtUtcMs }, { it.session.id }),
                )
            val points =
                sortedItems.map { item ->
                    EvolutionPoint(
                        sessionId = item.session.id,
                        createdAtUtcMs = item.session.createdAtUtcMs,
                        wpmGlobal = requireNotNull(item.wpmGlobal),
                        modelId = item.session.modelId,
                        metricsVersion = item.session.metricsVersion,
                    )
                }

            val baselineMedianWpm =
                if (points.size >= MIN_BASELINE_SESSIONS) {
                    medianOf(points.take(MIN_BASELINE_SESSIONS).map { it.wpmGlobal })
                } else {
                    null
                }

            val modelLabel = groupKey.modelId?.let(::formatModelDisplayName) ?: "Sem modelo"
            val modeText = formatModeLabel(groupKey.mode)
            EvolutionSeries(
                key = "${groupKey.mode.name}|${groupKey.modelId.orEmpty()}|${groupKey.metricsVersion}",
                label = "$modeText · $modelLabel",
                modelId = groupKey.modelId,
                metricsVersion = groupKey.metricsVersion,
                points = points,
                baselineMedianWpm = baselineMedianWpm,
            )
        }.sortedWith(
            compareByDescending<EvolutionSeries> { it.points.maxOfOrNull(EvolutionPoint::createdAtUtcMs) ?: 0L }
                .thenBy { it.label },
        )
}

/**
 * Filtra itens do histórico por período e modo, retornando em ordem cronológica decrescente.
 */
fun filterHistoryItems(
    items: List<HistoryItemUi>,
    periodFilter: HistoryPeriodFilter,
    modeFilter: SessionMode = SessionMode.FREE_SPEECH,
    nowUtcMs: Long = System.currentTimeMillis(),
): List<HistoryItemUi> {
    val minUtcMs =
        periodFilter.days?.let { days ->
            nowUtcMs - days * MILLIS_PER_DAY
        }

    return items
        .filter { item ->
            item.session.mode == modeFilter &&
                (minUtcMs == null || item.session.createdAtUtcMs >= minUtcMs)
        }.sortedWith(
            compareByDescending<HistoryItemUi> { it.session.createdAtUtcMs }
                .thenByDescending { it.session.id },
        )
}

private fun medianOf(values: List<Double>): Double {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) {
        sorted[mid]
    } else {
        (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}

internal fun formatHistoryDate(
    utcMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String {
    val formatted =
        Instant
            .ofEpochMilli(utcMs)
            .atZone(zoneId)
            .format(shortDateFormatter)
    return formatted.replace(".", "")
}

internal fun formatBaselineDelta(deltaWpm: Double): String {
    val rounded = deltaWpm.roundToInt()
    return when {
        rounded > 0 -> "+$rounded"
        rounded < 0 -> "$rounded"
        else -> "0"
    }
}

internal fun describeBaselineDelta(deltaWpm: Double): String {
    val rounded = deltaWpm.roundToInt()
    return when {
        rounded > 0 -> "$rounded acima da base"
        rounded < 0 -> "${abs(rounded)} abaixo da base"
        else -> "na linha de base"
    }
}
