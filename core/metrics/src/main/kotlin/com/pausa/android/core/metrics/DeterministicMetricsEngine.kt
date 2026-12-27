package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.AnalysisInput
import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.port.MetricsEngine
import kotlin.math.ceil
import kotlin.math.floor
import com.pausa.android.core.domain.model.MIN_COMPARABLE_SPEECH_MS as COMPARABLE_SPEECH_MS

/**
 * Motor determinístico de métricas M01–M06 (SPEC §§5, 5.1, 5.2 e ADR-005).
 *
 * Invariantes:
 * - Zero dependências Android (Kotlin JVM puro).
 * - Nunca duplica tempo de fala: intervalos VAD sobrepostos são unidos e clampados em `[0, durationActiveMs]`.
 * - Pausas manuais/interrupções não entram em pausas internas (separação via [AnalysisInput.captureSegments]).
 * - Métricas indisponíveis têm sempre `value = null` e `reason` explícito (nunca zero).
 */
class DeterministicMetricsEngine(
    private val fillerDetector: FillerDetector = FillerDetector(),
) : MetricsEngine {
    override fun analyze(input: AnalysisInput): AnalysisReport {
        val version = input.algorithmVersion.ifBlank { ALGORITHM_VERSION }
        val durationActiveMs = input.durationActiveMs.coerceAtLeast(0L)
        val pauseThresholdMs = input.pauseThresholdMs.coerceAtLeast(0L)
        val paramsJson =
            "{\"pauseThresholdMs\":$pauseThresholdMs,\"fillerListVersion\":\"${FillerDetector.FILLER_LIST_VERSION}\",\"vadDetectorId\":\"${escapeJson(input.vadDetectorId)}\",\"vadGateApproved\":${input.vadGateApproved}}"

        val mergedSpeech = mergeAndClampIntervals(input.speechIntervals, durationActiveMs)
        val speechMs = mergedSpeech.sumOf { it.durationMs }.coerceAtMost(durationActiveMs)
        val isSilent = speechMs == 0L || input.audioQuality.isSilent
        val isNoisy = !isSilent && (input.audioQuality.isNoisy || input.audioQuality.qualityState == QualityState.NOISY)

        val vadState =
            when {
                !input.vadGateApproved -> MetricState.ESTIMATED
                input.audioQuality.droppedFrames > 0 -> MetricState.ESTIMATED
                else -> MetricState.MEASURED
            }
        val vadReason =
            when {
                !input.vadGateApproved -> REASON_VAD_NOT_VALIDATED
                else -> null
            }

        val tokens = tokenizeTranscript(input.transcript)
        val wordCount = tokens.size

        val qualityState =
            resolveQualityState(
                input = input,
                speechMs = speechMs,
                wordCount = wordCount,
                isSilent = isSilent,
            )

        val metrics = mutableListOf<MetricResult>()

        // M03 — Proporção de fala
        metrics.add(computeSpeechRatio(durationActiveMs, speechMs, isSilent, isNoisy, vadState, vadReason, version, paramsJson))

        // M04 — Pausas internas elegíveis
        val eligiblePausesMs =
            if (isSilent || isNoisy) {
                emptyList()
            } else {
                computeEligiblePausesMs(mergedSpeech, input.captureSegments, pauseThresholdMs)
            }
        metrics.addAll(computePauseMetrics(eligiblePausesMs, isSilent, isNoisy, vadState, vadReason, version, paramsJson))

        // M01, M02, M05 — Métricas textuais e de ritmo
        val fillers =
            computeTextMetrics(
                input = input,
                durationActiveMs = durationActiveMs,
                speechMs = speechMs,
                isSilent = isSilent,
                isNoisy = isNoisy,
                tokens = tokens,
                version = version,
                paramsJson = paramsJson,
                output = metrics,
            )

        // M06 — Nível RMS dBFS e Clipping %
        metrics.addAll(computeAudioQualityMetrics(input, version, paramsJson))

        return AnalysisReport(
            sessionId = input.sessionId,
            metricsVersion = version,
            qualityState = qualityState,
            speechMs = if (isSilent || isNoisy) 0L else speechMs,
            metrics = metrics,
            fillers = fillers,
            speechIntervals = if (isSilent || isNoisy) emptyList() else mergedSpeech,
            tip = null,
        )
    }

    private fun computeSpeechRatio(
        durationActiveMs: Long,
        speechMs: Long,
        isSilent: Boolean,
        isNoisy: Boolean,
        vadState: MetricState,
        vadReason: String?,
        version: String,
        paramsJson: String,
    ): MetricResult {
        if (durationActiveMs <= 0L) {
            return unavailable(MetricKey.SPEECH_RATIO, "%", "ZERO_DENOMINATOR", version, paramsJson)
        }
        if (isSilent) {
            return unavailable(MetricKey.SPEECH_RATIO, "%", REASON_NO_SPEECH, version, paramsJson)
        }
        if (isNoisy) {
            return unavailable(MetricKey.SPEECH_RATIO, "%", REASON_NOISY_ENVIRONMENT, version, paramsJson)
        }
        val ratio = (speechMs.toDouble() / durationActiveMs.toDouble()) * 100.0
        return MetricResult(
            key = MetricKey.SPEECH_RATIO,
            value = ratio,
            unit = "%",
            coverage = 1.0,
            state = vadState,
            reason = vadReason,
            algorithmVersion = version,
            paramsJson = paramsJson,
        )
    }

    private fun computePauseMetrics(
        eligiblePausesMs: List<Double>,
        isSilent: Boolean,
        isNoisy: Boolean,
        vadState: MetricState,
        vadReason: String?,
        version: String,
        paramsJson: String,
    ): List<MetricResult> {
        if (isSilent) {
            return listOf(
                unavailable(MetricKey.PAUSE_COUNT, "count", REASON_NO_SPEECH, version, paramsJson),
                unavailable(MetricKey.PAUSE_MEDIAN_MS, "ms", REASON_NO_SPEECH, version, paramsJson),
                unavailable(MetricKey.PAUSE_MEAN_MS, "ms", REASON_NO_SPEECH, version, paramsJson),
                unavailable(MetricKey.PAUSE_P90_MS, "ms", REASON_NO_SPEECH, version, paramsJson),
            )
        }
        if (isNoisy) {
            return listOf(
                unavailable(MetricKey.PAUSE_COUNT, "count", REASON_NOISY_ENVIRONMENT, version, paramsJson),
                unavailable(MetricKey.PAUSE_MEDIAN_MS, "ms", REASON_NOISY_ENVIRONMENT, version, paramsJson),
                unavailable(MetricKey.PAUSE_MEAN_MS, "ms", REASON_NOISY_ENVIRONMENT, version, paramsJson),
                unavailable(MetricKey.PAUSE_P90_MS, "ms", REASON_NOISY_ENVIRONMENT, version, paramsJson),
            )
        }
        val countMetric =
            MetricResult(
                key = MetricKey.PAUSE_COUNT,
                value = eligiblePausesMs.size.toDouble(),
                unit = "count",
                coverage = 1.0,
                state = vadState,
                reason = vadReason,
                algorithmVersion = version,
                paramsJson = paramsJson,
            )
        if (eligiblePausesMs.isEmpty()) {
            return listOf(
                countMetric,
                unavailable(MetricKey.PAUSE_MEDIAN_MS, "ms", REASON_NO_ELIGIBLE_PAUSES, version, paramsJson),
                unavailable(MetricKey.PAUSE_MEAN_MS, "ms", REASON_NO_ELIGIBLE_PAUSES, version, paramsJson),
                unavailable(MetricKey.PAUSE_P90_MS, "ms", REASON_NO_ELIGIBLE_PAUSES, version, paramsJson),
            )
        }
        val sorted = eligiblePausesMs.sorted()
        val mean = sorted.average()
        val median = percentile(sorted, 0.5)
        val p90 = percentile(sorted, 0.9)
        return listOf(
            countMetric,
            MetricResult(MetricKey.PAUSE_MEDIAN_MS, median, "ms", 1.0, vadState, reason = vadReason, algorithmVersion = version, paramsJson = paramsJson),
            MetricResult(MetricKey.PAUSE_MEAN_MS, mean, "ms", 1.0, vadState, reason = vadReason, algorithmVersion = version, paramsJson = paramsJson),
            MetricResult(MetricKey.PAUSE_P90_MS, p90, "ms", 1.0, vadState, reason = vadReason, algorithmVersion = version, paramsJson = paramsJson),
        )
    }

    private fun computeTextMetrics(
        input: AnalysisInput,
        durationActiveMs: Long,
        speechMs: Long,
        isSilent: Boolean,
        isNoisy: Boolean,
        tokens: List<Token>,
        version: String,
        paramsJson: String,
        output: MutableList<MetricResult>,
    ): List<FillerEvent> {
        val wordCount = tokens.size

        if (isSilent) {
            output.add(unavailable(MetricKey.WPM_GLOBAL, "words/min", REASON_NO_SPEECH, version, paramsJson))
            output.add(unavailable(MetricKey.WPM_SPOKEN, "words/min", REASON_NO_SPEECH, version, paramsJson))
            output.add(unavailable(MetricKey.FILLER_CANDIDATES, "count", REASON_NO_SPEECH, version, paramsJson))
            output.add(unavailable(MetricKey.FILLER_PER_MIN, "count/min", REASON_NO_SPEECH, version, paramsJson))
            output.add(unavailable(MetricKey.FILLER_PER_100_WORDS, "count/100w", REASON_NO_SPEECH, version, paramsJson))
            return emptyList()
        }

        val transcript = input.transcript
        if (transcript == null) {
            output.add(unavailable(MetricKey.WPM_GLOBAL, "words/min", REASON_NO_TRANSCRIPT, version, paramsJson))
            output.add(unavailable(MetricKey.WPM_SPOKEN, "words/min", REASON_NO_TRANSCRIPT, version, paramsJson))
            output.add(unavailable(MetricKey.FILLER_CANDIDATES, "count", REASON_NO_TRANSCRIPT, version, paramsJson))
            output.add(unavailable(MetricKey.FILLER_PER_MIN, "count/min", REASON_NO_TRANSCRIPT, version, paramsJson))
            output.add(unavailable(MetricKey.FILLER_PER_100_WORDS, "count/100w", REASON_NO_TRANSCRIPT, version, paramsJson))
            return emptyList()
        }

        if (wordCount == 0) {
            output.add(unavailable(MetricKey.WPM_GLOBAL, "words/min", REASON_ASR_EMPTY_WITH_SPEECH, version, paramsJson))
            output.add(unavailable(MetricKey.WPM_SPOKEN, "words/min", REASON_ASR_EMPTY_WITH_SPEECH, version, paramsJson))
            output.add(unavailable(MetricKey.FILLER_CANDIDATES, "count", REASON_ASR_EMPTY_WITH_SPEECH, version, paramsJson))
            output.add(unavailable(MetricKey.FILLER_PER_MIN, "count/min", REASON_ASR_EMPTY_WITH_SPEECH, version, paramsJson))
            output.add(unavailable(MetricKey.FILLER_PER_100_WORDS, "count/100w", REASON_ASR_EMPTY_WITH_SPEECH, version, paramsJson))
            return emptyList()
        }

        val lowCoverage = speechMs < MIN_COMPARABLE_SPEECH_MS || wordCount < MIN_COMPARABLE_WORDS
        val coverage =
            minOf(
                (speechMs.toDouble() / MIN_COMPARABLE_SPEECH_MS.toDouble()).coerceIn(0.0, 1.0),
                (wordCount.toDouble() / MIN_COMPARABLE_WORDS.toDouble()).coerceIn(0.0, 1.0),
            )
        val lowCoverageReason = if (lowCoverage) REASON_LOW_COVERAGE else null
        val isTranscriptUserEdited = transcript.origin == TranscriptOrigin.USER_EDITED

        // M01 — WPM global
        val wpmState = if (isTranscriptUserEdited) MetricState.USER_EDITED else MetricState.ESTIMATED
        if (durationActiveMs <= 0L) {
            output.add(unavailable(MetricKey.WPM_GLOBAL, "words/min", "ZERO_DENOMINATOR", version, paramsJson))
        } else {
            val wpmGlobal = 60.0 * wordCount.toDouble() / (durationActiveMs.toDouble() / 1000.0)
            output.add(
                MetricResult(
                    key = MetricKey.WPM_GLOBAL,
                    value = wpmGlobal,
                    unit = "words/min",
                    coverage = coverage,
                    state = wpmState,
                    reason = lowCoverageReason,
                    algorithmVersion = version,
                    paramsJson = paramsJson,
                ),
            )
        }

        // M02 — WPM falado
        if (isNoisy) {
            output.add(unavailable(MetricKey.WPM_SPOKEN, "words/min", REASON_NOISY_ENVIRONMENT, version, paramsJson))
        } else if (speechMs <= 0L) {
            output.add(unavailable(MetricKey.WPM_SPOKEN, "words/min", REASON_NO_SPEECH, version, paramsJson))
        } else {
            val wpmSpoken = 60.0 * wordCount.toDouble() / (speechMs.toDouble() / 1000.0)
            output.add(
                MetricResult(
                    key = MetricKey.WPM_SPOKEN,
                    value = wpmSpoken,
                    unit = "words/min",
                    coverage = coverage,
                    state = wpmState,
                    reason = lowCoverageReason,
                    algorithmVersion = version,
                    paramsJson = paramsJson,
                ),
            )
        }

        // M05 — Candidatos / revisados de muletas
        val existingFillers = input.existingFillers
        val fillers =
            existingFillers
                ?: fillerDetector.detect(
                    sessionId = input.sessionId,
                    transcriptId = "${input.sessionId}-transcript",
                    tokens = tokens,
                )

        val userReviewed =
            existingFillers != null &&
                (
                    isTranscriptUserEdited ||
                        existingFillers.any { it.state != FillerState.CANDIDATE || it.source == FillerSource.USER }
                )
        val fillerState = if (userReviewed) MetricState.USER_EDITED else MetricState.ESTIMATED

        val activeFillersCount = fillers.count { it.state != FillerState.REJECTED }

        output.add(
            MetricResult(
                key = MetricKey.FILLER_CANDIDATES,
                value = activeFillersCount.toDouble(),
                unit = "count",
                coverage = coverage,
                state = fillerState,
                reason = lowCoverageReason,
                algorithmVersion = version,
                paramsJson = paramsJson,
            ),
        )

        if (durationActiveMs <= 0L) {
            output.add(unavailable(MetricKey.FILLER_PER_MIN, "count/min", "ZERO_DENOMINATOR", version, paramsJson))
        } else {
            val perMin = activeFillersCount.toDouble() / (durationActiveMs.toDouble() / 60_000.0)
            output.add(
                MetricResult(
                    key = MetricKey.FILLER_PER_MIN,
                    value = perMin,
                    unit = "count/min",
                    coverage = coverage,
                    state = fillerState,
                    reason = lowCoverageReason,
                    algorithmVersion = version,
                    paramsJson = paramsJson,
                ),
            )
        }

        val per100Words = (activeFillersCount.toDouble() / wordCount.toDouble()) * 100.0
        output.add(
            MetricResult(
                key = MetricKey.FILLER_PER_100_WORDS,
                value = per100Words,
                unit = "count/100w",
                coverage = coverage,
                state = fillerState,
                reason = lowCoverageReason,
                algorithmVersion = version,
                paramsJson = paramsJson,
            ),
        )

        return fillers
    }

    private fun computeAudioQualityMetrics(
        input: AnalysisInput,
        version: String,
        paramsJson: String,
    ): List<MetricResult> {
        val rmsMetric =
            if (input.audioQuality.rmsDbfs != null) {
                MetricResult(
                    key = MetricKey.RMS_DBFS,
                    value = input.audioQuality.rmsDbfs,
                    unit = "dBFS",
                    coverage = 1.0,
                    state = MetricState.MEASURED,
                    algorithmVersion = version,
                    paramsJson = paramsJson,
                )
            } else {
                unavailable(MetricKey.RMS_DBFS, "dBFS", "NO_AUDIO_LEVEL", version, paramsJson)
            }

        val clippingMetric =
            if (input.audioQuality.rmsDbfs == null && input.audioQuality.sampleCount == 0L) {
                unavailable(MetricKey.CLIPPING_RATIO, "ratio", REASON_NO_AUDIO_SAMPLES, version, paramsJson)
            } else {
                MetricResult(
                    key = MetricKey.CLIPPING_RATIO,
                    value = input.audioQuality.clippingRatio,
                    unit = "ratio",
                    coverage = 1.0,
                    state = MetricState.MEASURED,
                    algorithmVersion = version,
                    paramsJson = paramsJson,
                )
            }

        return listOf(rmsMetric, clippingMetric)
    }

    private fun resolveQualityState(
        input: AnalysisInput,
        speechMs: Long,
        wordCount: Int,
        isSilent: Boolean,
    ): QualityState {
        if (isSilent) return QualityState.SILENT
        if (input.audioQuality.qualityState == QualityState.NOISY || input.audioQuality.isNoisy) {
            return QualityState.NOISY
        }
        if (input.audioQuality.qualityState == QualityState.DEGRADED || input.audioQuality.droppedFrames > 0) {
            return QualityState.DEGRADED
        }
        if (speechMs < MIN_COMPARABLE_SPEECH_MS) {
            return QualityState.INSUFFICIENT
        }
        if (input.transcript != null && wordCount < MIN_COMPARABLE_WORDS) {
            return QualityState.INSUFFICIENT
        }
        return QualityState.GOOD
    }

    private fun tokenizeTranscript(transcript: Transcript?): List<Token> {
        if (transcript == null) return emptyList()
        return if (transcript.words.isNotEmpty()) {
            PtBrTokenizer.tokenizeWords(transcript.words)
        } else {
            PtBrTokenizer.tokenize(transcript.rawText)
        }
    }

    private fun unavailable(
        key: MetricKey,
        unit: String,
        reason: String,
        version: String,
        paramsJson: String,
    ): MetricResult =
        MetricResult(
            key = key,
            value = null,
            unit = unit,
            coverage = 0.0,
            state = MetricState.UNAVAILABLE,
            reason = reason,
            algorithmVersion = version,
            paramsJson = paramsJson,
        )

    companion object {
        const val ALGORITHM_VERSION = "1.0.0"
        const val DEFAULT_PAUSE_THRESHOLD_MS = 300L
        const val MIN_COMPARABLE_SPEECH_MS = COMPARABLE_SPEECH_MS
        const val MIN_COMPARABLE_WORDS = 20

        const val REASON_NO_SPEECH = "NO_SPEECH_DETECTED"
        const val REASON_NO_TRANSCRIPT = "NO_TRANSCRIPT"
        const val REASON_ASR_EMPTY_WITH_SPEECH = "ASR_EMPTY_WITH_SPEECH"
        const val REASON_NO_ELIGIBLE_PAUSES = "NO_ELIGIBLE_PAUSES"
        const val REASON_LOW_COVERAGE = "LOW_COVERAGE"
        const val REASON_NOISY_ENVIRONMENT = "NOISY_ENVIRONMENT"
        const val REASON_VAD_NOT_VALIDATED = "VAD_NOT_VALIDATED"
        const val REASON_NO_AUDIO_SAMPLES = "NO_AUDIO_SAMPLES"

        private fun escapeJson(value: String): String = value.replace("\\", "\\\\").replace("\"", "\\\"")

        /**
         * Une intervalos sobrepostos ou adjacentes e faz clamp dentro de `[0, durationActiveMs]`.
         * Garante que nunca haja duplicação de tempo de fala nem overflow além da duração ativa.
         */
        internal fun mergeAndClampIntervals(
            intervals: List<Interval>,
            durationActiveMs: Long,
        ): List<Interval> {
            if (intervals.isEmpty() || durationActiveMs <= 0L) return emptyList()

            val clamped =
                intervals
                    .mapNotNull { interval ->
                        val start = interval.startMs.coerceIn(0L, durationActiveMs)
                        val end = interval.endMs.coerceIn(0L, durationActiveMs)
                        if (end > start) Interval(start, end) else null
                    }.sortedWith(compareBy<Interval> { it.startMs }.thenBy { it.endMs })

            if (clamped.isEmpty()) return emptyList()

            val merged = mutableListOf<Interval>()
            var current = clamped[0]
            for (i in 1 until clamped.size) {
                val next = clamped[i]
                if (next.startMs <= current.endMs) {
                    current = Interval(current.startMs, maxOf(current.endMs, next.endMs))
                } else {
                    merged.add(current)
                    current = next
                }
            }
            merged.add(current)
            return merged
        }

        /**
         * Calcula pausas internas elegíveis (>= [pauseThresholdMs]) entre intervalos de fala unidos,
         * excluindo silêncio inicial/final e sem cruzar fronteiras de pausa manual ([captureSegments]).
         */
        internal fun computeEligiblePausesMs(
            mergedSpeech: List<Interval>,
            captureSegments: List<CaptureSegment>,
            pauseThresholdMs: Long,
        ): List<Double> {
            if (mergedSpeech.size < 2) return emptyList()

            val sortedSegments = captureSegments.sortedBy { it.mediaStartMs }
            val result = mutableListOf<Double>()

            for (i in 0 until mergedSpeech.size - 1) {
                val prev = mergedSpeech[i]
                val next = mergedSpeech[i + 1]
                val gapMs = next.startMs - prev.endMs
                if (gapMs < pauseThresholdMs) continue
                if (crossesSegmentBoundary(prev.endMs, next.startMs, sortedSegments)) continue
                result.add(gapMs.toDouble())
            }
            return result
        }

        private fun crossesSegmentBoundary(
            gapStartMs: Long,
            gapEndMs: Long,
            sortedSegments: List<CaptureSegment>,
        ): Boolean {
            if (sortedSegments.size < 2) return false
            for (i in 0 until sortedSegments.size - 1) {
                val currentEnd = sortedSegments[i].mediaEndMs
                val nextStart = sortedSegments[i + 1].mediaStartMs
                // O intervalo de silêncio cruza uma pausa manual / interrupção entre segmentos.
                if (gapStartMs <= currentEnd && gapEndMs >= nextStart) {
                    return true
                }
            }
            return false
        }

        internal fun percentile(
            sortedValues: List<Double>,
            p: Double,
        ): Double {
            require(sortedValues.isNotEmpty()) { "Lista vazia para cálculo de percentil" }
            if (sortedValues.size == 1) return sortedValues[0]
            val clampedP = p.coerceIn(0.0, 1.0)
            val index = clampedP * (sortedValues.size - 1)
            val lower = floor(index).toInt()
            val upper = ceil(index).toInt()
            if (lower == upper) return sortedValues[lower]
            val fraction = index - lower
            return sortedValues[lower] + fraction * (sortedValues[upper] - sortedValues[lower])
        }
    }
}
