package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.AnalysisInput
import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Transcript
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Valida a fixture determinística obrigatória da SPEC §5.2 e ADR-005.
 *
 * - Relógio de parede: 210 s (com 30 s de pausa manual removidos) -> 180 s ativos.
 * - Fala: 120 s (4 regiões de 30 s separadas por 3 pausas elegíveis: 0,5 s / 1,0 s / 1,5 s).
 * - Palavras: 240.
 * - Candidatos a muletas: 6 ("né").
 *
 * Saídas esperadas:
 * - WPM global = 80.0
 * - WPM falado = 120.0
 * - Proporção de fala = 66.6667% (2/3 * 100)
 * - Candidatos/min = 2.0
 * - Candidatos/100 palavras = 2.5
 * - Média e mediana das pausas = 1000.0 ms
 */
class SpecFixture52Test {
    private val engine = DeterministicMetricsEngine()

    private fun buildFixtureReport(
        sessionId: String = "fixture-52",
        includeManualPauseSegment: Boolean = false,
    ) = engine.analyze(
        AnalysisInput(
            sessionId = sessionId,
            durationActiveMs = 180_000L,
            // 4 regiões de fala somando exatamente 120_000 ms, com bordas de silêncio e 3 pausas internas:
            // Pausa 1: 500 ms (40_000 -> 40_500)
            // Pausa 2: 1_000 ms (70_500 -> 71_500)
            // Pausa 3: 1_500 ms (101_500 -> 103_000)
            // Silêncio inicial: 10_000 ms (não elegível); silêncio final: 47_000 ms (não elegível).
            speechIntervals =
                listOf(
                    Interval(10_000L, 40_000L),
                    Interval(40_500L, 70_500L),
                    Interval(71_500L, 101_500L),
                    Interval(103_000L, 133_000L),
                ),
            captureSegments =
                if (includeManualPauseSegment) {
                    // 210 s parede = segmento 1 [0..90s] + 30s pausa manual + segmento 2 [90s..180s] no tempo ativo.
                    // A pausa manual cai dentro de um intervalo de fala contínua (ou no limite 90_000), não criando pausa de fala.
                    listOf(
                        CaptureSegment(
                            id = "seg-1",
                            sessionId = sessionId,
                            mediaStartMs = 0L,
                            mediaEndMs = 90_000L,
                            elapsedStartMs = 0L,
                            route = "MIC",
                        ),
                        CaptureSegment(
                            id = "seg-2",
                            sessionId = sessionId,
                            mediaStartMs = 90_000L,
                            mediaEndMs = 180_000L,
                            elapsedStartMs = 120_000L, // +30s pausa manual
                            route = "MIC",
                        ),
                    )
                } else {
                    listOf(
                        CaptureSegment(
                            id = "seg-1",
                            sessionId = sessionId,
                            mediaStartMs = 0L,
                            mediaEndMs = 180_000L,
                            elapsedStartMs = 0L,
                            route = "MIC",
                        ),
                    )
                },
            transcript = build240WordsTranscriptWith6Fillers(),
            audioQuality =
                AudioQualityMetrics(
                    rmsDbfs = -18.0,
                    clippingRatio = 0.0,
                    droppedFrames = 0,
                    isSilent = false,
                    isNoisy = false,
                    qualityState = QualityState.GOOD,
                ),
            pauseThresholdMs = 300L,
            vadGateApproved = true,
        ),
    )

    private fun build240WordsTranscriptWith6Fillers(): Transcript {
        val neutralWords = List(234) { "palavra" }
        val fillerWords = List(6) { "né" }
        val allWords = neutralWords + fillerWords
        return Transcript(
            rawText = allWords.joinToString(" "),
            words = emptyList(),
            language = "pt-BR",
            modelId = "fixture-model",
        )
    }

    @Test
    fun `fixture 5 2 produz valores determinísticos exatos`() {
        val report = buildFixtureReport(includeManualPauseSegment = false)
        val byKey = report.metrics.associateBy { it.key }

        assertEquals(QualityState.GOOD, report.qualityState)
        assertEquals(120_000L, report.speechMs)
        assertEquals("1.0.0", report.metricsVersion)

        assertEquals(80.0, byKey.getValue(MetricKey.WPM_GLOBAL).value!!, 1e-6)
        assertEquals(120.0, byKey.getValue(MetricKey.WPM_SPOKEN).value!!, 1e-6)
        assertEquals((120.0 / 180.0) * 100.0, byKey.getValue(MetricKey.SPEECH_RATIO).value!!, 1e-4)
        assertEquals(6, report.fillers.size)
        assertEquals(6.0, byKey.getValue(MetricKey.FILLER_CANDIDATES).value!!, 1e-6)
        assertEquals(2.0, byKey.getValue(MetricKey.FILLER_PER_MIN).value!!, 1e-6)
        assertEquals(2.5, byKey.getValue(MetricKey.FILLER_PER_100_WORDS).value!!, 1e-6)
        assertEquals(3.0, byKey.getValue(MetricKey.PAUSE_COUNT).value!!, 1e-6)
        assertEquals(1000.0, byKey.getValue(MetricKey.PAUSE_MEAN_MS).value!!, 1e-6)
        assertEquals(1000.0, byKey.getValue(MetricKey.PAUSE_MEDIAN_MS).value!!, 1e-6)
        assertEquals(MetricState.MEASURED, byKey.getValue(MetricKey.PAUSE_COUNT).state)
        assertEquals(MetricState.ESTIMATED, byKey.getValue(MetricKey.WPM_GLOBAL).state)
    }

    @Test
    fun `remover 30s de pausa manual nao altera os 180s ativos nem as metricas`() {
        val withoutPause = buildFixtureReport(sessionId = "no-pause", includeManualPauseSegment = false)
        val withManualPause = buildFixtureReport(sessionId = "with-pause", includeManualPauseSegment = true)

        assertEquals(withoutPause.speechMs, withManualPause.speechMs)
        for (key in MetricKey.entries) {
            val a = withoutPause.metrics.first { it.key == key }
            val b = withManualPause.metrics.first { it.key == key }
            assertEquals("Métrica $key deveria ser idêntica", a.value, b.value)
            assertEquals("Estado $key deveria ser idêntico", a.state, b.state)
        }
    }
}
