package com.pausa.android.feature.report

import com.pausa.android.core.domain.format.formatDurationMsMmSs
import com.pausa.android.core.domain.model.CoachTip
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.GoalEvaluation
import com.pausa.android.core.domain.model.GoalNotEvaluatedReason
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.GoalStatus
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.evaluate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportHelpersTest {
    @Test
    fun goalResultText_statesOutcomeInWordsWithoutInventingValues() {
        val goal = GoalPreset.PAUSE_BETWEEN_IDEAS.toGoal("g-1", 0L, 120, 160)
        assertEquals(
            "Dentro da meta: 0,82 s (estimativa)",
            goalResultText(goal, GoalEvaluation(GoalStatus.MET, 820.0, isEstimate = true)),
        )
        assertEquals(
            "Abaixo da meta: nenhuma pausa de 0,3 s ou mais identificada",
            goalResultText(goal, GoalEvaluation(GoalStatus.BELOW)),
        )
        assertEquals(
            "Não avaliada: esta meta precisa de transcrição.",
            goalResultText(
                goal,
                GoalEvaluation(
                    GoalStatus.NOT_EVALUATED,
                    notEvaluatedReason = GoalNotEvaluatedReason.NO_TRANSCRIPT,
                ),
            ),
        )
    }

    @Test
    fun metricCardsAndDialogs_neverLookLikeAMissedGoalWasMet() {
        fun result(
            preset: GoalPreset,
            value: Double,
        ): Pair<MetricResult, SessionGoalResult> {
            val metric = MetricResult(preset.metricKey, value, unit = "", coverage = 1.0, state = MetricState.MEASURED)
            val goal = preset.toGoal("g-1", 0L, 120, 160)
            return metric to SessionGoalResult(goal, goal.evaluate(QualityState.GOOD, 60_000L, listOf(metric)))
        }
        val detail =
            SessionDetail(
                session = sampleSession(isAcousticOnly = false),
                audioAsset = null,
                segments = emptyList(),
                latestTranscript = null,
                speechIntervals = emptyList(),
                metrics = emptyList(),
                fillers = emptyList(),
                tip = null,
            )

        fun MetricInfoDetail.item(name: String) = extraItems.first { it.first == name }.second

        val (pause, pauseGoal) = result(GoalPreset.PAUSE_BETWEEN_IDEAS, 695.0)
        assertEquals("0,69 s", pauseMedianText(695.0, pauseGoal))
        assertEquals("0,69 s", buildPauseInfoDetail(detail, pause, null, null, null, pauseGoal).item("Mediana"))
        assertEquals("0,7 s", pauseMedianText(695.0, null))

        val (slow, slowGoal) = result(GoalPreset.PACE_IN_RANGE, 119.6)
        assertEquals("119", wpmText(119.6, slowGoal))
        assertEquals("119 palavras/min", buildWpmInfoDetail(detail, slow, null, slowGoal).item("WPM global"))
        assertEquals("161", wpmText(160.4, result(GoalPreset.PACE_IN_RANGE, 160.4).second))
        assertEquals("160", wpmText(160.4, pauseGoal))

        val (fillers, fillerGoal) = result(GoalPreset.FEWER_FILLERS, 1.54)
        assertEquals("1,6 /min", buildFillerInfoDetail(detail, null, fillers, null, fillerGoal).item("Por minuto ativo"))
        assertEquals("1,5 /min", buildFillerInfoDetail(detail, null, fillers, null).item("Por minuto ativo"))
    }

    @Test
    fun review_requiresTextAndTurnsAcousticReportIntoTextReport() {
        assertFalse(canSaveRevision("  ", null))
        assertTrue(canSaveRevision("texto digitado", null))

        val typed = MetricResult(MetricKey.WPM_GLOBAL, 200.0, "words/min", 1.0, MetricState.USER_EDITED)
        assertFalse(isAcousticOnlyReport(sampleSession(isAcousticOnly = true), listOf(typed)))
    }

    @Test
    fun computePlaybackWindow_appliesDefaultTwoSecondMargin() {
        val window =
            computePlaybackWindow(
                startMs = 70_000L,
                endMs = 72_000L,
                totalDurationMs = 180_000L,
            )

        assertEquals(68_000L, window.startMs)
        assertEquals(74_000L, window.endMs)
        assertEquals(70_000L, window.focusStartMs)
        assertEquals(72_000L, window.focusEndMs)
        assertEquals(6_000L, window.durationMs)
    }

    @Test
    fun computePlaybackWindow_clampsAtZeroAndTotalDuration() {
        val nearStart =
            computePlaybackWindow(
                startMs = 500L,
                endMs = 1_500L,
                marginMs = 2_000L,
                totalDurationMs = 10_000L,
            )
        assertEquals(0L, nearStart.startMs)
        assertEquals(3_500L, nearStart.endMs)

        val nearEnd =
            computePlaybackWindow(
                startMs = 9_000L,
                endMs = 10_000L,
                marginMs = 2_000L,
                totalDurationMs = 10_000L,
            )
        assertEquals(7_000L, nearEnd.startMs)
        assertEquals(10_000L, nearEnd.endMs)
    }

    @Test
    fun computePlaybackWindow_handlesReversedBoundsAndNullTotalDuration() {
        val window =
            computePlaybackWindow(
                startMs = 5_000L,
                endMs = 3_000L,
                marginMs = 2_000L,
                totalDurationMs = null,
            )

        assertEquals(3_000L, window.startMs)
        assertEquals(7_000L, window.endMs)
        assertEquals(5_000L, window.focusStartMs)
        assertEquals(5_000L, window.focusEndMs)
    }

    @Test
    fun unavailableMetric_neverDisplaysFakeZero() {
        val unavailableWpm =
            MetricResult(
                key = MetricKey.WPM_GLOBAL,
                value = null,
                unit = "words/min",
                coverage = null,
                state = MetricState.UNAVAILABLE,
                reason = "ACOUSTIC_ONLY",
            )

        val display =
            resolveMetricDisplay(
                metric = unavailableWpm,
                acousticOnly = true,
                formatter = ::formatWpm,
                unit = "palavras/min",
                defaultUnavailableReason = "Indisponível",
            )

        assertNull(display.value)
        assertNull(display.unit)
        assertEquals("Sem transcrição local nesta sessão.", display.unavailableReason)
        assertFalse(display.unavailableReason.orEmpty().contains("0 palavras/min"))
    }

    @Test
    fun isAcousticOnlyReport_detectsSessionFlagAndUnavailableTextMetrics() {
        val acousticSession = sampleSession(isAcousticOnly = true)
        assertTrue(isAcousticOnlyReport(acousticSession, emptyList()))

        val nonFlaggedSession = sampleSession(isAcousticOnly = false)
        val unavailableTextMetrics =
            listOf(
                MetricResult(MetricKey.WPM_GLOBAL, null, "words/min", null, MetricState.UNAVAILABLE, "ASR_FAILED"),
                MetricResult(MetricKey.FILLER_CANDIDATES, null, "count", null, MetricState.UNAVAILABLE, "ASR_FAILED"),
            )
        assertTrue(isAcousticOnlyReport(nonFlaggedSession, unavailableTextMetrics))

        val availableMetrics =
            listOf(
                MetricResult(MetricKey.WPM_GLOBAL, 142.0, "words/min", 1.0, MetricState.ESTIMATED),
                MetricResult(MetricKey.FILLER_CANDIDATES, 2.0, "count", 1.0, MetricState.ESTIMATED),
            )
        assertFalse(isAcousticOnlyReport(nonFlaggedSession, availableMetrics))
    }

    @Test
    fun timestampQuality_returnsApproxLabelOnlyWhenNotExact() {
        assertNull(TimestampQuality.EXACT.approxLabelOrNull())
        assertEquals("posição aproximada", TimestampQuality.APPROXIMATE.approxLabelOrNull())
        assertEquals("posição aproximada", TimestampQuality.SEGMENT_ONLY.approxLabelOrNull())
        assertEquals("posição aproximada", TimestampQuality.NONE.approxLabelOrNull())
    }

    @Test
    fun updateFillerState_updatesOnlyTargetAndMarksUserSource() {
        val fillers =
            listOf(
                FillerEvent("f1", "s1", "t1", 1, 1, 10_000L, 10_500L, "né", FillerState.CANDIDATE, FillerSource.AUTO_RULE),
                FillerEvent("f2", "s1", "t1", 4, 4, 20_000L, 20_500L, "tipo", FillerState.CANDIDATE, FillerSource.AUTO_RULE),
            )

        val updated = updateFillerState(fillers, "f1", FillerState.CONFIRMED)

        assertEquals(FillerState.CONFIRMED, updated[0].state)
        assertEquals(FillerSource.USER, updated[0].source)
        assertEquals(FillerState.CANDIDATE, updated[1].state)
        assertEquals(FillerSource.AUTO_RULE, updated[1].source)
    }

    @Test
    fun formattingHelpers_formatPtBrValuesProperly() {
        assertEquals("01:10", formatDurationMsMmSs(70_000L))
        assertEquals("00:00", formatDurationMsMmSs(-500L))
        assertEquals("2 min 12 s", formatDurationPtBr(132_000L))
        assertEquals("3 min", formatDurationPtBr(180_000L))
        assertEquals("45 s", formatDurationPtBr(45_000L))
        assertEquals("1,2 s", formatSecondsPtBr(1_200L))
        assertEquals("66,7%", formatPercentPtBr(66.7))
    }

    @Test
    fun unavailableReasonToPtBr_mapsAllDeterministicEngineCodesAndNeverLeaksRawCode() {
        val fallback = "Métrica indisponível"
        assertEquals(
            "Não detectamos fala nesta gravação",
            unavailableReasonToPtBr("NO_SPEECH_DETECTED", fallback),
        )
        assertEquals(
            "Sem pausas elegíveis (≥ 300 ms) entre trechos de fala",
            unavailableReasonToPtBr("NO_ELIGIBLE_PAUSES", fallback),
        )
        assertEquals(
            "Transcrição não retornou palavras apesar da fala detectada",
            unavailableReasonToPtBr("ASR_EMPTY_WITH_SPEECH", fallback),
        )
        assertEquals(
            "Sessão sem transcrição (modo acústico)",
            unavailableReasonToPtBr("NO_TRANSCRIPT", fallback),
        )
        assertEquals(
            "Estimativa acústica (detector de fala ainda não validado no aparelho)",
            unavailableReasonToPtBr("VAD_NOT_VALIDATED", fallback),
        )
        assertEquals(
            "Ambiente muito ruidoso — pausas e fala indisponíveis",
            unavailableReasonToPtBr("NOISY_ENVIRONMENT", fallback),
        )
        assertEquals(
            "Sem amostras de áudio disponíveis",
            unavailableReasonToPtBr("NO_AUDIO_SAMPLES", fallback),
        )
        assertEquals(
            fallback,
            unavailableReasonToPtBr("SOME_UNKNOWN_INTERNAL_CODE", fallback),
        )
    }

    @Test
    fun resolveCoachTipAnchor_returnsNullWhenEvidenceRefsEmptyOrUnmatched() {
        val fillers =
            listOf(
                FillerEvent("f1", "s1", "t1", 1, 1, 10_000L, 10_500L, "né", FillerState.CANDIDATE, FillerSource.AUTO_RULE),
                FillerEvent("f2", "s1", "t1", 4, 4, 20_000L, 20_800L, "tipo", FillerState.CANDIDATE, FillerSource.AUTO_RULE),
            )
        val emptyTip = sampleTip(evidenceRefsJson = "[]")
        assertNull(resolveCoachTipAnchor(emptyTip, fillers))

        val blankTip = sampleTip(evidenceRefsJson = "")
        assertNull(resolveCoachTipAnchor(blankTip, fillers))

        val unmatchedTip = sampleTip(evidenceRefsJson = "[\"clipping-0\"]")
        assertNull(resolveCoachTipAnchor(unmatchedTip, fillers))

        val matchedTip = sampleTip(evidenceRefsJson = "[\"f2\"]")
        assertEquals(Interval(20_000L, 20_800L), resolveCoachTipAnchor(matchedTip, fillers))

        // Nao deve confundir "f1" com "f10"
        val tipF10 = sampleTip(evidenceRefsJson = "{\"fillerIds\":[\"f10\"]}")
        assertNull(resolveCoachTipAnchor(tipF10, fillers))
    }

    @Test
    fun resolveSpeechTimeDisplay_noisySessionReturnsUnavailableEvenIfSpeechMsNonZero() {
        val noisyRatio =
            MetricResult(
                key = MetricKey.SPEECH_RATIO,
                value = null,
                unit = "%",
                coverage = 0.0,
                state = MetricState.UNAVAILABLE,
                reason = "NOISY_ENVIRONMENT",
            )
        val display =
            resolveSpeechTimeDisplay(
                speechMs = 60_000L,
                speechRatioMetric = noisyRatio,
            )
        assertNull(display.value)
        assertEquals("Ambiente muito ruidoso — pausas e fala indisponíveis", display.unavailableReason)

        val detail =
            SessionDetail(
                session =
                    sampleSession(isAcousticOnly = true).copy(
                        speechMs = 60_000L,
                        qualityState = QualityState.NOISY,
                    ),
                audioAsset = null,
                segments = emptyList(),
                latestTranscript = null,
                speechIntervals = emptyList(),
                metrics = listOf(noisyRatio),
                fillers = emptyList(),
                tip = null,
            )
        val info = buildSpeechTimeInfoDetail(detail, noisyRatio)
        assertEquals("Indisponível", info.extraItems.first { it.first == "Tempo falado" }.second)
        assertEquals("Indisponível", info.extraItems.first { it.first == "Proporção de fala" }.second)
    }

    private fun sampleTip(evidenceRefsJson: String) =
        CoachTip(
            id = "tip-test",
            sessionId = "s1",
            ruleVersion = "1.0.0",
            text = "Dica de teste",
            exercise = "Exercício de teste",
            evidenceRefsJson = evidenceRefsJson,
            createdAtUtcMs = 1_766_500_000_000L,
        )

    private fun sampleSession(isAcousticOnly: Boolean) =
        Session(
            id = "s-test",
            createdAtUtcMs = 1_766_500_000_000L,
            mode = SessionMode.FREE_SPEECH,
            durationActiveMs = 180_000L,
            speechMs = 120_000L,
            status = SessionStatus.REVIEW,
            metricsVersion = "1.0.0",
            qualityState = QualityState.GOOD,
            isAcousticOnly = isAcousticOnly,
        )
}
