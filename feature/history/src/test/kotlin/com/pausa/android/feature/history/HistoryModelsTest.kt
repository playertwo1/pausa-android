package com.pausa.android.feature.history

import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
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
}
