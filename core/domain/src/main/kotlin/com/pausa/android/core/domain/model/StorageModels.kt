package com.pausa.android.core.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class ModelInstallState {
    NOT_INSTALLED,
    DOWNLOADING,
    VERIFYING,
    INSTALLED,
    CORRUPT,
    FAILED,
}

@Serializable
data class ModelManifest(
    val id: String,
    val version: String,
    val architecture: String,
    val languages: List<String>,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    val license: String,
    val runtime: String,
    val installState: ModelInstallState = ModelInstallState.NOT_INSTALLED,
    val localPath: String? = null,
)

@Serializable
enum class RetentionPolicy(val days: Int?) {
    DELETE_AFTER_REVIEW(null),
    HOURS_24(1),
    DAYS_7(7),
    DAYS_30(30),
    DAYS_90(90),
}

@Serializable
data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val defaultDurationSec: Int = 180,
    val metronomeBpm: Int = 45,
    val metronomeEnabled: Boolean = true,
    val reduceMotion: Boolean = false,
    val retentionPolicy: RetentionPolicy = RetentionPolicy.HOURS_24,
    val saveTranscriptByDefault: Boolean = false,
    val activeModelId: String? = null,
    val targetWpmMin: Int = 120,
    val targetWpmMax: Int = 160,
)

@Serializable
data class ConsentGrant(
    val id: String,
    val integration: String,
    val scope: String,
    val grantedAtUtcMs: Long,
    val revokedAtUtcMs: Long?,
    val version: Int,
)

@Serializable
data class ExportJob(
    val id: String,
    val sessionId: String?,
    val format: String,
    val status: String,
    val createdAtUtcMs: Long,
    val expiresAtUtcMs: Long?,
)

@Serializable
data class SessionDetail(
    val session: Session,
    val audioAsset: AudioAsset?,
    val segments: List<CaptureSegment>,
    val latestTranscript: TranscriptRevision?,
    val speechIntervals: List<Interval>,
    val metrics: List<MetricResult>,
    val fillers: List<FillerEvent>,
    val tip: CoachTip?,
)

/**
 * Motivo tipado para falha ao descriptografar dados locais protegidos pelo Android Keystore.
 */
@Serializable
enum class SessionKeyUnavailableReason {
    KEY_INVALIDATED,
    KEY_UNAVAILABLE,
    AUTHENTICATION_FAILED,
}

/**
 * Estado tipado de carregamento de [SessionDetail] para consumo pela UI em S08, S09 e S10.
 */
sealed interface SessionDetailUiState {
    data object Loading : SessionDetailUiState
    data class Ready(val detail: SessionDetail) : SessionDetailUiState
    data class NotFound(val sessionId: String) : SessionDetailUiState
    data class KeyUnavailable(
        val sessionId: String,
        val reason: SessionKeyUnavailableReason,
    ) : SessionDetailUiState
}
