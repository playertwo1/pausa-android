package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.AnalysisInput
import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.CoachTip
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.Transcript
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Meta escolhida no treinador (SPEC §5.5: qualidade > meta > maior desvio). */
class CoachGoalTest {
    private val engine = DeterministicMetricsEngine()
    private val coach = RuleBasedCoach()

    private fun goal(
        preset: GoalPreset,
        wpmMin: Int = 120,
        wpmMax: Int = 160,
    ): TrainingGoal = preset.toGoal("g-1", 0L, wpmMin, wpmMax)

    private suspend fun tipFor(
        goal: TrainingGoal?,
        pauseMs: Long = 1_000L,
        words: Int? = null,
        fillers: List<FillerEvent>? = null,
        noisy: Boolean = false,
    ): CoachTip =
        coach.suggest(
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-1",
                    durationActiveMs = 60_000L,
                    speechIntervals = listOf(Interval(0L, 30_000L), Interval(30_000L + pauseMs, 60_000L)),
                    captureSegments = emptyList(),
                    transcript = words?.let { Transcript(List(it) { "teste" }.joinToString(" "), emptyList(), "pt-BR", "m1") },
                    existingFillers = fillers,
                    audioQuality =
                        AudioQualityMetrics(
                            rmsDbfs = -16.0,
                            clippingRatio = 0.0,
                            droppedFrames = 0,
                            isSilent = false,
                            isNoisy = noisy,
                            qualityState = if (noisy) QualityState.NOISY else QualityState.GOOD,
                        ),
                ),
            ),
            goal,
        )!!

    @Test
    fun `meta de pausa e avaliada mesmo sem transcricao`() =
        runTest {
            val missed = tipFor(goal(GoalPreset.PAUSE_BETWEEN_IDEAS), pauseMs = 400L)
            assertTrue(missed.text, missed.text.contains("(0,40 s, estimativa) ficou abaixo da sua meta"))
            assertTrue(missed.evidenceRefsJson.contains("\"goalId\":\"g-1\""))

            val met = tipFor(goal(GoalPreset.PAUSE_BETWEEN_IDEAS), pauseMs = 1_000L)
            assertTrue(met.text, met.text.contains("dentro da meta \"Pausar entre ideias\": 1,00 s (estimativa)"))

            val none = tipFor(goal(GoalPreset.PAUSE_BETWEEN_IDEAS), pauseMs = 200L)
            assertTrue(none.text, none.text.startsWith("Não identificamos pausas"))
            assertTrue(none.evidenceRefsJson.contains("\"value\":null"))
        }

    @Test
    fun `meta textual sem transcricao avisa que nao foi avaliada`() =
        runTest {
            val tip = tipFor(goal(GoalPreset.PACE_IN_RANGE))
            assertTrue(tip.text, tip.text.contains("depende da transcrição e não foi avaliada"))
        }

    @Test
    fun `qualidade insuficiente vem antes da meta`() =
        runTest {
            val tip = tipFor(goal(GoalPreset.PAUSE_BETWEEN_IDEAS), pauseMs = 400L, noisy = true)
            assertFalse(tip.text.contains("meta"))
            assertEquals("{}", tip.evidenceRefsJson)
        }

    @Test
    fun `texto curto nao invalida meta de pausa`() =
        runTest {
            val met = tipFor(goal(GoalPreset.PAUSE_BETWEEN_IDEAS), pauseMs = 1_000L, words = 5)
            assertTrue(met.text, met.text.contains("dentro da meta"))
            val missed = tipFor(goal(GoalPreset.PAUSE_BETWEEN_IDEAS), pauseMs = 400L, words = 5)
            assertTrue(missed.text, missed.text.contains("ficou abaixo da sua meta"))
            val pace = tipFor(goal(GoalPreset.PACE_IN_RANGE), words = 5)
            assertTrue(pace.text, pace.text.contains("A amostra ficou curta"))
        }

    @Test
    fun `meta pessoal de ritmo cumprida nao gera alerta da faixa ilustrativa`() =
        runTest {
            val slowButOnGoal = tipFor(goal(GoalPreset.PACE_IN_RANGE, wpmMin = 80, wpmMax = 110), words = 100)
            assertTrue(slowButOnGoal.text, slowButOnGoal.text.contains("dentro da meta"))

            val slowWithoutGoal = tipFor(null, words = 100)
            assertTrue(slowWithoutGoal.text, slowWithoutGoal.text.contains("mais pausado"))

            val fast = tipFor(goal(GoalPreset.PACE_IN_RANGE), words = 200)
            assertTrue(fast.text, fast.text.contains("ficou acima da sua meta"))
        }

    @Test
    fun `meta de muletas perdida aponta a ocorrencia ancorada`() =
        runTest {
            val fillers =
                List(2) { i ->
                    FillerEvent("f-$i", "s-1", "t1", i, i + 1, 1_000L * i, 1_000L * i + 200L, "né", FillerState.CANDIDATE, FillerSource.AUTO_RULE)
                }
            val tip = tipFor(goal(GoalPreset.FEWER_FILLERS), words = 140, fillers = fillers)
            assertTrue(tip.text, tip.text.contains("o termo \"né\" apareceu 2 vezes"))
            assertTrue(tip.evidenceRefsJson.contains("\"f-0\""))
        }
}
