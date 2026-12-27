package com.pausa.android

import com.pausa.android.core.asr.AsrUnavailableException
import com.pausa.android.core.asr.ModelVerificationException
import com.pausa.android.core.audio.SessionCaptureResult
import com.pausa.android.core.domain.model.AnalysisInput
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.core.domain.port.Coach
import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.domain.port.MetricsEngine
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import com.pausa.android.core.domain.port.SessionRepository
import com.pausa.android.core.domain.port.SpeechRecognizer
import com.pausa.android.core.metrics.FillerReconciler
import com.pausa.android.core.metrics.isUserDecision
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.repository.RetentionCalculator
import com.pausa.android.feature.report.ProcessingStage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.time.Clock

internal class SessionAnalysisPipeline(
    private val sessionRepository: SessionRepository,
    private val goalRepository: GoalRepository,
    private val preferencesRepository: PreferencesRepository,
    private val modelRepository: ModelRepository,
    private val metricsEngine: MetricsEngine,
    private val coach: Coach,
    private val pcmBuffer: PcmCaptureBuffer,
    private val audioStore: EncryptedPcmFileStore?,
    private val speechRecognizerFactory: (modelId: String, speechIntervals: List<Interval>) -> SpeechRecognizer,
    private val clock: Clock,
    private val idFactory: () -> String,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val _analysisState = MutableStateFlow(AnalysisUiState())
    val analysisState: StateFlow<AnalysisUiState> = _analysisState.asStateFlow()

    @Volatile
    private var activeRecognizer: SpeechRecognizer? = null

    private val cachedAudioLock = Any()
    private var cachedAudioSessionId: String? = null
    private var cachedAudioAsset: AudioAsset? = null

    fun cancelActiveRecognizer() {
        activeRecognizer?.cancel()
    }

    fun clearCachedAudio(sessionId: String? = null) {
        synchronized(cachedAudioLock) {
            if (sessionId == null || cachedAudioSessionId == sessionId) {
                cachedAudioSessionId = null
                cachedAudioAsset = null
            }
        }
    }

    fun resetState() {
        clearCachedAudio()
        _analysisState.value = AnalysisUiState()
    }

    fun markFailed(
        errorMessage: String,
        failedStage: ProcessingStage = _analysisState.value.activeStage,
        isAcousticFallbackFailure: Boolean = false,
    ) {
        _analysisState.update {
            it.copy(
                phase =
                    AnalysisPhase.Failed(
                        failedStage = failedStage,
                        errorMessage = errorMessage,
                        isAcousticFallbackFailure = isAcousticFallbackFailure,
                    ),
                isRunning = false,
                progress = null,
                errorMessage = errorMessage,
            )
        }
    }

    fun markStopped(statusMessage: String) {
        _analysisState.value =
            AnalysisUiState(
                phase = AnalysisPhase.Idle,
                isRunning = false,
                progress = null,
                statusMessage = statusMessage,
                lastReportSessionId = null,
                errorMessage = null,
            )
    }

    /**
     * Executa a análise completa (acústica + ASR opcional) e persiste a sessão atomicamente.
     *
     * Regras da auditoria:
     * - AC06: quando `isSilent`, `isNoisy`, `SILENT` ou `NOISY`, NÃO chama o ASR.
     * - AC01/AC12: se ASR indisponível ou sem modelo instalado, fallback transparente para acústico.
     * - Privacidade: se `saveTranscriptByDefault == false`, não persiste transcrição nem fillers órfãos.
     */
    suspend fun analyzeCapture(
        result: SessionCaptureResult,
        forceAcousticOnly: Boolean = false,
        sessionStatus: SessionStatus = SessionStatus.SAVED,
    ): String =
        withContext(ioDispatcher) {
            _analysisState.value =
                AnalysisUiState(
                    phase = AnalysisPhase.Running,
                    isRunning = true,
                    progress = null,
                    activeStage = ProcessingStage.AUDIO_CAPTURED,
                    statusMessage = ProcessingStage.AUDIO_CAPTURED.label,
                    lastReportSessionId = null,
                    errorMessage = null,
                )

            val prefs = preferencesRepository.observe().first()
            val manifests = modelRepository.observeManifests().first()
            val installedActiveModel =
                prefs.activeModelId?.let { activeId ->
                    manifests.firstOrNull { it.id == activeId && it.installState == ModelInstallState.INSTALLED }
                }

            val audioAsset = persistAudioIfAvailable(result)
            val audioHandle =
                audioAsset?.let {
                    AudioHandle(
                        assetId = it.id,
                        path = it.privateRelativePath,
                        sampleRate = it.sampleRate,
                        channels = it.channels,
                        numSamples = it.numSamples,
                        encrypted = it.encrypted,
                    )
                }

            _analysisState.update {
                it.copy(
                    activeStage = ProcessingStage.PAUSES_DETECTED,
                    statusMessage = ProcessingStage.PAUSES_DETECTED.label,
                )
            }

            // Condição 2 da Auditoria (AC06): não chamar ASR em silêncio ou ruído extremo.
            val shouldSkipAsr =
                forceAcousticOnly ||
                    result.audioQuality.isSilent ||
                    result.audioQuality.isNoisy ||
                    result.audioQuality.qualityState == QualityState.SILENT ||
                    result.audioQuality.qualityState == QualityState.NOISY

            var transcript: Transcript? = null
            var usedModelId: String? = null

            if (!shouldSkipAsr && installedActiveModel != null && audioHandle != null) {
                _analysisState.update {
                    it.copy(
                        activeStage = ProcessingStage.TRANSCRIBING,
                        statusMessage = ProcessingStage.TRANSCRIBING.label,
                        progress = 0f,
                    )
                }
                val recognizer = speechRecognizerFactory(installedActiveModel.id, result.speechIntervals)
                activeRecognizer = recognizer
                try {
                    transcript =
                        recognizer.transcribe(
                            audio = audioHandle,
                            language = "pt",
                            onProgress = { progress ->
                                _analysisState.update { state -> state.copy(progress = progress) }
                            },
                        )
                    usedModelId = installedActiveModel.id
                } catch (_: AsrUnavailableException) {
                    transcript = null
                    usedModelId = null
                } catch (_: ModelVerificationException) {
                    transcript = null
                    usedModelId = null
                } finally {
                    activeRecognizer = null
                }
            }

            analyzeAndCommitSession(
                result = result,
                prefs = prefs,
                audioAsset = audioAsset,
                transcript = transcript,
                usedModelId = usedModelId,
                sessionStatus = sessionStatus,
            )

            pcmBuffer.clear()
            clearCachedAudio(result.sessionId)
            _analysisState.value =
                AnalysisUiState(
                    phase = AnalysisPhase.Completed(result.sessionId),
                    isRunning = false,
                    progress = 1f,
                    activeStage = ProcessingStage.TRANSCRIBING,
                    statusMessage = "Análise concluída",
                    lastReportSessionId = result.sessionId,
                    errorMessage = null,
                )
            result.sessionId
        }

    /**
     * Salva nova revisão editada pelo usuário e recalcula métricas (AC07).
     *
     * Condição 1 da Auditoria: preserva `isNoisy` e `qualityState` da sessão original
     * para que uma sessão `NOISY` nunca vire `SILENT` ao recalcular!
     */
    suspend fun saveRevision(
        sessionId: String,
        editedText: String,
        updatedFillers: List<FillerEvent>,
    ): Unit =
        withContext(ioDispatcher) {
            val detail = sessionRepository.observe(sessionId).first() ?: return@withContext
            // Uma revisão vazia viraria "transcrição com 0 palavra" em sessão que nunca teve texto
            if (editedText.isBlank() && detail.latestTranscript == null) return@withContext
            val rmsMetric = detail.metrics.firstOrNull { it.key == MetricKey.RMS_DBFS }
            val clippingMetric = detail.metrics.firstOrNull { it.key == MetricKey.CLIPPING_RATIO }

            val preservedQualityState = detail.session.qualityState
            val preservedIsNoisy = preservedQualityState == QualityState.NOISY
            val preservedIsSilent = preservedQualityState == QualityState.SILENT

            val audioQuality =
                AudioQualityMetrics(
                    rmsDbfs = rmsMetric?.value,
                    clippingRatio = clippingMetric?.value ?: 0.0,
                    droppedFrames = 0,
                    isSilent = preservedIsSilent,
                    isNoisy = preservedIsNoisy,
                    qualityState = preservedQualityState,
                )

            val editedTranscript =
                Transcript(
                    rawText = editedText,
                    words = emptyList(),
                    language = "pt",
                    modelId = detail.session.modelId.orEmpty(),
                    origin = TranscriptOrigin.USER_EDITED,
                )

            fun analyzeWith(fillers: List<FillerEvent>?) =
                metricsEngine.analyze(
                    AnalysisInput(
                        sessionId = sessionId,
                        durationActiveMs = detail.session.durationActiveMs,
                        speechIntervals = detail.speechIntervals,
                        captureSegments = detail.segments,
                        transcript = editedTranscript,
                        existingFillers = fillers,
                        audioQuality = audioQuality,
                    ),
                )
            // Sempre detecta de novo: a lista da tela só cobre o texto anterior, e uma lista vazia
            // seria lida pelo motor como "revisado, nenhuma muleta".
            val detected = analyzeWith(null)
            val merged = FillerReconciler.reconcile(detail.latestTranscript, editedText, updatedFillers, detected.fillers)
            val recalculated =
                if (merged.any { it.isUserDecision }) analyzeWith(merged) else detected.copy(fillers = merged)
            // Sessões NOISY são persistidas com speechIntervals vazio pelo motor; preservar NOISY
            // impede que o recálculo degrade a sessão para SILENT.
            val finalRecalculated =
                if (preservedIsNoisy) {
                    recalculated.copy(
                        qualityState = QualityState.NOISY,
                        speechMs = 0L,
                    )
                } else {
                    recalculated
                }
            val tip = coach.suggest(report = finalRecalculated, goal = findGoal(detail.session.goalId))
            sessionRepository.updateTranscriptRevision(
                sessionId = sessionId,
                editedText = editedText,
                fillers = finalRecalculated.fillers,
                recalculatedReport = finalRecalculated.copy(tip = tip?.copy(createdAtUtcMs = clock.millis())),
            )
        }

    suspend fun saveIncompleteSession(result: SessionCaptureResult): String =
        withContext(ioDispatcher) {
            val prefs = preferencesRepository.observe().first()
            val audioAsset = persistAudioIfAvailable(result)
            analyzeAndCommitSession(
                result = result,
                prefs = prefs,
                audioAsset = audioAsset,
                transcript = null,
                usedModelId = null,
                sessionStatus = SessionStatus.INTERRUPTED,
            )
            clearCachedAudio(result.sessionId)
            result.sessionId
        }

    private suspend fun analyzeAndCommitSession(
        result: SessionCaptureResult,
        prefs: UserPreferences,
        audioAsset: AudioAsset?,
        transcript: Transcript?,
        usedModelId: String?,
        sessionStatus: SessionStatus,
    ) {
        val isAcousticOnly = transcript == null
        val report =
            metricsEngine.analyze(
                AnalysisInput(
                    sessionId = result.sessionId,
                    durationActiveMs = result.durationActiveMs,
                    speechIntervals = result.speechIntervals,
                    captureSegments = result.segments,
                    transcript = transcript,
                    audioQuality = result.audioQuality,
                ),
            )
        val tip = coach.suggest(report = report, goal = findGoal(result.goalId))
        val nowMs = clock.millis()

        val shouldPersistTranscript = transcript != null && prefs.saveTranscriptByDefault
        val transcriptRevision =
            if (shouldPersistTranscript) {
                val revisionId = idFactory()
                TranscriptRevision(
                    id = revisionId,
                    sessionId = result.sessionId,
                    revision = 1,
                    origin = transcript!!.origin,
                    rawText = transcript.rawText,
                    modelId = usedModelId,
                    createdAtUtcMs = nowMs,
                    words = transcript.words,
                )
            } else {
                null
            }

        // Nunca passa fillers órfãos ao commit quando a transcrição não é persistida.
        val normalizedFillers =
            if (transcriptRevision != null) {
                report.fillers.map { it.copy(transcriptId = transcriptRevision.id) }
            } else {
                emptyList()
            }

        val finalReport =
            report.copy(
                fillers = normalizedFillers,
                tip = tip?.copy(createdAtUtcMs = nowMs),
            )

        val retentionUntilUtcMs = RetentionCalculator.retentionUntilUtcMs(prefs.retentionPolicy, nowMs)
        val session =
            Session(
                id = result.sessionId,
                createdAtUtcMs = nowMs,
                mode = SessionMode.FREE_SPEECH,
                topic = result.topic,
                goalId = result.goalId,
                durationActiveMs = result.durationActiveMs,
                speechMs = finalReport.speechMs,
                status = sessionStatus,
                language = "pt-BR",
                modelId = usedModelId,
                metricsVersion = finalReport.metricsVersion,
                qualityState = finalReport.qualityState,
                audioId = audioAsset?.id,
                revision = 1,
                retentionUntilUtcMs = retentionUntilUtcMs,
                isAcousticOnly = isAcousticOnly,
            )

        sessionRepository.commit(
            session = session,
            report = finalReport,
            transcript = transcriptRevision,
            segments = result.segments,
            audioAsset = audioAsset,
        )
    }

    private suspend fun findGoal(goalId: String?): TrainingGoal? = goalId?.let { goalRepository.get(it) }

    private fun persistAudioIfAvailable(result: SessionCaptureResult): AudioAsset? {
        synchronized(cachedAudioLock) {
            if (cachedAudioSessionId == result.sessionId && cachedAudioAsset != null) {
                return cachedAudioAsset
            }
        }
        val store = audioStore ?: return null
        val snapshot = pcmBuffer.drain()
        if (snapshot.totalSamples <= 0L) return null

        val relPath = store.newRelativePath()
        val written =
            runCatching {
                store.write(relPath) { sink ->
                    snapshot.chunks.forEach { chunk ->
                        sink.append(chunk)
                    }
                }
            }.getOrNull() ?: return null

        val asset =
            AudioAsset(
                id = idFactory(),
                privateRelativePath = relPath,
                codec = "PCM_S16LE",
                sampleRate = snapshot.sampleRate,
                channels = 1,
                numSamples = written.numSamples,
                encrypted = true,
                sizeBytes = written.sizeBytes,
                sha256 = null,
                status = "READY",
            )
        synchronized(cachedAudioLock) {
            cachedAudioSessionId = result.sessionId
            cachedAudioAsset = asset
        }
        return asset
    }
}
