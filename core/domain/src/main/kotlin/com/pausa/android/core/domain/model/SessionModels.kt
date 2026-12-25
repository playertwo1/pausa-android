package com.pausa.android.core.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class SessionMode {
    FREE_SPEECH,
}

@Serializable
enum class SessionStatus {
    RECORDING,
    USER_PAUSED,
    FINALIZING,
    ANALYZING,
    REVIEW,
    SAVED,
    INTERRUPTED,
    FAILED,
    DISCARDED,
    PENDING_DELETE,
}

@Serializable
enum class InputType {
    MICROPHONE,
    IMPORTED,
}

@Serializable
enum class QualityState {
    GOOD,
    DEGRADED,
    INSUFFICIENT,
    SILENT,
    NOISY,
    UNKNOWN,
}

@Serializable
enum class SessionState {
    IDLE,
    PREPARING,
    COUNTDOWN,
    RECORDING,
    USER_PAUSED,
    FINALIZING,
    ANALYZING,
    REVIEW,
    SAVED,
    INTERRUPTED,
    FAILED,
    RECOVER_OR_DISCARD,
    DISCARDED,
}

/**
 * Máquina de estados normativa conforme SPEC §3.3.
 * Transições idempotentes devem ser tratadas pelo controller sob mutex.
 */
object SessionStateMachine {
    private val allowedTransitions: Map<SessionState, Set<SessionState>> =
        mapOf(
            SessionState.IDLE to setOf(SessionState.PREPARING),
            SessionState.PREPARING to setOf(SessionState.COUNTDOWN, SessionState.IDLE),
            SessionState.COUNTDOWN to setOf(SessionState.RECORDING, SessionState.IDLE),
            SessionState.RECORDING to
                setOf(
                    SessionState.USER_PAUSED,
                    SessionState.FINALIZING,
                    SessionState.INTERRUPTED,
                    SessionState.FAILED,
                ),
            SessionState.USER_PAUSED to
                setOf(
                    SessionState.RECORDING,
                    SessionState.FINALIZING,
                    SessionState.INTERRUPTED,
                    SessionState.FAILED,
                ),
            SessionState.FINALIZING to
                setOf(
                    SessionState.ANALYZING,
                    SessionState.INTERRUPTED,
                    SessionState.FAILED,
                ),
            SessionState.ANALYZING to
                setOf(
                    SessionState.REVIEW,
                    SessionState.INTERRUPTED,
                    SessionState.FAILED,
                ),
            SessionState.REVIEW to
                setOf(
                    SessionState.SAVED,
                    SessionState.DISCARDED,
                ),
            SessionState.INTERRUPTED to setOf(SessionState.RECOVER_OR_DISCARD),
            SessionState.FAILED to setOf(SessionState.RECOVER_OR_DISCARD),
            SessionState.RECOVER_OR_DISCARD to
                setOf(
                    SessionState.ANALYZING,
                    SessionState.DISCARDED,
                    SessionState.IDLE,
                ),
            SessionState.SAVED to emptySet(),
            SessionState.DISCARDED to emptySet(),
        )

    fun canTransition(
        from: SessionState,
        to: SessionState,
    ): Boolean = allowedTransitions[from]?.contains(to) == true
}

/**
 * Entidade principal de sessão conforme SPEC §6.1.
 */
@Serializable
data class Session(
    val id: String,
    val createdAtUtcMs: Long,
    val mode: SessionMode,
    val topic: String? = null,
    val goalId: String? = null,
    val durationActiveMs: Long,
    val speechMs: Long? = null,
    val status: SessionStatus,
    val inputType: InputType = InputType.MICROPHONE,
    val language: String = "pt-BR",
    val modelId: String? = null,
    val metricsVersion: String,
    val qualityState: QualityState = QualityState.UNKNOWN,
    val audioId: String? = null,
    val revision: Int = 1,
    val retentionUntilUtcMs: Long? = null,
    val isAcousticOnly: Boolean = false,
) {
    init {
        require(durationActiveMs >= 0) {
            "durationActiveMs deve ser >= 0 (recebido: $durationActiveMs)"
        }
    }
}

/**
 * Projeção leve de sessão para listagens (Hoje, Histórico, Evolução),
 * contendo apenas metadados da sessão e métricas resumidas sem transcrição ou áudio.
 */
@Serializable
data class SessionSummary(
    val session: Session,
    val wpmGlobal: Double?,
    val pauseMedianMs: Double?,
)

/**
 * Metadados do arquivo de áudio privado associado à sessão (SPEC §6.1).
 */
@Serializable
data class AudioAsset(
    val id: String,
    val privateRelativePath: String,
    val codec: String,
    val sampleRate: Int,
    val channels: Int,
    val numSamples: Long,
    val encrypted: Boolean,
    val sizeBytes: Long,
    val sha256: String? = null,
    val status: String,
)

/**
 * Segmento contínuo de captura separado por pausa manual ou interrupção (SPEC §2.2 e §6.1).
 */
@Serializable
data class CaptureSegment(
    val id: String,
    val sessionId: String,
    val mediaStartMs: Long,
    val mediaEndMs: Long,
    val elapsedStartMs: Long,
    val route: String,
    val interruptionReason: String? = null,
)
