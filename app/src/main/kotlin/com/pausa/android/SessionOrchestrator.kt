package com.pausa.android

import com.pausa.android.core.audio.SessionCaptureResult
import com.pausa.android.core.audio.SessionController
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.port.AudioPlayer
import com.pausa.android.core.domain.port.Coach
import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.domain.port.MetricsEngine
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import com.pausa.android.core.domain.port.SessionExporter
import com.pausa.android.core.domain.port.SessionRepository
import com.pausa.android.core.domain.port.SpeechRecognizer
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.feature.report.PlaybackWindow
import com.pausa.android.feature.report.ProcessingStage
import com.pausa.android.feature.settings.ExportSessionOption
import com.pausa.android.feature.settings.ExportSummaryMetadata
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.time.Clock
import java.util.UUID

sealed interface AnalysisPhase {
    data object Idle : AnalysisPhase

    data object Running : AnalysisPhase

    data class Completed(
        val sessionId: String,
    ) : AnalysisPhase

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
    val availableSessions: List<ExportSessionOption> = emptyList(),
    val selectedSessionId: String? = null,
    val includeTranscript: Boolean = false,
    val exportSummaryMetadata: ExportSummaryMetadata? = null,
    val exportPreviewJson: String? = null,
    val isGeneratingPreview: Boolean = false,
    val isDeletingAll: Boolean = false,
    val exportStatusMessage: String? = null,
    val exportErrorMessage: String? = null,
    val deleteStatusMessage: String? = null,
    val deleteErrorMessage: String? = null,
) {
    val statusMessage: String? get() = deleteStatusMessage ?: exportStatusMessage
    val errorMessage: String? get() = deleteErrorMessage ?: exportErrorMessage
}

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
        sessionRepository.deleteAudio(sessionId)
    },
    private val awaitStartupMaintenance: suspend () -> Unit = {},
    private val onSessionAnalyzed: (String) -> Unit = {},
    private val onSessionInterrupted: () -> Unit = {},
) {
    private val analysisPipeline =
        SessionAnalysisPipeline(
            sessionRepository = sessionRepository,
            goalRepository = goalRepository,
            preferencesRepository = preferencesRepository,
            modelRepository = modelRepository,
            metricsEngine = metricsEngine,
            coach = coach,
            pcmBuffer = pcmBuffer,
            audioStore = audioStore,
            speechRecognizerFactory = speechRecognizerFactory,
            clock = clock,
            idFactory = idFactory,
            ioDispatcher = ioDispatcher,
        )

    private val playbackDelegate =
        SessionPlaybackDelegate(
            scope = scope,
            audioPlayer = audioPlayer,
        )

    private val privacyExportCoordinator =
        PrivacyExportCoordinator(
            scope = scope,
            sessionRepository = sessionRepository,
            goalRepository = goalRepository,
            sessionExporter = sessionExporter,
            ioDispatcher = ioDispatcher,
        )

    private val userPreferencesDelegate =
        UserPreferencesDelegate(
            scope = scope,
            preferencesRepository = preferencesRepository,
            modelRepository = modelRepository,
            ioDispatcher = ioDispatcher,
        )

    val analysisState: StateFlow<AnalysisUiState> = analysisPipeline.analysisState

    val privacyExportState: StateFlow<PrivacyExportState> = privacyExportCoordinator.privacyExportState

    val modelManagementState: StateFlow<ModelManagementState> = userPreferencesDelegate.modelManagementState

    private val _currentTopic = MutableStateFlow("")
    val currentTopic: StateFlow<String> = _currentTopic.asStateFlow()

    @Volatile
    private var autoStopTriggeredForSessionId: String? = null

    /** Última troca de meta enfileirada. Iniciar uma sessão espera por ela. */
    private var goalChange: Job? = null

    @Volatile
    private var activeAnalysisJob: Job? = null

    @Volatile
    private var activeTickerJob: Job? = null

    @Volatile
    private var lastAttemptSessionStatus: SessionStatus = SessionStatus.SAVED

    @Volatile
    private var pendingStartJob: Job? = null

    @Volatile
    private var pendingBackgroundJob: Job? = null

    init {
        observeControllerForLifecycle()
    }

    private fun observeControllerForLifecycle() {
        scope.launch {
            sessionController.snapshot.collect { snap ->
                when (snap.state) {
                    SessionState.RECORDING -> {
                        startDurationTickerIfNeeded()
                        triggerAutoStopIfLimitReached(
                            sessionId = snap.sessionId,
                            activeMs = snap.durationActiveMs,
                            durationLimitSec = snap.durationLimitSec,
                        )
                    }

                    SessionState.RECOVER_OR_DISCARD -> {
                        stopDurationTicker()
                        if (analysisState.value.phase !is AnalysisPhase.Failed) {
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
        activeTickerJob =
            scope.launch {
                while (sessionController.snapshot.value.state == SessionState.RECORDING) {
                    val activeMs = sessionController.refreshActiveDuration()
                    val snap = sessionController.snapshot.value
                    if (triggerAutoStopIfLimitReached(
                            sessionId = snap.sessionId,
                            activeMs = activeMs,
                            durationLimitSec = snap.durationLimitSec,
                        )
                    ) {
                        break
                    }
                    delay(DURATION_TICK_MS)
                }
            }
    }

    private fun triggerAutoStopIfLimitReached(
        sessionId: String?,
        activeMs: Long,
        durationLimitSec: Int,
    ): Boolean {
        val limitMs = durationLimitSec.toLong() * 1_000L
        if (limitMs > 0L &&
            activeMs >= limitMs &&
            sessionId != null &&
            autoStopTriggeredForSessionId != sessionId
        ) {
            autoStopTriggeredForSessionId = sessionId
            stopAndAnalyze()
            return true
        }
        return false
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
        val pendingBackground = pendingBackgroundJob
        lateinit var startJob: Job
        startJob =
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    awaitStartupMaintenance()
                    pendingGoalChange?.join()
                    pendingBackground?.join()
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
                    analysisPipeline.resetState()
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
        val previousBackgroundJob = pendingBackgroundJob
        lateinit var backgroundJob: Job
        backgroundJob =
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    previousBackgroundJob?.join()
                    startJob?.join()
                    val state = sessionController.snapshot.value.state
                    if (state == SessionState.PREPARING ||
                        state == SessionState.COUNTDOWN ||
                        state == SessionState.RECORDING ||
                        state == SessionState.USER_PAUSED
                    ) {
                        sessionController.interrupt(BACKGROUND_INTERRUPTION_REASON)
                    }
                } finally {
                    if (pendingBackgroundJob === backgroundJob) {
                        pendingBackgroundJob = null
                    }
                }
            }
        pendingBackgroundJob = backgroundJob
        backgroundJob.start()
        playbackDelegate.stopPlayback()
    }

    fun stopAndAnalyze() {
        if (activeAnalysisJob?.isActive == true) return
        lastAttemptSessionStatus = SessionStatus.SAVED
        activeAnalysisJob =
            scope.launch {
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
        activeAnalysisJob =
            scope.launch {
                try {
                    val pending =
                        sessionController.getPendingCaptureResult() ?: run {
                            analysisPipeline.resetState()
                            sessionController.resetToIdle()
                            return@launch
                        }
                    if (sessionController.snapshot.value.state == SessionState.RECOVER_OR_DISCARD) {
                        sessionController.markAnalyzing()
                    }
                    val sessionId =
                        analyzeCapture(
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
        activeAnalysisJob =
            scope.launch {
                try {
                    val pending =
                        sessionController.getPendingCaptureResult() ?: run {
                            analysisPipeline.resetState()
                            runCatching { sessionController.resetToIdle() }
                            return@launch
                        }
                    val state = sessionController.snapshot.value.state
                    if (state == SessionState.RECOVER_OR_DISCARD || state == SessionState.FINALIZING) {
                        sessionController.markAnalyzing()
                    }
                    val sessionId =
                        analyzeCapture(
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
        analysisPipeline.cancelActiveRecognizer()
        val pending =
            sessionController.getPendingCaptureResult() ?: run {
                scope.launch {
                    analysisPipeline.resetState()
                    runCatching { sessionController.resetToIdle() }
                }
                return
            }
        val previousJob = activeAnalysisJob
        previousJob?.cancel()
        activeAnalysisJob =
            scope.launch {
                try {
                    previousJob?.join()
                    val state = sessionController.snapshot.value.state
                    if (state == SessionState.RECOVER_OR_DISCARD || state == SessionState.FINALIZING) {
                        sessionController.markAnalyzing()
                    }
                    val sessionId =
                        analyzeCapture(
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
        val failedStage = analysisState.value.activeStage
        val safeMessage =
            when {
                isAcousticFallback ->
                    "Não foi possível concluir a análise acústica local. Tente novamente ou mantenha a sessão incompleta."
                isPartial ->
                    "Não foi possível analisar o trecho gravado. Você pode tentar novamente ou usar somente métricas acústicas."
                else ->
                    "O modelo local encontrou uma falha. Você pode tentar novamente ou gerar o relatório apenas com métricas acústicas."
            }
        analysisPipeline.markFailed(
            errorMessage = safeMessage,
            failedStage = failedStage,
            isAcousticFallbackFailure = isAcousticFallback,
        )
        runCatching {
            sessionController.markFailed(safeMessage)
        }
    }

    fun discardCurrentSession() {
        val startJob = pendingStartJob
        pendingStartJob = null
        startJob?.cancel()
        analysisPipeline.cancelActiveRecognizer()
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
            analysisPipeline.clearCachedAudio()
            analysisPipeline.markStopped("Sessão descartada")
        }
    }

    /**
     * Cancela a análise em andamento em S07, salva a sessão explicitamente como
     * [SessionStatus.INTERRUPTED] apenas com métricas acústicas disponíveis (sem
     * métricas textuais zeradas) e libera o controlador para uma nova sessão.
     */
    fun keepIncompleteDuringAnalysis() {
        analysisPipeline.cancelActiveRecognizer()
        val jobToCancel = activeAnalysisJob
        activeAnalysisJob = null
        jobToCancel?.cancel()
        scope.launch {
            jobToCancel?.join()
            val pending = sessionController.getPendingCaptureResult()
            if (pending != null) {
                runCatching {
                    analysisPipeline.saveIncompleteSession(pending)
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
            analysisPipeline.clearCachedAudio()
            analysisPipeline.markStopped("Sessão salva como incompleta")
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

    /**
     * Executa a análise completa (acústica + ASR opcional) e persiste a sessão atomicamente.
     */
    suspend fun analyzeCapture(
        result: SessionCaptureResult,
        forceAcousticOnly: Boolean = false,
        sessionStatus: SessionStatus = SessionStatus.SAVED,
    ): String =
        analysisPipeline.analyzeCapture(
            result = result,
            forceAcousticOnly = forceAcousticOnly,
            sessionStatus = sessionStatus,
        )

    /**
     * Salva nova revisão editada pelo usuário e recalcula métricas (AC07).
     */
    suspend fun saveRevision(
        sessionId: String,
        editedText: String,
        updatedFillers: List<FillerEvent>,
    ) = analysisPipeline.saveRevision(
        sessionId = sessionId,
        editedText = editedText,
        updatedFillers = updatedFillers,
    )

    fun togglePlayRange(
        detail: SessionDetail,
        window: PlaybackWindow,
    ) = playbackDelegate.togglePlayRange(detail, window)

    fun stopPlayback() = playbackDelegate.stopPlayback()

    // ---- Privacidade e Exportação JSON v1 (AC08, AC09) ----

    fun refreshExportSessions() = privacyExportCoordinator.refreshAvailableSessions()

    fun selectExportSession(sessionId: String) = privacyExportCoordinator.selectSession(sessionId)

    fun toggleIncludeTranscript(include: Boolean) = privacyExportCoordinator.toggleIncludeTranscript(include)

    fun dismissExportFeedback() = privacyExportCoordinator.dismissExportFeedback()

    fun dismissDeleteFeedback() = privacyExportCoordinator.dismissDeleteFeedback()

    fun clearPrivacyTransientMessages() = privacyExportCoordinator.clearTransientMessages()

    suspend fun generateExportPreview(
        includeTranscript: Boolean = privacyExportState.value.includeTranscript,
        sessionId: String? = privacyExportState.value.selectedSessionId,
    ): String? = privacyExportCoordinator.generateExportPreview(includeTranscript, sessionId)

    suspend fun authorizeExport(includeTranscript: Boolean = privacyExportState.value.includeTranscript): String? = privacyExportCoordinator.authorizeExport(includeTranscript)

    fun deleteSession(sessionId: String) = privacyExportCoordinator.deleteSession(sessionId)

    fun deleteAllSessions() = privacyExportCoordinator.deleteAllSessions()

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
        return scope
            .launch(ioDispatcher) {
                previous?.join()
                change()
            }.also { goalChange = it }
    }

    private suspend fun findGoal(goalId: String?): TrainingGoal? = goalId?.let { goalRepository.get(it) }

    // ---- Preferências e modelos ----

    fun completeOnboarding() = userPreferencesDelegate.completeOnboarding()

    fun updateDuration(durationSec: Int) = userPreferencesDelegate.updateDuration(durationSec)

    fun updateMetronome(
        bpm: Int,
        enabled: Boolean,
        reduceMotion: Boolean,
    ) = userPreferencesDelegate.updateMetronome(bpm, enabled, reduceMotion)

    fun toggleReduceMotion(enabled: Boolean) = userPreferencesDelegate.toggleReduceMotion(enabled)

    fun updateRetentionPolicy(policy: RetentionPolicy) = userPreferencesDelegate.updateRetentionPolicy(policy)

    fun toggleSaveTranscriptByDefault(enabled: Boolean) = userPreferencesDelegate.toggleSaveTranscriptByDefault(enabled)

    fun setActiveModel(modelId: String?) = userPreferencesDelegate.setActiveModel(modelId)

    fun startLocalModelImport(
        manifest: ModelManifest,
        openInputStream: () -> InputStream,
        expectedSizeBytes: Long? = null,
    ) = userPreferencesDelegate.startLocalModelImport(
        manifest = manifest,
        openInputStream = openInputStream,
        expectedSizeBytes = expectedSizeBytes,
    )

    fun cancelModelImport() = userPreferencesDelegate.cancelModelImport()

    suspend fun importLocalModel(
        manifest: ModelManifest,
        filePath: String,
    ): Result<ModelManifest> = userPreferencesDelegate.importLocalModel(manifest, filePath)

    fun reportModelError(message: String) = userPreferencesDelegate.reportModelError(message)

    fun dismissModelFeedback() = userPreferencesDelegate.dismissModelFeedback()

    fun removeModel(modelId: String) = userPreferencesDelegate.removeModel(modelId)

    companion object {
        const val BACKGROUND_INTERRUPTION_REASON = "Sessão interrompida ao sair do aplicativo"
        private const val DURATION_TICK_MS = 250L
    }
}
