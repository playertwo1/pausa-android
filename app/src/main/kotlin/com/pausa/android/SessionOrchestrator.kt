package com.pausa.android

import com.pausa.android.core.asr.AsrUnavailableException
import com.pausa.android.core.asr.ModelVerificationException
import com.pausa.android.core.audio.SessionCaptureResult
import com.pausa.android.core.audio.SessionController
import com.pausa.android.core.domain.model.AnalysisInput
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.port.AudioPlayer
import com.pausa.android.core.domain.port.Coach
import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.domain.port.MetricsEngine
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import com.pausa.android.core.domain.port.SessionExporter
import com.pausa.android.core.domain.port.SessionRepository
import com.pausa.android.core.domain.port.SpeechRecognizer
import com.pausa.android.core.metrics.FillerReconciler
import com.pausa.android.core.metrics.isUserDecision
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.repository.RetentionCalculator
import com.pausa.android.core.storage.repository.RoomSessionRepository
import com.pausa.android.feature.report.PlaybackWindow
import com.pausa.android.feature.report.ProcessingStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.util.UUID

sealed interface AnalysisPhase {
    data object Idle : AnalysisPhase
    data object Running : AnalysisPhase
    data class Completed(val sessionId: String) : AnalysisPhase
    data class Failed(
        val failedStage: ProcessingStage,
        val errorMessage: String,
        val isAcousticFallbackFailure: Boolean = false,
    ) : AnalysisPhase
}

data class AnalysisUiState(
    val phase: AnalysisPhase = AnalysisPhase.Idle,
    val isRunning: Boolean = phase is AnalysisPhase.Running,
    val progress: Float? = null,
    val activeStage: ProcessingStage = ProcessingStage.AUDIO_CAPTURED,
    val statusMessage: String = ProcessingStage.AUDIO_CAPTURED.label,
    val lastReportSessionId: String? = (phase as? AnalysisPhase.Completed)?.sessionId,
    val errorMessage: String? = (phase as? AnalysisPhase.Failed)?.errorMessage,
)

data class PrivacyExportState(
    val includeTranscript: Boolean = false,
    val exportPreviewJson: String? = null,
    val isGeneratingPreview: Boolean = false,
    val isDeletingAll: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

/**
 * Orquestrador único do fluxo S01→S14 (SPEC §3.1, §3.3, AC01–AC12).
 *
 * Responsabilidades:
 * - Limite automático de duração durante `RECORDING`.
 * - Interrupção imediata ao ir para background (`ON_STOP`) — nunca grava em segundo plano (AC04).
 * - Pulo explícito do ASR em sessões `SILENT` ou `NOISY` (Condição 2 da auditoria, AC06).
 * - Fallback transparente para análise acústica se ASR estiver indisponível (AC01/AC12).
 * - Preservação de `isNoisy` e `qualityState` no recálculo de revisão (Condição 1 da auditoria, AC07).
 * - Respeito a `saveTranscriptByDefault` (sem fillers órfãos no `commit`).
 * - Prévia e exportação JSON v1 com `includeTranscript = false` por padrão (AC09).
 */
class SessionOrchestrator(
    private val scope: CoroutineScope,
    private val sessionController: SessionController,
    private val sessionRepository: SessionRepository,
    private val goalRepository: GoalRepository,
    private val preferencesRepository: PreferencesRepository,
    private val modelRepository: ModelRepository,
    private val metricsEngine: MetricsEngine,
    private val coach: Coach,
    private val sessionExporter: SessionExporter,
    private val pcmBuffer: PcmCaptureBuffer = PcmCaptureBuffer(),
    private val audioStore: EncryptedPcmFileStore? = null,
    private val audioPlayer: AudioPlayer? = null,
    private val speechRecognizerFactory: (modelId: String, speechIntervals: List<Interval>) -> SpeechRecognizer =
        { _, _ -> error("SpeechRecognizer factory não configurada") },
    private val clock: Clock = Clock.systemUTC(),
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val deleteAudio: suspend (String) -> Unit = { sessionId ->
        if (sessionRepository is RoomSessionRepository) {
            sessionRepository.deleteAudio(sessionId)
        }
    },
    private val awaitStartupMaintenance: suspend () -> Unit = {},
    private val onSessionAnalyzed: (String) -> Unit = {},
    private val onSessionInterrupted: () -> Unit = {},
) {
    private val _analysisState = MutableStateFlow(AnalysisUiState())
    val analysisState: StateFlow<AnalysisUiState> = _analysisState.asStateFlow()

    private val _privacyExportState = MutableStateFlow(PrivacyExportState())
    val privacyExportState: StateFlow<PrivacyExportState> = _privacyExportState.asStateFlow()

    private val _currentTopic = MutableStateFlow("")
    val currentTopic: StateFlow<String> = _currentTopic.asStateFlow()

    @Volatile
    private var autoStopTriggeredForSessionId: String? = null

    /** Última troca de meta enfileirada. Iniciar uma sessão espera por ela. */
    private var goalChange: Job? = null

    @Volatile
    private var activeAnalysisJob: Job? = null

    @Volatile
    private var activeRecognizer: SpeechRecognizer? = null

    @Volatile
    private var activeTickerJob: Job? = null

    @Volatile
    private var lastAttemptSessionStatus: SessionStatus = SessionStatus.SAVED

    @Volatile
    private var pendingStartJob: Job? = null

    init {
        observeControllerForLifecycle()
    }

    private fun observeControllerForLifecycle() {
        scope.launch {
            sessionController.snapshot.collect { snap ->
                when (snap.state) {
                    SessionState.RECORDING -> {
                        startDurationTickerIfNeeded()
                        val limitMs = snap.durationLimitSec.toLong() * 1_000L
                        if (limitMs > 0L &&
                            snap.durationActiveMs >= limitMs &&
                            snap.sessionId != null &&
                            autoStopTriggeredForSessionId != snap.sessionId
                        ) {
                            autoStopTriggeredForSessionId = snap.sessionId
                            stopAndAnalyze()
                        }
                    }

                    SessionState.RECOVER_OR_DISCARD -> {
                        stopDurationTicker()
                        if (_analysisState.value.phase !is AnalysisPhase.Failed) {
                            onSessionInterrupted()
                        }
                    }

                    else -> stopDurationTicker()
                }
            }
        }
    }

    private fun startDurationTickerIfNeeded() {
        if (activeTickerJob?.isActive == true) return
        activeTickerJob = scope.launch {
            while (sessionController.snapshot.value.state == SessionState.RECORDING) {
                val activeMs = sessionController.refreshActiveDuration()
                val snap = sessionController.snapshot.value
                val limitMs = snap.durationLimitSec.toLong() * 1_000L
                if (limitMs > 0L &&
                    activeMs >= limitMs &&
                    snap.sessionId != null &&
                    autoStopTriggeredForSessionId != snap.sessionId
                ) {
                    autoStopTriggeredForSessionId = snap.sessionId
                    stopAndAnalyze()
                    break
                }
                delay(DURATION_TICK_MS)
            }
        }
    }

    private fun stopDurationTicker() {
        activeTickerJob?.cancel()
        activeTickerJob = null
    }

    fun setCurrentTopic(topic: String) {
        _currentTopic.value = topic
    }

    fun startSession(
        durationSec: Int,
        bpm: Int,
        metronomeEnabled: Boolean,
        topic: String? = _currentTopic.value.takeIf { it.isNotBlank() },
    ) {
        pendingStartJob?.cancel()
        val pendingGoalChange = goalChange
        lateinit var startJob: Job
        startJob = scope.launch(start = CoroutineStart.LAZY) {
            try {
                awaitStartupMaintenance()
                pendingGoalChange?.join()
                val goalId = goalRepository.observeActive(SessionMode.FREE_SPEECH).first()?.id
                val currentState = sessionController.snapshot.value.state
                if (currentState != SessionState.IDLE &&
                    currentState != SessionState.SAVED &&
                    currentState != SessionState.DISCARDED
                ) {
                    return@launch
                }
                pcmBuffer.clear()
                autoStopTriggeredForSessionId = null
                _analysisState.value = AnalysisUiState()
                sessionController.startCountdown(
                    durationLimitSec = durationSec,
                    bpm = bpm,
                    metronomeEnabled = metronomeEnabled,
                    topic = topic,
                    goalId = goalId,
                )
            } finally {
                if (pendingStartJob === startJob) {
                    pendingStartJob = null
                }
            }
        }
        pendingStartJob = startJob
        startJob.start()
    }

    fun cancelCountdown() {
        val startJob = pendingStartJob
        pendingStartJob = null
        startJob?.cancel()
        scope.launch {
            startJob?.join()
            sessionController.cancelCountdown()
            pcmBuffer.clear()
        }
    }

    fun pauseSession() {
        scope.launch {
            sessionController.pauseManual()
        }
    }

    fun resumeSession() {
        scope.launch {
            sessionController.resume()
        }
    }

    /**
     * Chamado no `ON_STOP` da `MainActivity`. Nunca mantém microfone aberto em background (AC04).
     */
    fun onAppBackgrounded() {
        val startJob = pendingStartJob
        pendingStartJob = null
        startJob?.cancel()
        val state = sessionController.snapshot.value.state
        if (state == SessionState.PREPARING ||
            state == SessionState.COUNTDOWN ||
            state == SessionState.RECORDING ||
            state == SessionState.USER_PAUSED
        ) {
            scope.launch {
                startJob?.join()
                sessionController.interrupt(BACKGROUND_INTERRUPTION_REASON)
            }
        }
        scope.launch {
            audioPlayer?.stop()
        }
    }

    fun stopAndAnalyze() {
        if (activeAnalysisJob?.isActive == true) return
        lastAttemptSessionStatus = SessionStatus.SAVED
        activeAnalysisJob = scope.launch {
            try {
                val state = sessionController.snapshot.value.state
                if (state != SessionState.RECORDING && state != SessionState.USER_PAUSED) return@launch
                val result = sessionController.stopAndFinalize()
                sessionController.markAnalyzing()
                val sessionId = analyzeCapture(result, forceAcousticOnly = false)
                sessionController.markReview()
                onSessionAnalyzed(sessionId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                markAnalysisFailed(
                    isAcousticFallback = false,
                    isPartial = false,
                )
            }
        }
    }

    fun analyzePartialInterrupted() {
        if (activeAnalysisJob?.isActive == true) return
        lastAttemptSessionStatus = SessionStatus.INTERRUPTED
        activeAnalysisJob = scope.launch {
            try {
                val pending = sessionController.getPendingCaptureResult() ?: run {
                    _analysisState.value = AnalysisUiState()
                    sessionController.resetToIdle()
                    return@launch
                }
                if (sessionController.snapshot.value.state == SessionState.RECOVER_OR_DISCARD) {
                    sessionController.markAnalyzing()
                }
                val sessionId = analyzeCapture(
                    result = pending,
                    forceAcousticOnly = false,
                    sessionStatus = SessionStatus.INTERRUPTED,
                )
                sessionController.markReview()
                onSessionAnalyzed(sessionId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                markAnalysisFailed(
                    isAcousticFallback = false,
                    isPartial = true,
                )
            }
        }
    }

    fun retryAnalysis() {
        if (activeAnalysisJob?.isActive == true) return
        activeAnalysisJob = scope.launch {
            try {
                val pending = sessionController.getPendingCaptureResult() ?: run {
                    _analysisState.value = AnalysisUiState()
                    runCatching { sessionController.resetToIdle() }
                    return@launch
                }
                val state = sessionController.snapshot.value.state
                if (state == SessionState.RECOVER_OR_DISCARD || state == SessionState.FINALIZING) {
                    sessionController.markAnalyzing()
                }
                val sessionId = analyzeCapture(
                    result = pending,
                    forceAcousticOnly = false,
                    sessionStatus = lastAttemptSessionStatus,
                )
                if (sessionController.snapshot.value.state == SessionState.ANALYZING) {
                    sessionController.markReview()
                }
                onSessionAnalyzed(sessionId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                markAnalysisFailed(
                    isAcousticFallback = false,
                    isPartial = lastAttemptSessionStatus == SessionStatus.INTERRUPTED,
                )
            }
        }
    }

    fun switchToAcousticOnlyDuringAnalysis() {
        activeRecognizer?.cancel()
        val pending = sessionController.getPendingCaptureResult() ?: run {
            scope.launch {
                _analysisState.value = AnalysisUiState()
                runCatching { sessionController.resetToIdle() }
            }
            return
        }
        val previousJob = activeAnalysisJob
        previousJob?.cancel()
        activeAnalysisJob = scope.launch {
            try {
                previousJob?.join()
                val state = sessionController.snapshot.value.state
                if (state == SessionState.RECOVER_OR_DISCARD || state == SessionState.FINALIZING) {
                    sessionController.markAnalyzing()
                }
                val sessionId = analyzeCapture(
                    result = pending,
                    forceAcousticOnly = true,
                    sessionStatus = lastAttemptSessionStatus,
                )
                if (sessionController.snapshot.value.state == SessionState.ANALYZING) {
                    sessionController.markReview()
                }
                onSessionAnalyzed(sessionId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                markAnalysisFailed(
                    isAcousticFallback = true,
                    isPartial = lastAttemptSessionStatus == SessionStatus.INTERRUPTED,
                )
            }
        }
    }

    private suspend fun markAnalysisFailed(
        isAcousticFallback: Boolean,
        isPartial: Boolean,
    ) {
        val failedStage = _analysisState.value.activeStage
        val safeMessage = when {
            isAcousticFallback ->
                "Não foi possível concluir a análise acústica local. Tente novamente ou mantenha a sessão incompleta."
            isPartial ->
                "Não foi possível analisar o trecho gravado. Você pode tentar novamente ou usar somente métricas acústicas."
            else ->
                "O modelo local encontrou uma falha. Você pode tentar novamente ou gerar o relatório apenas com métricas acústicas."
        }
        _analysisState.update {
            it.copy(
                phase = AnalysisPhase.Failed(
                    failedStage = failedStage,
                    errorMessage = safeMessage,
                    isAcousticFallbackFailure = isAcousticFallback,
                ),
                isRunning = false,
                progress = null,
                errorMessage = safeMessage,
            )
        }
        runCatching {
            sessionController.markFailed(safeMessage)
        }
    }

    fun discardCurrentSession() {
        val startJob = pendingStartJob
        pendingStartJob = null
        startJob?.cancel()
        activeRecognizer?.cancel()
        val jobToCancel = activeAnalysisJob
        activeAnalysisJob = null
        jobToCancel?.cancel()
        scope.launch {
            startJob?.join()
            jobToCancel?.join()
            val state = sessionController.snapshot.value.state
            when (state) {
                SessionState.ANALYZING, SessionState.FINALIZING -> {
                    sessionController.markFailed("Análise cancelada pelo usuário")
                    sessionController.markDiscarded()
                    sessionController.resetToIdle()
                }
                SessionState.REVIEW, SessionState.RECOVER_OR_DISCARD -> {
                    sessionController.markDiscarded()
                    sessionController.resetToIdle()
                }
                SessionState.PREPARING, SessionState.COUNTDOWN -> {
                    sessionController.cancelCountdown()
                }
                SessionState.RECORDING, SessionState.USER_PAUSED -> {
                    sessionController.interrupt("Sessão descartada pelo usuário")
                    if (sessionController.snapshot.value.state == SessionState.RECOVER_OR_DISCARD) {
                        sessionController.markDiscarded()
                        sessionController.resetToIdle()
                    }
                }
                else -> runCatching { sessionController.resetToIdle() }
            }
            pcmBuffer.clear()
            _analysisState.value = AnalysisUiState(
                phase = AnalysisPhase.Idle,
                isRunning = false,
                progress = null,
                statusMessage = "Sessão descartada",
                lastReportSessionId = null,
                errorMessage = null,
            )
        }
    }

    /**
     * Cancela a análise em andamento em S07, salva a sessão explicitamente como
     * [SessionStatus.INTERRUPTED] apenas com métricas acústicas disponíveis (sem
     * métricas textuais zeradas) e libera o controlador para uma nova sessão.
     */
    fun keepIncompleteDuringAnalysis() {
        activeRecognizer?.cancel()
        val jobToCancel = activeAnalysisJob
        activeAnalysisJob = null
        jobToCancel?.cancel()
        scope.launch {
            jobToCancel?.join()
            val pending = sessionController.getPendingCaptureResult()
            if (pending != null) {
                runCatching {
                    saveIncompleteSession(pending)
                }
            }
            val state = sessionController.snapshot.value.state
            when (state) {
                SessionState.ANALYZING, SessionState.FINALIZING -> {
                    sessionController.markFailed("Análise cancelada pelo usuário")
                    sessionController.resetToIdle()
                }
                SessionState.REVIEW -> {
                    sessionController.markSaved()
                    sessionController.resetToIdle()
                }
                SessionState.RECOVER_OR_DISCARD -> {
                    sessionController.resetToIdle()
                }
                else -> runCatching { sessionController.resetToIdle() }
            }
            pcmBuffer.clear()
            _analysisState.value = AnalysisUiState(
                phase = AnalysisPhase.Idle,
                isRunning = false,
                progress = null,
                statusMessage = "Sessão salva como incompleta",
                lastReportSessionId = null,
                errorMessage = null,
            )
        }
    }

    /**
     * Conclui a revisão ao sair de S08/S09 para Hoje/Histórico/Repetir.
     * Fecha `REVIEW -> SAVED -> IDLE` e, quando a política é
     * [RetentionPolicy.DELETE_AFTER_REVIEW], remove o áudio imediatamente (ADR-004, SPEC §9).
     */
    suspend fun finishReview(sessionId: String) {
        val state = sessionController.snapshot.value.state
        if (state == SessionState.REVIEW) {
            sessionController.markSaved()
        }
        if (sessionController.snapshot.value.state != SessionState.IDLE) {
            runCatching { sessionController.resetToIdle() }
        }
        val prefs = preferencesRepository.observe().first()
        if (prefs.retentionPolicy == RetentionPolicy.DELETE_AFTER_REVIEW) {
            withContext(ioDispatcher) {
                runCatching { deleteAudio(sessionId) }
            }
        }
    }

    fun resetSessionStateToIdle() {
        scope.launch {
            val state = sessionController.snapshot.value.state
            if (state == SessionState.REVIEW) {
                sessionController.markSaved()
            }
            if (sessionController.snapshot.value.state != SessionState.IDLE) {
                runCatching { sessionController.resetToIdle() }
            }
        }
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
    ): String = withContext(ioDispatcher) {
        _analysisState.value = AnalysisUiState(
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
        val installedActiveModel = prefs.activeModelId?.let { activeId ->
            manifests.firstOrNull { it.id == activeId && it.installState == ModelInstallState.INSTALLED }
        }

        val audioAsset = persistAudioIfAvailable(result)
        val audioHandle = audioAsset?.let {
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
        val shouldSkipAsr = forceAcousticOnly ||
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
                transcript = recognizer.transcribe(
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

        val isAcousticOnly = transcript == null
        val report = metricsEngine.analyze(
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
        val transcriptRevision = if (shouldPersistTranscript) {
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
        val normalizedFillers = if (transcriptRevision != null) {
            report.fillers.map { it.copy(transcriptId = transcriptRevision.id) }
        } else {
            emptyList()
        }

        val finalReport = report.copy(
            fillers = normalizedFillers,
            tip = tip?.copy(createdAtUtcMs = nowMs),
        )

        val retentionUntilUtcMs = RetentionCalculator.retentionUntilUtcMs(prefs.retentionPolicy, nowMs)
        val session = Session(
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

        pcmBuffer.clear()
        _analysisState.value = AnalysisUiState(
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
    ): Unit = withContext(ioDispatcher) {
        val detail = sessionRepository.observe(sessionId).first() ?: return@withContext
        // Uma revisão vazia viraria "transcrição com 0 palavra" em sessão que nunca teve texto
        if (editedText.isBlank() && detail.latestTranscript == null) return@withContext
        val rmsMetric = detail.metrics.firstOrNull { it.key == MetricKey.RMS_DBFS }
        val clippingMetric = detail.metrics.firstOrNull { it.key == MetricKey.CLIPPING_RATIO }

        val preservedQualityState = detail.session.qualityState
        val preservedIsNoisy = preservedQualityState == QualityState.NOISY
        val preservedIsSilent = preservedQualityState == QualityState.SILENT

        val audioQuality = AudioQualityMetrics(
            rmsDbfs = rmsMetric?.value,
            clippingRatio = clippingMetric?.value ?: 0.0,
            droppedFrames = 0,
            isSilent = preservedIsSilent,
            isNoisy = preservedIsNoisy,
            qualityState = preservedQualityState,
        )

        val editedTranscript = Transcript(
            rawText = editedText,
            words = emptyList(),
            language = "pt",
            modelId = detail.session.modelId.orEmpty(),
            origin = TranscriptOrigin.USER_EDITED,
        )

        fun analyzeWith(fillers: List<FillerEvent>?) = metricsEngine.analyze(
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
        val finalRecalculated = if (preservedIsNoisy) {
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

    fun togglePlayRange(detail: SessionDetail, window: PlaybackWindow) {
        val player = audioPlayer ?: return
        val asset = detail.audioAsset ?: return
        scope.launch {
            if (player.isPlaying.value) {
                player.pause()
            } else {
                val handle = AudioHandle(
                    assetId = asset.id,
                    path = asset.privateRelativePath,
                    sampleRate = asset.sampleRate,
                    channels = asset.channels,
                    numSamples = asset.numSamples,
                    encrypted = asset.encrypted,
                )
                player.playRange(handle, window.startMs, window.endMs)
            }
        }
    }

    fun stopPlayback() {
        scope.launch {
            audioPlayer?.stop()
        }
    }

    // ---- Privacidade e Exportação JSON v1 (AC08, AC09) ----

    fun toggleIncludeTranscript(include: Boolean) {
        _privacyExportState.update {
            it.copy(
                includeTranscript = include,
                exportPreviewJson = null, // invalida prévia anterior quando a flag muda
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    suspend fun generateExportPreview(includeTranscript: Boolean = _privacyExportState.value.includeTranscript): String? =
        withContext(ioDispatcher) {
            _privacyExportState.update {
                it.copy(isGeneratingPreview = true, errorMessage = null, statusMessage = null)
            }
            try {
                val latest = sessionRepository.observeAll().first()
                    .maxByOrNull { it.createdAtUtcMs }
                    ?: run {
                        _privacyExportState.update {
                            it.copy(
                                isGeneratingPreview = false,
                                exportPreviewJson = null,
                                errorMessage = "Nenhuma sessão disponível para exportar.",
                            )
                        }
                        return@withContext null
                    }
                val detail = sessionRepository.observe(latest.id).first() ?: run {
                    _privacyExportState.update {
                        it.copy(
                            isGeneratingPreview = false,
                            exportPreviewJson = null,
                            errorMessage = "Não foi possível carregar os dados da sessão.",
                        )
                    }
                    return@withContext null
                }
                val json = sessionExporter.exportSummaryJson(detail, includeTranscript = includeTranscript)
                _privacyExportState.update {
                    it.copy(
                        includeTranscript = includeTranscript,
                        exportPreviewJson = json,
                        isGeneratingPreview = false,
                        errorMessage = null,
                    )
                }
                json
            } catch (t: Throwable) {
                _privacyExportState.update {
                    it.copy(
                        isGeneratingPreview = false,
                        errorMessage = t.message ?: "Não foi possível gerar a prévia JSON.",
                    )
                }
                null
            }
        }

    suspend fun authorizeExport(includeTranscript: Boolean = _privacyExportState.value.includeTranscript): String? {
        val current = _privacyExportState.value
        val json = if (current.includeTranscript == includeTranscript && !current.exportPreviewJson.isNullOrBlank()) {
            current.exportPreviewJson
        } else {
            generateExportPreview(includeTranscript)
        }
        if (!json.isNullOrBlank()) {
            _privacyExportState.update {
                it.copy(statusMessage = "Resumo JSON pronto para compartilhamento.")
            }
        }
        return json
    }

    fun deleteSession(sessionId: String) {
        scope.launch(ioDispatcher) {
            runCatching { sessionRepository.delete(sessionId) }
        }
    }

    fun deleteAllSessions() {
        scope.launch(ioDispatcher) {
            _privacyExportState.update { it.copy(isDeletingAll = true, errorMessage = null, statusMessage = null) }
            try {
                sessionRepository.deleteAll()
                goalRepository.deleteAll()
                _privacyExportState.update {
                    it.copy(
                        isDeletingAll = false,
                        exportPreviewJson = null,
                        statusMessage = "Sessões e metas locais foram removidas.",
                    )
                }
            } catch (t: Throwable) {
                _privacyExportState.update {
                    it.copy(
                        isDeletingAll = false,
                        errorMessage = t.message ?: "Não foi possível concluir a exclusão agora.",
                    )
                }
            }
        }
    }

    // ---- Meta de treino (ADR-006) ----

    /** Ativa a meta escolhida em S03/S04. `null` treina sem meta. */
    fun selectGoal(preset: GoalPreset?) {
        enqueueGoalChange {
            if (preset == null) {
                goalRepository.clearActive(SessionMode.FREE_SPEECH)
            } else {
                val prefs = preferencesRepository.observe().first()
                goalRepository.activate(
                    preset.toGoal(
                        id = idFactory(),
                        createdAtUtcMs = clock.millis(),
                        wpmMin = prefs.targetWpmMin,
                        wpmMax = prefs.targetWpmMax,
                    ),
                )
            }
        }
    }

    /**
     * Prepara S04 para repetir [session] com o mesmo tema e a mesma meta (SPEC §2.1, passo 6).
     * Se a sessão não tinha meta, a escolha atual do usuário é mantida (ADR-006).
     */
    suspend fun prepareRepeat(session: Session) {
        setCurrentTopic(session.topic.orEmpty())
        enqueueGoalChange { findGoal(session.goalId)?.let { goalRepository.activate(it) } }.join()
    }

    /** Aplica as trocas de meta na ordem dos toques. Chamado somente na thread principal. */
    private fun enqueueGoalChange(change: suspend () -> Unit): Job {
        val previous = goalChange
        return scope.launch(ioDispatcher) {
            previous?.join()
            change()
        }.also { goalChange = it }
    }

    private suspend fun findGoal(goalId: String?): TrainingGoal? = goalId?.let { goalRepository.get(it) }

    // ---- Preferências e modelos ----

    fun completeOnboarding() {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(onboardingCompleted = true) }
        }
    }

    fun updateDuration(durationSec: Int) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(defaultDurationSec = durationSec) }
        }
    }

    fun updateMetronome(bpm: Int, enabled: Boolean, reduceMotion: Boolean) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update {
                it.copy(
                    metronomeBpm = bpm,
                    metronomeEnabled = enabled,
                    reduceMotion = reduceMotion,
                )
            }
        }
    }

    fun toggleReduceMotion(enabled: Boolean) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(reduceMotion = enabled) }
        }
    }

    fun updateRetentionPolicy(policy: RetentionPolicy) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(retentionPolicy = policy) }
        }
    }

    fun toggleSaveTranscriptByDefault(enabled: Boolean) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(saveTranscriptByDefault = enabled) }
        }
    }

    fun removeModel(modelId: String) {
        scope.launch(ioDispatcher) {
            runCatching { modelRepository.removeModel(modelId) }
        }
    }

    private fun persistAudioIfAvailable(result: SessionCaptureResult): AudioAsset? {
        val store = audioStore ?: return null
        val snapshot = pcmBuffer.snapshot()
        if (snapshot.totalSamples <= 0L) return null

        val relPath = store.newRelativePath()
        val written = runCatching {
            store.write(relPath) { sink ->
                snapshot.chunks.forEach { chunk ->
                    sink.append(chunk)
                }
            }
        }.getOrNull() ?: return null

        return AudioAsset(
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
    }

    private suspend fun saveIncompleteSession(result: SessionCaptureResult): String =
        withContext(ioDispatcher) {
            val prefs = preferencesRepository.observe().first()
            val audioAsset = persistAudioIfAvailable(result)
            val report = metricsEngine.analyze(
                AnalysisInput(
                    sessionId = result.sessionId,
                    durationActiveMs = result.durationActiveMs,
                    speechIntervals = result.speechIntervals,
                    captureSegments = result.segments,
                    transcript = null,
                    audioQuality = result.audioQuality,
                ),
            )
            val nowMs = clock.millis()
            val tip = coach.suggest(report = report, goal = findGoal(result.goalId))
            val finalReport = report.copy(
                fillers = emptyList(),
                tip = tip?.copy(createdAtUtcMs = nowMs),
            )
            val retentionUntilUtcMs = RetentionCalculator.retentionUntilUtcMs(prefs.retentionPolicy, nowMs)
            val session = Session(
                id = result.sessionId,
                createdAtUtcMs = nowMs,
                mode = SessionMode.FREE_SPEECH,
                topic = result.topic,
                goalId = result.goalId,
                durationActiveMs = result.durationActiveMs,
                speechMs = finalReport.speechMs,
                status = SessionStatus.INTERRUPTED,
                language = "pt-BR",
                modelId = null,
                metricsVersion = finalReport.metricsVersion,
                qualityState = finalReport.qualityState,
                audioId = audioAsset?.id,
                revision = 1,
                retentionUntilUtcMs = retentionUntilUtcMs,
                isAcousticOnly = true,
            )
            sessionRepository.commit(
                session = session,
                report = finalReport,
                transcript = null,
                segments = result.segments,
                audioAsset = audioAsset,
            )
            result.sessionId
        }

    companion object {
        const val BACKGROUND_INTERRUPTION_REASON = "Sessão interrompida ao sair do aplicativo"
        private const val DURATION_TICK_MS = 250L
    }
}
