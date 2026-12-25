package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.AnalysisInput
import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.Word
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetricsEdgeCasesTest {
    private val engine = DeterministicMetricsEngine()
    private val coach = RuleBasedCoach()
    private val fillerDetector = FillerDetector()

    private fun goodAudio() =
        AudioQualityMetrics(
            rmsDbfs = -16.0,
            clippingRatio = 0.0,
            droppedFrames = 0,
            isSilent = false,
            isNoisy = false,
            qualityState = QualityState.GOOD,
        )

    private fun words(count: Int) = List(count) { "teste" }.joinToString(" ")

    @Test
    fun `pausa de 299ms nao conta e pausa de 300ms conta`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-pause-edge",
                    durationActiveMs = 30_000L,
                    speechIntervals =
                        listOf(
                            Interval(0L, 10_000L),
                            Interval(10_299L, 20_000L), // gap = 299 ms -> NAO conta
                            Interval(20_300L, 29_000L), // gap = 300 ms -> CONTA
                        ),
                    captureSegments = emptyList(),
                    transcript = Transcript(words(30), emptyList(), "pt-BR", "m1"),
                    audioQuality = goodAudio(),
                    pauseThresholdMs = 300L,
                ),
            )
        val byKey = report.metrics.associateBy { it.key }
        assertEquals(1.0, byKey.getValue(MetricKey.PAUSE_COUNT).value!!, 1e-6)
        assertEquals(300.0, byKey.getValue(MetricKey.PAUSE_MEAN_MS).value!!, 1e-6)
        assertEquals(300.0, byKey.getValue(MetricKey.PAUSE_MEDIAN_MS).value!!, 1e-6)
    }

    @Test
    fun `sem pausas elegiveis deixa duracoes UNAVAILABLE com value null`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-no-pauses",
                    durationActiveMs = 20_000L,
                    speechIntervals = listOf(Interval(1_000L, 19_000L)),
                    captureSegments = emptyList(),
                    transcript = Transcript(words(25), emptyList(), "pt-BR", "m1"),
                    audioQuality = goodAudio(),
                ),
            )
        val byKey = report.metrics.associateBy { it.key }
        assertEquals(0.0, byKey.getValue(MetricKey.PAUSE_COUNT).value!!, 1e-6)
        listOf(MetricKey.PAUSE_MEDIAN_MS, MetricKey.PAUSE_MEAN_MS, MetricKey.PAUSE_P90_MS).forEach { key ->
            assertEquals(MetricState.UNAVAILABLE, byKey.getValue(key).state)
            assertNull(byKey.getValue(key).value)
            assertEquals("NO_ELIGIBLE_PAUSES", byKey.getValue(key).reason)
        }
    }

    @Test
    fun `AC06 silencio puro retorna SILENT e metricas textuais UNAVAILABLE nunca zero`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-silent",
                    durationActiveMs = 30_000L,
                    speechIntervals = emptyList(),
                    captureSegments = emptyList(),
                    transcript = Transcript("", emptyList(), "pt-BR", "m1"),
                    audioQuality = goodAudio().copy(isSilent = true, rmsDbfs = -80.0),
                ),
            )
        assertEquals(QualityState.SILENT, report.qualityState)
        assertEquals(0L, report.speechMs)
        val byKey = report.metrics.associateBy { it.key }
        listOf(
            MetricKey.WPM_GLOBAL,
            MetricKey.WPM_SPOKEN,
            MetricKey.SPEECH_RATIO,
            MetricKey.FILLER_CANDIDATES,
            MetricKey.FILLER_PER_MIN,
            MetricKey.FILLER_PER_100_WORDS,
        ).forEach { key ->
            assertEquals(MetricState.UNAVAILABLE, byKey.getValue(key).state)
            assertNull(byKey.getValue(key).value)
            assertEquals("NO_SPEECH_DETECTED", byKey.getValue(key).reason)
        }
    }

    @Test
    fun `AC01 sessao acustica sem transcript preserva M03 M04 M06 e deixa textuais UNAVAILABLE`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-acoustic",
                    durationActiveMs = 30_000L,
                    speechIntervals = listOf(Interval(0L, 10_000L), Interval(11_000L, 21_000L)),
                    captureSegments = emptyList(),
                    transcript = null,
                    audioQuality = goodAudio(),
                    vadGateApproved = true,
                ),
            )
        val byKey = report.metrics.associateBy { it.key }
        listOf(MetricKey.WPM_GLOBAL, MetricKey.WPM_SPOKEN, MetricKey.FILLER_CANDIDATES).forEach { key ->
            assertEquals(MetricState.UNAVAILABLE, byKey.getValue(key).state)
            assertNull(byKey.getValue(key).value)
            assertEquals("NO_TRANSCRIPT", byKey.getValue(key).reason)
        }
        assertEquals(MetricState.MEASURED, byKey.getValue(MetricKey.SPEECH_RATIO).state)
        assertEquals(1.0, byKey.getValue(MetricKey.PAUSE_COUNT).value!!, 1e-6)
        assertEquals(-16.0, byKey.getValue(MetricKey.RMS_DBFS).value!!, 1e-6)
    }

    @Test
    fun `fala detectada mas ASR vazio retorna ASR_EMPTY_WITH_SPEECH`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-asr-empty",
                    durationActiveMs = 20_000L,
                    speechIntervals = listOf(Interval(0L, 18_000L)),
                    captureSegments = emptyList(),
                    transcript = Transcript("   ...  ", emptyList(), "pt-BR", "m1"),
                    audioQuality = goodAudio(),
                ),
            )
        val byKey = report.metrics.associateBy { it.key }
        assertEquals(MetricState.UNAVAILABLE, byKey.getValue(MetricKey.WPM_GLOBAL).state)
        assertEquals("ASR_EMPTY_WITH_SPEECH", byKey.getValue(MetricKey.WPM_GLOBAL).reason)
        assertNull(byKey.getValue(MetricKey.WPM_GLOBAL).value)
    }

    @Test
    fun `intervalos sobrepostos sao unidos sem duplicar tempo de fala`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-overlap",
                    durationActiveMs = 30_000L,
                    speechIntervals =
                        listOf(
                            Interval(0L, 12_000L),
                            Interval(5_000L, 18_000L),
                            Interval(18_000L, 20_000L),
                        ),
                    captureSegments = emptyList(),
                    transcript = Transcript(words(20), emptyList(), "pt-BR", "m1"),
                    audioQuality = goodAudio(),
                ),
            )
        assertEquals(20_000L, report.speechMs)
        assertEquals(1, report.speechIntervals.size)
        assertEquals(Interval(0L, 20_000L), report.speechIntervals[0])
    }

    @Test
    fun `AC03 pausa manual entre captureSegments nao vira pausa de fala`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-manual-gap",
                    durationActiveMs = 30_000L,
                    speechIntervals =
                        listOf(
                            Interval(0L, 14_000L),
                            Interval(16_000L, 30_000L), // gap de 2s cruza fronteira entre seg-1 [0..15s] e seg-2 [15s..30s]
                        ),
                    captureSegments =
                        listOf(
                            CaptureSegment("seg-1", "s-manual-gap", 0L, 15_000L, 0L, "MIC"),
                            CaptureSegment("seg-2", "s-manual-gap", 15_000L, 30_000L, 45_000L, "MIC"),
                        ),
                    transcript = Transcript(words(30), emptyList(), "pt-BR", "m1"),
                    audioQuality = goodAudio(),
                    pauseThresholdMs = 300L,
                ),
            )
        val byKey = report.metrics.associateBy { it.key }
        assertEquals(0.0, byKey.getValue(MetricKey.PAUSE_COUNT).value!!, 1e-6)
        assertEquals("NO_ELIGIBLE_PAUSES", byKey.getValue(MetricKey.PAUSE_MEAN_MS).reason)
    }

    @Test
    fun `tokenizador normaliza NFC preserva acentos e nao reescreve ne`() {
        val decomposed = "e\u0301 ne\u0301?" // NFC: "é", "né"
        val tokens = PtBrTokenizer.tokenize(decomposed)
        assertEquals(2, tokens.size)
        assertEquals("é", tokens[0].normalized)
        assertEquals("né", tokens[1].normalized)
        assertEquals("ne\u0301?", tokens[1].raw)
    }

    @Test
    fun `detector evita falsos positivos semanticos e faz longest-match multiword`() {
        val text = "tipo de empresa então o resultado é importante é que assim ó né"
        val tokens =
            PtBrTokenizer.tokenizeWords(
                text.split(" ").mapIndexed { idx, w -> Word(w, idx * 500L, (idx + 1) * 500L, 0.9f) },
            )
        val fillers = fillerDetector.detect("s1", "t1", tokens)
        val labels = fillers.map { it.label }
        assertEquals(listOf("é que", "assim ó", "né"), labels)
        assertTrue(fillers.all { it.state == FillerState.CANDIDATE && it.source == FillerSource.AUTO_RULE })
        assertNotNull(fillers[0].startMs)
    }

    @Test
    fun `AC07 recalculo respeita REJECTED CONFIRMED MANUAL e marca USER_EDITED`() {
        val existing =
            listOf(
                FillerEvent("f1", "s-rev", "t1", 0, 1, 0L, 200L, "né", FillerState.REJECTED, FillerSource.AUTO_RULE),
                FillerEvent("f2", "s-rev", "t1", 2, 3, 500L, 700L, "tipo", FillerState.CONFIRMED, FillerSource.AUTO_RULE),
                FillerEvent("f3", "s-rev", "t1", 4, 5, 1000L, 1200L, "hum", FillerState.MANUAL, FillerSource.USER),
            )
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-rev",
                    durationActiveMs = 60_000L,
                    speechIntervals = listOf(Interval(0L, 30_000L)),
                    captureSegments = emptyList(),
                    transcript = Transcript(words(60), emptyList(), "pt-BR", "m1", TranscriptOrigin.USER_EDITED),
                    existingFillers = existing,
                    audioQuality = goodAudio(),
                ),
            )
        val byKey = report.metrics.associateBy { it.key }
        assertEquals(2.0, byKey.getValue(MetricKey.FILLER_CANDIDATES).value!!, 1e-6)
        assertEquals(MetricState.USER_EDITED, byKey.getValue(MetricKey.FILLER_CANDIDATES).state)
    }

    @Test
    fun `limiar inferior a 15s de fala ou 20 palavras marca INSUFFICIENT`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-short",
                    durationActiveMs = 10_000L,
                    speechIntervals = listOf(Interval(0L, 8_000L)),
                    captureSegments = emptyList(),
                    transcript = Transcript(words(10), emptyList(), "pt-BR", "m1"),
                    audioQuality = goodAudio(),
                ),
            )
        assertEquals(QualityState.INSUFFICIENT, report.qualityState)
        assertEquals("LOW_COVERAGE", report.metrics.first { it.key == MetricKey.WPM_GLOBAL }.reason)
    }

    @Test
    fun `AC10 BaselineCalculator calcula mediana de 3 sessoes compativeis e separa series`() {
        fun entry(
            id: String,
            createdAt: Long,
            modelId: String,
            wpm: Double,
            quality: QualityState = QualityState.GOOD,
        ): BaselineEntry {
            val session =
                Session(
                    id = id,
                    createdAtUtcMs = createdAt,
                    mode = SessionMode.FREE_SPEECH,
                    durationActiveMs = 60_000L,
                    speechMs = 40_000L,
                    status = SessionStatus.SAVED,
                    modelId = modelId,
                    metricsVersion = "1.0.0",
                    qualityState = quality,
                )
            val report =
                engine.analyze(
                    AnalysisInput(
                        sessionId = id,
                        durationActiveMs = 60_000L,
                        speechIntervals = listOf(Interval(0L, 40_000L)),
                        captureSegments = emptyList(),
                        transcript = Transcript(words(wpm.toInt()), emptyList(), "pt-BR", modelId),
                        audioQuality = goodAudio(),
                    ),
                )
            return BaselineEntry(session, report)
        }

        val key = SeriesKey(SessionMode.FREE_SPEECH, "whisper-base", "1.0.0")
        assertNull(BaselineCalculator.calculate(listOf(entry("1", 1L, "whisper-base", 120.0)), key))

        val entries =
            listOf(
                entry("1", 10L, "whisper-base", 100.0),
                entry("2", 20L, "whisper-base", 140.0),
                entry("bad", 25L, "whisper-base", 200.0, QualityState.INSUFFICIENT),
                entry("other-model", 26L, "whisper-small", 180.0),
                entry("3", 30L, "whisper-base", 160.0),
                entry("4", 40L, "whisper-base", 220.0), // 4a sessão não entra na baseline das 3 primeiras
            )
        val baseline = BaselineCalculator.calculate(entries, key)
        assertNotNull(baseline)
        assertEquals(listOf("1", "2", "3"), baseline!!.sampleSessionIds)
        assertEquals(140.0, baseline.medians.getValue(MetricKey.WPM_GLOBAL), 1e-6)
    }

    @Test
    fun `RuleBasedCoach prioriza silencio modo acustico e clipping`() =
        runTest {
            val silentReport =
                engine.analyze(
                    AnalysisInput("c1", 20_000L, emptyList(), emptyList(), null, audioQuality = goodAudio().copy(isSilent = true)),
                )
            val silentTip = coach.suggest(silentReport, null)
            assertNotNull(silentTip)
            assertTrue(silentTip!!.text.contains("Não detectamos fala"))

            val acousticReport =
                engine.analyze(
                    AnalysisInput("c2", 30_000L, listOf(Interval(0L, 20_000L)), emptyList(), null, audioQuality = goodAudio()),
                )
            val acousticTip = coach.suggest(acousticReport, null)
            assertNotNull(acousticTip)
            assertTrue(acousticTip!!.text.contains("Ouça a gravação"))
        }

    @Test
    fun `ruido constante retorna NOISY e M03 M04 UNAVAILABLE com NOISY_ENVIRONMENT`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-noisy",
                    durationActiveMs = 60_000L,
                    speechIntervals = listOf(Interval(0L, 60_000L)),
                    captureSegments = emptyList(),
                    transcript = null,
                    audioQuality = goodAudio().copy(isNoisy = true, qualityState = QualityState.NOISY),
                    vadGateApproved = true,
                ),
            )
        assertEquals(QualityState.NOISY, report.qualityState)
        val byKey = report.metrics.associateBy { it.key }
        listOf(
            MetricKey.SPEECH_RATIO,
            MetricKey.PAUSE_COUNT,
            MetricKey.PAUSE_MEDIAN_MS,
            MetricKey.PAUSE_MEAN_MS,
            MetricKey.PAUSE_P90_MS,
        ).forEach { key ->
            assertEquals(MetricState.UNAVAILABLE, byKey.getValue(key).state)
            assertNull(byKey.getValue(key).value)
            assertEquals("NOISY_ENVIRONMENT", byKey.getValue(key).reason)
        }
    }

    @Test
    fun `vadGateApproved false marca M03 e M04 como ESTIMATED com VAD_NOT_VALIDATED`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-vad-unvalidated",
                    durationActiveMs = 60_000L,
                    speechIntervals =
                        listOf(
                            Interval(0L, 20_000L),
                            Interval(21_000L, 45_000L),
                        ),
                    captureSegments = emptyList(),
                    transcript = Transcript(words(60), emptyList(), "pt-BR", "m1"),
                    audioQuality = goodAudio(),
                    // vadGateApproved usa padrao false
                ),
            )
        val byKey = report.metrics.associateBy { it.key }
        listOf(
            MetricKey.SPEECH_RATIO,
            MetricKey.PAUSE_COUNT,
            MetricKey.PAUSE_MEDIAN_MS,
            MetricKey.PAUSE_MEAN_MS,
            MetricKey.PAUSE_P90_MS,
        ).forEach { key ->
            val metric = byKey.getValue(key)
            assertEquals(MetricState.ESTIMATED, metric.state)
            assertEquals("VAD_NOT_VALIDATED", metric.reason)
            assertTrue(metric.paramsJson.contains("\"vadDetectorId\":\"energy_fallback_v1\""))
            assertTrue(metric.paramsJson.contains("\"vadGateApproved\":false"))
        }
    }

    @Test
    fun `zero amostras retorna CLIPPING_RATIO UNAVAILABLE com value null`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-no-samples",
                    durationActiveMs = 30_000L,
                    speechIntervals = listOf(Interval(0L, 20_000L)),
                    captureSegments = emptyList(),
                    transcript = null,
                    audioQuality = goodAudio().copy(rmsDbfs = null, sampleCount = 0L, clippingRatio = 0.0),
                ),
            )
        val clipping = report.metrics.first { it.key == MetricKey.CLIPPING_RATIO }
        assertEquals(MetricState.UNAVAILABLE, clipping.state)
        assertNull(clipping.value)
        assertEquals("NO_AUDIO_SAMPLES", clipping.reason)
    }

    @Test
    fun `RuleBasedCoach grava fillerIds reais e usa evidence vazia em qualidade`() =
        runTest {
            val noisyReport =
                engine.analyze(
                    AnalysisInput(
                        sessionId = "c-noisy",
                        durationActiveMs = 30_000L,
                        speechIntervals = listOf(Interval(0L, 20_000L)),
                        captureSegments = emptyList(),
                        transcript = null,
                        audioQuality = goodAudio().copy(isNoisy = true, qualityState = QualityState.NOISY),
                    ),
                )
            assertEquals("{}", coach.suggest(noisyReport, null)!!.evidenceRefsJson)

            val fillers =
                listOf(
                    FillerEvent("f-10", "c-fillers", "t1", 0, 1, 1_000L, 1_200L, "né", FillerState.CANDIDATE, FillerSource.AUTO_RULE),
                    FillerEvent("f-11", "c-fillers", "t1", 5, 6, 5_000L, 5_200L, "né", FillerState.CANDIDATE, FillerSource.AUTO_RULE),
                    FillerEvent("f-12", "c-fillers", "t1", 10, 11, 10_000L, 10_200L, "né", FillerState.CANDIDATE, FillerSource.AUTO_RULE),
                )
            val fillerReport =
                engine.analyze(
                    AnalysisInput(
                        sessionId = "c-fillers",
                        durationActiveMs = 60_000L,
                        speechIntervals = listOf(Interval(0L, 40_000L)),
                        captureSegments = emptyList(),
                        transcript = Transcript(words(140), emptyList(), "pt-BR", "m1"),
                        existingFillers = fillers,
                        audioQuality = goodAudio(),
                        vadGateApproved = true,
                    ),
                )
            val fillerTip = coach.suggest(fillerReport, null)!!
            assertTrue(fillerTip.evidenceRefsJson.contains("\"fillerIds\":[\"f-10\",\"f-11\",\"f-12\"]"))
        }

    @Test
    fun `ruido NOISY zera speechMs e intervalos e marca WPM_SPOKEN UNAVAILABLE mesmo com transcript`() {
        val report =
            engine.analyze(
                AnalysisInput(
                    sessionId = "s-noisy-transcript",
                    durationActiveMs = 60_000L,
                    speechIntervals = listOf(Interval(0L, 60_000L)),
                    captureSegments = emptyList(),
                    transcript = Transcript(words(60), emptyList(), "pt-BR", "m1"),
                    audioQuality = goodAudio().copy(isNoisy = true, qualityState = QualityState.NOISY),
                ),
            )
        assertEquals(QualityState.NOISY, report.qualityState)
        assertEquals(0L, report.speechMs)
        assertTrue(report.speechIntervals.isEmpty())
        val byKey = report.metrics.associateBy { it.key }
        val wpmSpoken = byKey.getValue(MetricKey.WPM_SPOKEN)
        assertEquals(MetricState.UNAVAILABLE, wpmSpoken.state)
        assertNull(wpmSpoken.value)
        assertEquals("NOISY_ENVIRONMENT", wpmSpoken.reason)
        val speechRatio = byKey.getValue(MetricKey.SPEECH_RATIO)
        assertEquals(MetricState.UNAVAILABLE, speechRatio.state)
        assertNull(speechRatio.value)
    }
}
