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
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

interface AudioSource {
    fun frames(): Flow<PcmFrame>
    suspend fun stop()
}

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
    suspend fun suggest(report: AnalysisReport, goal: TrainingGoal?): CoachTip?
}

interface SessionRepository {
    fun observeAll(): Flow<List<Session>>
    fun observe(id: String): Flow<SessionDetail?>
    fun observeDetailState(id: String): Flow<SessionDetailUiState> =
        observe(id)
            .map { detail ->
                if (detail == null) {
                    SessionDetailUiState.NotFound(id)
                } else {
                    SessionDetailUiState.Ready(detail)
                }
            }
            .onStart { emit(SessionDetailUiState.Loading) }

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
    suspend fun deleteAll()
    suspend fun cleanupPendingDeletes()
}

interface PreferencesRepository {
    fun observe(): Flow<UserPreferences>
    suspend fun update(transform: (UserPreferences) -> UserPreferences)
}

interface ModelRepository {
    fun observeManifests(): Flow<List<ModelManifest>>
    suspend fun verifyAndInstall(manifest: ModelManifest, filePath: String): Result<ModelManifest>
    suspend fun removeModel(id: String)
}

interface AudioPlayer {
    val isPlaying: StateFlow<Boolean>
    val currentPositionMs: StateFlow<Long>
    val playbackError: StateFlow<AudioPlaybackError?>
        get() = MutableStateFlow(null)

    suspend fun playRange(audio: AudioHandle, startMs: Long, endMs: Long)
    suspend fun pause()
    suspend fun stop()
    fun clearError() {}
}

interface SessionExporter {
    fun exportSummaryJson(detail: SessionDetail, includeTranscript: Boolean = false): String
}
