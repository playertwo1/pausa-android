package com.pausa.android.core.domain.port

import com.pausa.android.core.domain.model.AnalysisInput
import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.AudioPlaybackError
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.CoachTip
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.PcmFrame
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionDetailUiState
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionSummary
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import java.io.InputStream

/**
 * Fonte de captura de áudio PCM.
 *
 * Contrato de propriedade de frames: cada [PcmFrame] emitido por [frames] possui um
 * `ShortArray` exclusivo que o produtor não volta a mutar após a emissão.
 */
interface AudioSource {
    fun frames(): Flow<PcmFrame>

    suspend fun stop()
}

/**
 * Detector de atividade de voz (VAD).
 *
 * Contrato de propriedade de frames: [accept] trata [PcmFrame.samples] como somente leitura
 * e não muta o array recebido.
 */
interface VoiceDetector {
    fun accept(frame: PcmFrame): List<Interval>

    fun finish(): List<Interval>

    fun reset()
}

interface SpeechRecognizer {
    val modelId: String
    val isReady: Boolean

    suspend fun transcribe(
        audio: AudioHandle,
        language: String = "pt",
        onProgress: (Float?) -> Unit = {},
    ): Transcript

    fun cancel()
}

interface MetricsEngine {
    fun analyze(input: AnalysisInput): AnalysisReport
}

interface Coach {
    suspend fun suggest(
        report: AnalysisReport,
        goal: TrainingGoal?,
    ): CoachTip?
}

interface SessionRepository {
    fun observeAll(): Flow<List<Session>>

    fun observeSummaries(): Flow<List<SessionSummary>>

    fun observe(id: String): Flow<SessionDetail?>

    fun observeDetailState(id: String): Flow<SessionDetailUiState> =
        observe(id)
            .map { detail ->
                if (detail == null) {
                    SessionDetailUiState.NotFound(id)
                } else {
                    SessionDetailUiState.Ready(detail)
                }
            }.onStart { emit(SessionDetailUiState.Loading) }

    suspend fun commit(
        session: Session,
        report: AnalysisReport?,
        transcript: TranscriptRevision? = null,
        segments: List<CaptureSegment> = emptyList(),
        audioAsset: AudioAsset? = null,
    )

    suspend fun updateTranscriptRevision(
        sessionId: String,
        editedText: String,
        fillers: List<FillerEvent>,
        recalculatedReport: AnalysisReport,
    )

    suspend fun delete(id: String)

    suspend fun deleteAudio(sessionId: String)

    suspend fun deleteAll()

    suspend fun cleanupPendingDeletes()
}

/** Metas de treino, no máximo uma ativa por modo (SPEC §6.1, ADR-006). */
interface GoalRepository {
    fun observeActive(mode: SessionMode): Flow<TrainingGoal?>

    /** Retorna a meta mesmo inativa: sessões antigas mantêm o alvo com que foram gravadas. */
    suspend fun get(id: String): TrainingGoal?

    /** Torna [goal] a única meta ativa do seu modo, reaproveitando uma equivalente já gravada. */
    suspend fun activate(goal: TrainingGoal)

    /** Apaga todas as metas. Só na exclusão total, quando nenhuma sessão as referencia. */
    suspend fun deleteAll()

    suspend fun clearActive(mode: SessionMode)
}

interface PreferencesRepository {
    fun observe(): Flow<UserPreferences>

    suspend fun update(transform: (UserPreferences) -> UserPreferences)
}

interface ModelRepository {
    fun observeManifests(): Flow<List<ModelManifest>>

    suspend fun verifyAndInstall(
        manifest: ModelManifest,
        filePath: String,
    ): Result<ModelManifest>

    suspend fun verifyAndInstall(
        manifest: ModelManifest,
        openInputStream: () -> InputStream,
        expectedSizeBytes: Long? = null,
        onProgress: (Float) -> Unit = {},
    ): Result<ModelManifest> =
        Result.failure(
            UnsupportedOperationException("Importação em streaming não suportada por esta implementação."),
        )

    suspend fun removeModel(id: String)
}

interface AudioPlayer {
    val isPlaying: StateFlow<Boolean>
    val currentPositionMs: StateFlow<Long>
    val playbackError: StateFlow<AudioPlaybackError?>
        get() = MutableStateFlow(null)

    suspend fun playRange(
        audio: AudioHandle,
        startMs: Long,
        endMs: Long,
    )

    suspend fun pause()

    suspend fun stop()

    fun clearError() {}
}

interface SessionExporter {
    fun exportSummaryJson(
        detail: SessionDetail,
        includeTranscript: Boolean = false,
    ): String
}
