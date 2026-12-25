package com.pausa.android.feature.history

import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.SessionSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryModelsTest {
    private val baseUtcMs = 1_766_000_000_000L
    private val dayMs = 86_400_000L

    private fun makeItem(
        id: String,
        createdAtUtcMs: Long,
        wpmGlobal: Double?,
        modelId: String? = "whisper-base-q5",
        metricsVersion: String = "1.0.0",
        qualityState: QualityState = QualityState.GOOD,
        isAcousticOnly: Boolean = false,
        mode: SessionMode = SessionMode.FREE_SPEECH,
    ): HistoryItemUi =
        HistoryItemUi(
            session =
                Session(
                    id = id,
                    createdAtUtcMs = createdAtUtcMs,
                    mode = mode,
                    durationActiveMs = 180_000L,
                    status = SessionStatus.SAVED,
                    modelId = modelId,
                    metricsVersion = metricsVersion,
                    qualityState = qualityState,
                    isAcousticOnly = isAcousticOnly,
                ),
            wpmGlobal = wpmGlobal,
            pauseMedianMs = 1_000.0,
            isAcousticOnly = isAcousticOnly,
        )

    @Test
    fun `menos de 3 sessoes validas retorna baseline null`() {
        val items =
            listOf(
                makeItem("s1", baseUtcMs, wpmGlobal = 150.0),
                makeItem("s2", baseUtcMs + dayMs, wpmGlobal = 140.0),
            )

        val series = buildEvolutionSeries(items)

        assertEquals(1, series.size)
        assertEquals(2, series.first().points.size)
        assertNull(series.first().baselineMedianWpm)
    }

    @Test
    fun `exatamente 3 sessoes validas calcula mediana real independente da ordem cronologica`() {
        // Ordem cronológica: 180 -> 120 -> 150.
        // A mediana real é 150.0 (não o elemento do meio cronológico 120.0).
        val items =
            listOf(
                makeItem("s3", baseUtcMs + 2 * dayMs, wpmGlobal = 150.0),
                makeItem("s1", baseUtcMs, wpmGlobal = 180.0),
                makeItem("s2", baseUtcMs + dayMs, wpmGlobal = 120.0),
            )

        val series = buildEvolutionSeries(items)

        assertEquals(1, series.size)
        val first = series.first()
        assertEquals(listOf("s1", "s2", "s3"), first.points.map { it.sessionId })
        assertNotNull(first.baselineMedianWpm)
        assertEquals(150.0, first.baselineMedianWpm!!, 0.001)
    }

    @Test
    fun `mais de 3 sessoes mantem baseline baseada apenas nas 3 primeiras qualificadas`() {
        val items =
            listOf(
                makeItem("s1", baseUtcMs, wpmGlobal = 170.0),
                makeItem("s2", baseUtcMs + dayMs, wpmGlobal = 150.0),
                makeItem("s3", baseUtcMs + 2 * dayMs, wpmGlobal = 160.0),
                makeItem("s4", baseUtcMs + 3 * dayMs, wpmGlobal = 110.0),
                makeItem("s5", baseUtcMs + 4 * dayMs, wpmGlobal = 105.0),
            )

        val series = buildEvolutionSeries(items).single()

        assertEquals(5, series.points.size)
        assertEquals(160.0, series.baselineMedianWpm!!, 0.001)
    }

    @Test
    fun `modelos e versoes de metrica diferentes geram series separadas`() {
        val items =
            listOf(
                makeItem("a1", baseUtcMs, wpmGlobal = 150.0, modelId = "whisper-tiny", metricsVersion = "1.0.0"),
                makeItem("a2", baseUtcMs + dayMs, wpmGlobal = 155.0, modelId = "whisper-tiny", metricsVersion = "1.0.0"),
                makeItem("a3", baseUtcMs + 2 * dayMs, wpmGlobal = 160.0, modelId = "whisper-tiny", metricsVersion = "1.0.0"),
                makeItem("b1", baseUtcMs + 3 * dayMs, wpmGlobal = 130.0, modelId = "whisper-base", metricsVersion = "1.0.0"),
                makeItem("c1", baseUtcMs + 4 * dayMs, wpmGlobal = 140.0, modelId = "whisper-tiny", metricsVersion = "1.1.0"),
            )

        val series = buildEvolutionSeries(items)

        assertEquals(3, series.size)

        val tinyV1 = series.first { it.modelId == "whisper-tiny" && it.metricsVersion == "1.0.0" }
        assertEquals(3, tinyV1.points.size)
        assertEquals(155.0, tinyV1.baselineMedianWpm!!, 0.001)

        val baseV1 = series.first { it.modelId == "whisper-base" && it.metricsVersion == "1.0.0" }
        assertEquals(1, baseV1.points.size)
        assertNull(baseV1.baselineMedianWpm)

        val tinyV11 = series.first { it.modelId == "whisper-tiny" && it.metricsVersion == "1.1.0" }
        assertEquals(1, tinyV11.points.size)
        assertNull(tinyV11.baselineMedianWpm)
    }

    @Test
    fun `exclui sessoes sem wpm ou com qualidade diferente de GOOD`() {
        val items =
            listOf(
                makeItem("ok1", baseUtcMs, wpmGlobal = 150.0, qualityState = QualityState.GOOD),
                makeItem("acoustic", baseUtcMs + dayMs, wpmGlobal = null, isAcousticOnly = true),
                makeItem("degraded", baseUtcMs + 2 * dayMs, wpmGlobal = 200.0, qualityState = QualityState.DEGRADED),
                makeItem("insufficient", baseUtcMs + 3 * dayMs, wpmGlobal = 190.0, qualityState = QualityState.INSUFFICIENT),
                makeItem("silent", baseUtcMs + 4 * dayMs, wpmGlobal = 0.0, qualityState = QualityState.SILENT),
            )

        val series = buildEvolutionSeries(items).single()

        assertEquals(listOf("ok1"), series.points.map { it.sessionId })
        assertNull(series.baselineMedianWpm)
    }

    @Test
    fun `filtro de periodo respeita janelas de 7 dias, 30 dias e todos`() {
        val now = baseUtcMs + 60 * dayMs
        val items =
            listOf(
                makeItem("recente", now - 2 * dayMs, wpmGlobal = 140.0),
                makeItem("meio", now - 20 * dayMs, wpmGlobal = 150.0),
                makeItem("antiga", now - 45 * dayMs, wpmGlobal = 160.0),
            )

        val last7 = filterHistoryItems(items, HistoryPeriodFilter.DAYS_7, nowUtcMs = now)
        assertEquals(listOf("recente"), last7.map { it.session.id })

        val last30 = filterHistoryItems(items, HistoryPeriodFilter.DAYS_30, nowUtcMs = now)
        assertEquals(listOf("recente", "meio"), last30.map { it.session.id })

        val all = filterHistoryItems(items, HistoryPeriodFilter.ALL, nowUtcMs = now)
        assertEquals(listOf("recente", "meio", "antiga"), all.map { it.session.id })
    }

    @Test
    fun `lista vazia retorna nenhuma serie`() {
        assertTrue(buildEvolutionSeries(emptyList()).isEmpty())
    }

    @Test
    fun `fromSessionSummary e buildEvolutionSeries correspondem ao mapeamento legado de SessionDetail`() {
        fun legacyMap(detail: SessionDetail): HistoryItemUi {
            val wpmMetric = detail.metrics.firstOrNull { it.key == MetricKey.WPM_GLOBAL }
            val pauseMetric = detail.metrics.firstOrNull { it.key == MetricKey.PAUSE_MEDIAN_MS }
            return HistoryItemUi(
                session = detail.session,
                wpmGlobal = wpmMetric?.takeIf { it.state != MetricState.UNAVAILABLE }?.value,
                pauseMedianMs = pauseMetric?.takeIf { it.state != MetricState.UNAVAILABLE }?.value,
                isAcousticOnly =
                    detail.session.isAcousticOnly ||
                        wpmMetric == null ||
                        wpmMetric.state == MetricState.UNAVAILABLE,
            )
        }

        fun toSummary(detail: SessionDetail): SessionSummary =
            SessionSummary(
                session = detail.session,
                wpmGlobal =
                    detail.metrics
                        .firstOrNull { it.key == MetricKey.WPM_GLOBAL && it.state != MetricState.UNAVAILABLE }
                        ?.value,
                pauseMedianMs =
                    detail.metrics
                        .firstOrNull { it.key == MetricKey.PAUSE_MEDIAN_MS && it.state != MetricState.UNAVAILABLE }
                        ?.value,
            )

        val details =
            listOf(
                // GOOD session with valid WPM and pause
                SessionDetail(
                    session =
                        Session(
                            id = "s-good-1",
                            createdAtUtcMs = baseUtcMs,
                            mode = SessionMode.FREE_SPEECH,
                            durationActiveMs = 180_000L,
                            status = SessionStatus.SAVED,
                            modelId = "whisper-base-q5",
                            metricsVersion = "1.0.0",
                            qualityState = QualityState.GOOD,
                            revision = 1,
                        ),
                    audioAsset = null,
                    segments = emptyList(),
                    latestTranscript = null,
                    speechIntervals = emptyList(),
                    metrics =
                        listOf(
                            MetricResult(MetricKey.WPM_GLOBAL, 145.0, "words/min", 0.95, MetricState.ESTIMATED),
                            MetricResult(MetricKey.PAUSE_MEDIAN_MS, 780.0, "ms", 1.0, MetricState.MEASURED),
                        ),
                    fillers = emptyList(),
                    tip = null,
                ),
                // Multi-revision session (revision 2) with updated WPM
                SessionDetail(
                    session =
                        Session(
                            id = "s-multi-rev",
                            createdAtUtcMs = baseUtcMs + dayMs,
                            mode = SessionMode.FREE_SPEECH,
                            durationActiveMs = 180_000L,
                            status = SessionStatus.SAVED,
                            modelId = "whisper-base-q5",
                            metricsVersion = "1.0.0",
                            qualityState = QualityState.GOOD,
                            revision = 2,
                        ),
                    audioAsset = null,
                    segments = emptyList(),
                    latestTranscript = null,
                    speechIntervals = emptyList(),
                    metrics =
                        listOf(
                            MetricResult(MetricKey.WPM_GLOBAL, 152.5, "words/min", 0.98, MetricState.ESTIMATED),
                            MetricResult(MetricKey.PAUSE_MEDIAN_MS, 640.0, "ms", 1.0, MetricState.MEASURED),
                        ),
                    fillers = emptyList(),
                    tip = null,
                ),
                // Third GOOD session to trigger baseline median calculation
                SessionDetail(
                    session =
                        Session(
                            id = "s-good-3",
                            createdAtUtcMs = baseUtcMs + 2 * dayMs,
                            mode = SessionMode.FREE_SPEECH,
                            durationActiveMs = 180_000L,
                            status = SessionStatus.SAVED,
                            modelId = "whisper-base-q5",
                            metricsVersion = "1.0.0",
                            qualityState = QualityState.GOOD,
                            revision = 1,
                        ),
                    audioAsset = null,
                    segments = emptyList(),
                    latestTranscript = null,
                    speechIntervals = emptyList(),
                    metrics =
                        listOf(
                            MetricResult(MetricKey.WPM_GLOBAL, 138.0, "words/min", 0.92, MetricState.ESTIMATED),
                            MetricResult(MetricKey.PAUSE_MEDIAN_MS, null, "ms", null, MetricState.UNAVAILABLE, "NO_PAUSES"),
                        ),
                    fillers = emptyList(),
                    tip = null,
                ),
                // Session with UNAVAILABLE WPM (non-acoustic flag, but missing WPM -> isAcousticOnly = true)
                SessionDetail(
                    session =
                        Session(
                            id = "s-unavailable",
                            createdAtUtcMs = baseUtcMs + 3 * dayMs,
                            mode = SessionMode.FREE_SPEECH,
                            durationActiveMs = 180_000L,
                            status = SessionStatus.SAVED,
                            modelId = "whisper-base-q5",
                            metricsVersion = "1.0.0",
                            qualityState = QualityState.GOOD,
                            isAcousticOnly = false,
                        ),
                    audioAsset = null,
                    segments = emptyList(),
                    latestTranscript = null,
                    speechIntervals = emptyList(),
                    metrics =
                        listOf(
                            MetricResult(MetricKey.WPM_GLOBAL, null, "words/min", null, MetricState.UNAVAILABLE, "LOW_CONF"),
                            MetricResult(MetricKey.PAUSE_MEDIAN_MS, 900.0, "ms", 1.0, MetricState.MEASURED),
                        ),
                    fillers = emptyList(),
                    tip = null,
                ),
                // Explicit acoustic-only session with no metrics
                SessionDetail(
                    session =
                        Session(
                            id = "s-acoustic",
                            createdAtUtcMs = baseUtcMs + 4 * dayMs,
                            mode = SessionMode.FREE_SPEECH,
                            durationActiveMs = 180_000L,
                            status = SessionStatus.SAVED,
                            modelId = null,
                            metricsVersion = "1.0.0",
                            qualityState = QualityState.GOOD,
                            isAcousticOnly = true,
                        ),
                    audioAsset = null,
                    segments = emptyList(),
                    latestTranscript = null,
                    speechIntervals = emptyList(),
                    metrics = emptyList(),
                    fillers = emptyList(),
                    tip = null,
                ),
            )

        val legacyItems = details.map(::legacyMap)
        val summaryItems = details.map { HistoryItemUi.fromSessionSummary(toSummary(it)) }

        assertEquals(legacyItems, summaryItems)
        assertEquals(buildEvolutionSeries(legacyItems), buildEvolutionSeries(summaryItems))
    }
}
