package com.pausa.android.core.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class MetricKey {
    WPM_GLOBAL,
    WPM_SPOKEN,
    SPEECH_RATIO,
    PAUSE_COUNT,
    PAUSE_MEDIAN_MS,
    PAUSE_MEAN_MS,
    PAUSE_P90_MS,
    FILLER_CANDIDATES,
    FILLER_PER_MIN,
    FILLER_PER_100_WORDS,
    RMS_DBFS,
    CLIPPING_RATIO,
}

@Serializable
enum class MetricState {
    MEASURED,
    ESTIMATED,
    UNAVAILABLE,
    USER_EDITED,
}

@Serializable
enum class FillerState {
    CANDIDATE,
    CONFIRMED,
    REJECTED,
    MANUAL,
}

@Serializable
enum class FillerSource {
    AUTO_RULE,
    USER,
}

/**
 * Resultado determinístico de uma métrica (SPEC §5 e §6.1).
 * Invariante: quando [state] == [MetricState.UNAVAILABLE], [value] DEVE ser null.
 */
@Serializable
data class MetricResult(
    val key: MetricKey,
    val value: Double?,
    val unit: String,
    val coverage: Double?,
    val state: MetricState,
    val reason: String? = null,
    val algorithmVersion: String = "1.0.0",
    val paramsJson: String = "{}",
) {
    init {
        if (state == MetricState.UNAVAILABLE) {
            require(value == null) {
                "MetricResult com state=UNAVAILABLE deve ter value=null (key=$key, value=$value)"
            }
        }
    }
}

@Serializable
data class FillerEvent(
    val id: String,
    val sessionId: String,
    val transcriptId: String,
    val tokenStart: Int,
    val tokenEnd: Int,
    val startMs: Long?,
    val endMs: Long?,
    val label: String,
    val state: FillerState,
    val source: FillerSource,
)

@Serializable
data class TrainingGoal(
    val id: String,
    val mode: SessionMode,
    val metricKey: MetricKey,
    val targetMin: Double?,
    val targetMax: Double?,
    val label: String,
    val createdAtUtcMs: Long,
    val active: Boolean,
)

@Serializable
data class CoachTip(
    val id: String,
    val sessionId: String,
    val ruleVersion: String,
    val text: String,
    val exercise: String,
    val evidenceRefsJson: String,
    val createdAtUtcMs: Long,
)

data class AnalysisInput(
    val sessionId: String,
    val durationActiveMs: Long,
    val speechIntervals: List<Interval>,
    val captureSegments: List<CaptureSegment>,
    val transcript: Transcript?,
    val existingFillers: List<FillerEvent>? = null,
    val audioQuality: AudioQualityMetrics,
    val pauseThresholdMs: Long = 300L,
    val algorithmVersion: String = "1.0.0",
    val vadDetectorId: String = "energy_fallback_v1",
    val vadGateApproved: Boolean = false,
)

@Serializable
data class AnalysisReport(
    val sessionId: String,
    val metricsVersion: String,
    val qualityState: QualityState,
    val speechMs: Long,
    val metrics: List<MetricResult>,
    val fillers: List<FillerEvent>,
    val speechIntervals: List<Interval>,
    val tip: CoachTip? = null,
)
