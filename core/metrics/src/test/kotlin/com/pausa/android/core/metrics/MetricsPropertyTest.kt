package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.AnalysisInput
import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Transcript
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Testes baseados em propriedades com seed fixa (100 casos).
 */
class MetricsPropertyTest {
    private val engine = DeterministicMetricsEngine()

    @Test
    fun `invariantes do motor valem em 100 entradas aleatorias com seed fixa`() {
        val random = Random(seed = 20261224L)

        repeat(100) { caseIdx ->
            val activeMs = random.nextLong(from = 0L, until = 300_000L)
            val intervalCount = random.nextInt(from = 0, until = 25)
            val maxBound = (activeMs + 5_000L).coerceAtLeast(1L)
            val intervals =
                List(intervalCount) {
                    val start = random.nextLong(from = 0L, until = maxBound)
                    val end = start + random.nextLong(from = 0L, until = 15_000L)
                    Interval(start, end)
                }
            val hasTranscript = random.nextBoolean()
            val wordCount = if (hasTranscript) random.nextInt(from = 0, until = 250) else 0
            val transcript =
                if (hasTranscript) {
                    Transcript(
                        rawText = List(wordCount) { if (random.nextInt(15) == 0) "né" else "termo" }.joinToString(" "),
                        words = emptyList(),
                        language = "pt-BR",
                        modelId = "prop-model",
                    )
                } else {
                    null
                }

            val report =
                engine.analyze(
                    AnalysisInput(
                        sessionId = "prop-$caseIdx",
                        durationActiveMs = activeMs,
                        speechIntervals = intervals,
                        captureSegments = emptyList(),
                        transcript = transcript,
                        audioQuality =
                            AudioQualityMetrics(
                                rmsDbfs = if (random.nextBoolean()) -20.0 else null,
                                clippingRatio = random.nextDouble(0.0, 0.05),
                                droppedFrames = if (random.nextInt(10) == 0) 1 else 0,
                                isSilent = random.nextInt(10) == 0,
                                isNoisy = random.nextInt(10) == 0,
                                qualityState = QualityState.GOOD,
                            ),
                        pauseThresholdMs = random.nextLong(100L, 1000L),
                    ),
                )

            // Invariante 1: speechMs nunca negativo e nunca maior que activeMs
            assertTrue("case=$caseIdx: speechMs=${report.speechMs} < 0", report.speechMs >= 0L)
            assertTrue("case=$caseIdx: speechMs=${report.speechMs} > activeMs=$activeMs", report.speechMs <= activeMs)

            // Invariante 2: intervalos unidos são ordenados e disjuntos (sem sobreposição/duplicação)
            val merged = report.speechIntervals
            for (i in 0 until merged.size) {
                assertTrue("case=$caseIdx: intervalo inválido", merged[i].durationMs > 0L)
                assertTrue("case=$caseIdx: fora do clamp", merged[i].endMs <= activeMs)
                if (i > 0) {
                    assertTrue(
                        "case=$caseIdx: intervalos não disjuntos: ${merged[i - 1]} vs ${merged[i]}",
                        merged[i].startMs > merged[i - 1].endMs,
                    )
                }
            }

            // Invariante 3: UNAVAILABLE sempre tem value == null
            for (metric in report.metrics) {
                if (metric.state == MetricState.UNAVAILABLE) {
                    assertNull("case=$caseIdx metric=${metric.key} UNAVAILABLE com value != null", metric.value)
                }
            }
        }
    }
}
