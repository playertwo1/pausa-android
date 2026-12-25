package com.pausa.android.core.domain

import com.pausa.android.core.domain.model.GoalNotEvaluatedReason
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.GoalStatus
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.evaluate
import com.pausa.android.core.domain.model.formatGoalValue
import com.pausa.android.core.domain.model.targetDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalEvaluationTest {
    private fun goal(preset: GoalPreset) = preset.toGoal("g-1", 0L, wpmMin = 120, wpmMax = 160)

    private fun metric(
        key: MetricKey,
        value: Double?,
        state: MetricState = MetricState.MEASURED,
    ) = MetricResult(key, value, unit = "", coverage = 1.0, state = if (value == null) MetricState.UNAVAILABLE else state)

    @Test
    fun `limites da meta sao inclusivos`() {
        val pace = goal(GoalPreset.PACE_IN_RANGE)

        fun statusOf(wpm: Double) = pace.evaluate(QualityState.GOOD, SPEECH_MS, listOf(metric(MetricKey.WPM_GLOBAL, wpm))).status
        assertEquals(GoalStatus.BELOW, statusOf(119.9))
        assertEquals(GoalStatus.MET, statusOf(120.0))
        assertEquals(GoalStatus.MET, statusOf(160.0))
        assertEquals(GoalStatus.ABOVE, statusOf(160.1))
    }

    @Test
    fun `nenhuma pausa fica abaixo da meta sem inventar zero`() {
        val result =
            goal(GoalPreset.PAUSE_BETWEEN_IDEAS).evaluate(
                QualityState.GOOD,
                SPEECH_MS,
                listOf(
                    metric(MetricKey.PAUSE_COUNT, 0.0, MetricState.ESTIMATED),
                    metric(MetricKey.PAUSE_MEDIAN_MS, null),
                ),
            )
        assertEquals(GoalStatus.BELOW, result.status)
        assertNull(result.value)
        assertTrue(result.isEstimate)
    }

    @Test
    fun `sem transcricao ou com qualidade baixa a meta nao e avaliada`() {
        val noTranscript =
            goal(GoalPreset.PACE_IN_RANGE)
                .evaluate(QualityState.GOOD, SPEECH_MS, listOf(metric(MetricKey.WPM_GLOBAL, null)))
        assertEquals(GoalStatus.NOT_EVALUATED, noTranscript.status)
        assertEquals(GoalNotEvaluatedReason.NO_TRANSCRIPT, noTranscript.notEvaluatedReason)

        val metrics = listOf(metric(MetricKey.PAUSE_MEDIAN_MS, 900.0))
        listOf(QualityState.SILENT, QualityState.NOISY, QualityState.DEGRADED, QualityState.INSUFFICIENT).forEach {
            val result = goal(GoalPreset.PAUSE_BETWEEN_IDEAS).evaluate(it, 10_000L, metrics)
            assertEquals(GoalStatus.NOT_EVALUATED, result.status)
            assertEquals(GoalNotEvaluatedReason.LOW_QUALITY, result.notEvaluatedReason)
            assertNull(result.value)
        }

        val noPauseData = goal(GoalPreset.PAUSE_BETWEEN_IDEAS).evaluate(QualityState.GOOD, SPEECH_MS, emptyList())
        assertEquals(GoalNotEvaluatedReason.METRIC_UNAVAILABLE, noPauseData.notEvaluatedReason)
    }

    @Test
    fun `poucas palavras so impedem metas que dependem de texto`() {
        val metrics = listOf(metric(MetricKey.PAUSE_MEDIAN_MS, 900.0), metric(MetricKey.WPM_GLOBAL, 5.0))
        val pause = goal(GoalPreset.PAUSE_BETWEEN_IDEAS).evaluate(QualityState.INSUFFICIENT, 15_000L, metrics)
        assertEquals(GoalStatus.MET, pause.status)
        val pace = goal(GoalPreset.PACE_IN_RANGE).evaluate(QualityState.INSUFFICIENT, 15_000L, metrics)
        assertEquals(GoalNotEvaluatedReason.FEW_WORDS, pace.notEvaluatedReason)

        val shortSpeech = goal(GoalPreset.PAUSE_BETWEEN_IDEAS).evaluate(QualityState.INSUFFICIENT, 14_999L, metrics)
        assertEquals(GoalNotEvaluatedReason.LOW_QUALITY, shortSpeech.notEvaluatedReason)
    }

    @Test
    fun `valor fora da meta nunca e arredondado para parecer dentro`() {
        assertEquals("0,69 s", goal(GoalPreset.PAUSE_BETWEEN_IDEAS).formatGoalValue(699.0, GoalStatus.BELOW))
        assertEquals("161 palavras/min", goal(GoalPreset.PACE_IN_RANGE).formatGoalValue(160.2, GoalStatus.ABOVE))
        assertEquals("1,6 por minuto", goal(GoalPreset.FEWER_FILLERS).formatGoalValue(1.51, GoalStatus.ABOVE))
    }

    @Test
    fun `descricao do alvo em portugues`() {
        assertEquals("Pausa mediana de 0,70 s ou mais", goal(GoalPreset.PAUSE_BETWEEN_IDEAS).targetDescription())
        assertEquals("Ritmo entre 120 e 160 palavras/min", goal(GoalPreset.PACE_IN_RANGE).targetDescription())
        assertEquals("Candidatos a muletas até 1,5 por minuto", goal(GoalPreset.FEWER_FILLERS).targetDescription())
    }

    private companion object {
        const val SPEECH_MS = 60_000L
    }
}
