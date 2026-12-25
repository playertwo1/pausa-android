package com.pausa.android.core.audio

import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.PcmFrame
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.SessionStateMachine
import com.pausa.android.core.domain.port.AudioSource
import com.pausa.android.core.domain.port.VoiceDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * Sink simples para persistência incremental de chunks PCM (ex.: armazenamento criptografado).
 */
fun interface PcmChunkSink {
    fun write(frame: PcmFrame)
}

/**
 * Snapshot imutável do estado atual da sessão de gravação para a camada de UI.
 */
data class SessionControllerSnapshot(
    val state: SessionState = SessionState.IDLE,
    val sessionId: String? = null,
    val durationActiveMs: Long = 0L,
    val countdownRemainingSec: Int = 0,
    val currentLevelNormalized: Float = 0f,
    val recentAmplitudes: List<Float> = emptyList(),
    val pulseTick: Long = 0L,
    val segments: List<CaptureSegment> = emptyList(),
    val droppedFrames: Int = 0,
    val interruptionReason: String? = null,
    val bpm: Int = MetronomeClock.DEFAULT_BPM,
    val metronomeEnabled: Boolean = true,
    val durationLimitSec: Int = DEFAULT_DURATION_LIMIT_SEC,
    val topic: String? = null,
    val goalId: String? = null,
) {
    companion object {
        const val DEFAULT_DURATION_LIMIT_SEC = 180
    }
}

/**
 * Resultado consolidado ao finalizar a captura de uma sessão.
 */
data class SessionCaptureResult(
    val sessionId: String,
    val durationActiveMs: Long,
    val totalSamples: Long,
    val sampleRate: Int,
    val segments: List<CaptureSegment>,
    val speechIntervals: List<Interval>,
    val audioQuality: AudioQualityMetrics,
    val droppedFrames: Int,
    val topic: String?,
    val goalId: String?,
    val route: String,
)

/**
 * Controlador único de captura e ciclo de vida de sessão sob [Mutex] (SPEC §3.3, ADR-003).
 */
class SessionController(
    private val scope: CoroutineScope,
    private val audioSourceFactory: () -> AudioSource,
    private val voiceDetector: VoiceDetector = EnergyVoiceDetector(),
    private val pcmChunkSink: PcmChunkSink = PcmChunkSink {},
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val metronomeClock: MetronomeClock = MetronomeClock(nowMs = nowMs),
    private val levelMeter: AudioLevelMeter = AudioLevelMeter(),
    private val sessionIdGenerator: () -> String = { UUID.randomUUID().toString() },
    private val countdownSeconds: Int = DEFAULT_COUNTDOWN_SECONDS,
    private val countdownStepDelayMs: Long = DEFAULT_COUNTDOWN_STEP_DELAY_MS,
    private val routeProvider: () -> String = { DEFAULT_ROUTE },
) {
    private val mutex = Mutex()

    private val _snapshot = MutableStateFlow(SessionControllerSnapshot())
    val snapshot: StateFlow<SessionControllerSnapshot> = _snapshot.asStateFlow()

    private val qualityAccumulator = AudioQualityAccumulator()
    private val recentAmplitudesBuffer = ArrayDeque<Float>()
    private val collectedSpeechIntervals = mutableListOf<Interval>()
    private val closedSegments = mutableListOf<CaptureSegment>()

    private var activeSource: AudioSource? = null
    private var captureJob: Job? = null
    private var countdownJob: Job? = null

    private var currentSessionId: String? = null
    private var activeSegmentStartMediaMs: Long = 0L
    private var activeSegmentElapsedStartMs: Long? = null
    private var activeSegmentIndex: Int = 0
    private var accumulatedActiveMs: Long = 0L
    private var totalSamples: Long = 0L
    private var sampleRate: Int = PcmResampler.TARGET_SAMPLE_RATE
    private var committedDroppedFrames: Int = 0
    private var activeSegmentDroppedFrames: Int = 0
    private var pendingCaptureResult: SessionCaptureResult? = null

    private val totalDroppedFrames: Int
        get() = committedDroppedFrames + activeSegmentDroppedFrames

    private var currentTopic: String? = null
    private var currentGoalId: String? = null
    private var currentBpm: Int = MetronomeClock.DEFAULT_BPM
    private var currentMetronomeEnabled: Boolean = true
    private var currentDurationLimitSec: Int = SessionControllerSnapshot.DEFAULT_DURATION_LIMIT_SEC

    /**
     * Retorna o resultado consolidado pendente (após [stopAndFinalize] ou [interrupt] em captura).
     */
    fun getPendingCaptureResult(): SessionCaptureResult? = pendingCaptureResult

    /**
     * Inicia contagem regressiva cancelável e, ao final, entra em [SessionState.RECORDING].
     * Permite reiniciar quando o estado atual é [SessionState.IDLE], [SessionState.SAVED]
     * ou [SessionState.DISCARDED].
     */
    suspend fun startCountdown(
        durationLimitSec: Int = SessionControllerSnapshot.DEFAULT_DURATION_LIMIT_SEC,
        bpm: Int = MetronomeClock.DEFAULT_BPM,
        metronomeEnabled: Boolean = true,
        topic: String? = null,
        goalId: String? = null,
    ) {
        mutex.withLock {
            val current = _snapshot.value.state
            if (current != SessionState.IDLE &&
                current != SessionState.SAVED &&
                current != SessionState.DISCARDED
            ) {
                return
            }

            require(durationLimitSec > 0) { "durationLimitSec deve ser > 0" }
            MetronomeClock.nominalIntervalMs(bpm)

            if (current == SessionState.SAVED || current == SessionState.DISCARDED) {
                resetSessionData()
                _snapshot.value = SessionControllerSnapshot(state = SessionState.IDLE)
            }

            transitionTo(SessionState.PREPARING)

            resetSessionData()
            currentSessionId = sessionIdGenerator()
            currentDurationLimitSec = durationLimitSec
            currentBpm = bpm
            currentMetronomeEnabled = metronomeEnabled
            currentTopic = topic
            currentGoalId = goalId

            transitionTo(SessionState.COUNTDOWN)
            updateSnapshot(
                sessionId = currentSessionId,
                countdownRemainingSec = countdownSeconds,
                durationActiveMs = 0L,
                interruptionReason = null,
                bpm = currentBpm,
                metronomeEnabled = currentMetronomeEnabled,
                durationLimitSec = currentDurationLimitSec,
                topic = currentTopic,
                goalId = currentGoalId,
            )

            countdownJob?.cancel()
            countdownJob =
                scope.launch {
                    try {
                        for (remaining in countdownSeconds downTo 1) {
                            updateSnapshot(countdownRemainingSec = remaining)
                            delay(countdownStepDelayMs)
                        }
                        beginRecordingAfterCountdown()
                    } catch (ce: CancellationException) {
                        throw ce
                    }
                }
        }
    }

    /**
     * Cancela a contagem regressiva e retorna de forma limpa para [SessionState.IDLE].
     */
    suspend fun cancelCountdown() {
        mutex.withLock {
            val current = _snapshot.value.state
            if (current != SessionState.PREPARING && current != SessionState.COUNTDOWN) return

            countdownJob?.cancel()
            countdownJob = null
            metronomeClock.stop()
            transitionTo(SessionState.IDLE)
            resetSessionData()
            _snapshot.value = SessionControllerSnapshot(state = SessionState.IDLE)
        }
    }

    /**
     * Pausa manualmente a sessão: libera o microfone e aguarda término do job de captura,
     * coleta os intervalos finais do VAD, fecha o segmento atual acumulando o tempo ativo
     * e entra em [SessionState.USER_PAUSED] (AC03, ADR-003 §4–5).
     */
    suspend fun pauseManual() {
        mutex.withLock {
            if (_snapshot.value.state != SessionState.RECORDING) return

            metronomeClock.stop()
            releaseActiveAudioLocked()
            collectedSpeechIntervals += voiceDetector.finish()
            closeCurrentSegment(interruptionReason = null)
            transitionTo(SessionState.USER_PAUSED)
            updateSnapshot(
                durationActiveMs = accumulatedActiveMs,
                currentLevelNormalized = 0f,
                segments = closedSegments.toList(),
                droppedFrames = totalDroppedFrames,
            )
        }
    }

    /**
     * Retoma uma sessão em [SessionState.USER_PAUSED], abrindo novo segmento contíguo
     * sem contabilizar o tempo pausado.
     */
    suspend fun resume() {
        mutex.withLock {
            if (_snapshot.value.state != SessionState.USER_PAUSED) return
            transitionTo(SessionState.RECORDING)
            startCaptureSegmentLocked()
        }
    }

    /**
     * Finaliza a captura liberando o microfone no `finally` (<= 1s), fecha o segmento atual,
     * finaliza o VAD e retorna [SessionCaptureResult].
     */
    suspend fun stopAndFinalize(): SessionCaptureResult =
        mutex.withLock {
            val state = _snapshot.value.state
            check(state == SessionState.RECORDING || state == SessionState.USER_PAUSED) {
                "Não é possível finalizar no estado $state"
            }

            countdownJob?.cancel()
            countdownJob = null
            metronomeClock.stop()

            try {
                releaseActiveAudioLocked()
                if (state == SessionState.RECORDING) {
                    closeCurrentSegment(interruptionReason = null)
                }
                transitionTo(SessionState.FINALIZING)
                val trailingIntervals = voiceDetector.finish()
                collectedSpeechIntervals += trailingIntervals
            } finally {
                releaseActiveAudioLocked()
            }

            val result = buildCaptureResult()
            pendingCaptureResult = result

            updateSnapshot(
                durationActiveMs = accumulatedActiveMs,
                currentLevelNormalized = 0f,
                segments = closedSegments.toList(),
                droppedFrames = result.droppedFrames,
            )
            result
        }

    /**
     * Interrompe imediatamente a captura, libera o microfone e transita para:
     * - [SessionState.IDLE] se estiver em [SessionState.PREPARING] ou [SessionState.COUNTDOWN] (retorna `null`);
     * - [SessionState.INTERRUPTED] -> [SessionState.RECOVER_OR_DISCARD] se estiver em
     *   [SessionState.RECORDING] ou [SessionState.USER_PAUSED], preservando os intervalos
     *   de fala em [pendingCaptureResult] e retornando o resultado parcial (AC04).
     */
    suspend fun interrupt(reason: String): SessionCaptureResult? {
        return mutex.withLock {
            val current = _snapshot.value.state
            if (current == SessionState.IDLE ||
                current == SessionState.RECOVER_OR_DISCARD ||
                current == SessionState.SAVED ||
                current == SessionState.DISCARDED
            ) {
                return@withLock null
            }

            countdownJob?.cancel()
            countdownJob = null
            metronomeClock.stop()

            if (current == SessionState.PREPARING || current == SessionState.COUNTDOWN) {
                releaseActiveAudioLocked()
                transitionTo(SessionState.IDLE)
                resetSessionData()
                _snapshot.value = SessionControllerSnapshot(state = SessionState.IDLE)
                return@withLock null
            }

            val partialResult: SessionCaptureResult? =
                if (
                    current == SessionState.RECORDING || current == SessionState.USER_PAUSED
                ) {
                    try {
                        releaseActiveAudioLocked()
                        collectedSpeechIntervals += voiceDetector.finish()
                        if (current == SessionState.RECORDING) {
                            closeCurrentSegment(interruptionReason = reason)
                        }
                    } finally {
                        releaseActiveAudioLocked()
                    }
                    buildCaptureResult().also { pendingCaptureResult = it }
                } else {
                    releaseActiveAudioLocked()
                    pendingCaptureResult
                }

            if (SessionStateMachine.canTransition(current, SessionState.INTERRUPTED)) {
                transitionTo(SessionState.INTERRUPTED)
            }
            if (SessionStateMachine.canTransition(_snapshot.value.state, SessionState.RECOVER_OR_DISCARD)) {
                transitionTo(SessionState.RECOVER_OR_DISCARD)
            }

            updateSnapshot(
                durationActiveMs = accumulatedActiveMs,
                currentLevelNormalized = 0f,
                segments = closedSegments.toList(),
                droppedFrames = totalDroppedFrames,
                interruptionReason = reason,
            )
            partialResult
        }
    }

    /**
     * Avança de [SessionState.FINALIZING] ou [SessionState.RECOVER_OR_DISCARD] para [SessionState.ANALYZING].
     */
    suspend fun markAnalyzing() {
        mutex.withLock {
            val current = _snapshot.value.state
            check(current == SessionState.FINALIZING || current == SessionState.RECOVER_OR_DISCARD) {
                "Transição inválida para ANALYZING a partir de $current"
            }
            transitionTo(SessionState.ANALYZING)
        }
    }

    /**
     * Avança de [SessionState.ANALYZING] para [SessionState.REVIEW].
     */
    suspend fun markReview() {
        mutex.withLock {
            val current = _snapshot.value.state
            check(current == SessionState.ANALYZING) {
                "Transição inválida para REVIEW a partir de $current"
            }
            transitionTo(SessionState.REVIEW)
        }
    }

    /**
     * Avança de [SessionState.REVIEW] para [SessionState.SAVED].
     */
    suspend fun markSaved() {
        mutex.withLock {
            val current = _snapshot.value.state
            check(current == SessionState.REVIEW) {
                "Transição inválida para SAVED a partir de $current"
            }
            transitionTo(SessionState.SAVED)
        }
    }

    /**
     * Avança de [SessionState.REVIEW] ou [SessionState.RECOVER_OR_DISCARD] para [SessionState.DISCARDED].
     */
    suspend fun markDiscarded() {
        mutex.withLock {
            val current = _snapshot.value.state
            check(current == SessionState.REVIEW || current == SessionState.RECOVER_OR_DISCARD) {
                "Transição inválida para DISCARDED a partir de $current"
            }
            transitionTo(SessionState.DISCARDED)
        }
    }

    /**
     * Transita de [SessionState.FINALIZING] ou [SessionState.ANALYZING] para
     * [SessionState.FAILED] -> [SessionState.RECOVER_OR_DISCARD].
     */
    suspend fun markFailed(reason: String) {
        mutex.withLock {
            val current = _snapshot.value.state
            check(current == SessionState.FINALIZING || current == SessionState.ANALYZING) {
                "Transição inválida para FAILED a partir de $current"
            }
            transitionTo(SessionState.FAILED)
            transitionTo(SessionState.RECOVER_OR_DISCARD)
            updateSnapshot(interruptionReason = reason)
        }
    }

    /**
     * Atualiza o tempo ativo exposto no snapshot com base no relógio monotônico atual.
     */
    fun refreshActiveDuration(): Long {
        val elapsedStart = activeSegmentElapsedStartMs
        val currentTotal =
            if (_snapshot.value.state == SessionState.RECORDING && elapsedStart != null) {
                accumulatedActiveMs + (nowMs() - elapsedStart).coerceAtLeast(0L)
            } else {
                accumulatedActiveMs
            }
        updateSnapshot(durationActiveMs = currentTotal)
        return currentTotal
    }

    /**
     * Retorna para [SessionState.IDLE] a partir de [SessionState.SAVED], [SessionState.DISCARDED],
     * [SessionState.FAILED], [SessionState.RECOVER_OR_DISCARD], [SessionState.FINALIZING] ou [SessionState.IDLE].
     */
    suspend fun resetToIdle() {
        mutex.withLock {
            val current = _snapshot.value.state
            if (current == SessionState.IDLE) return
            check(
                current == SessionState.SAVED ||
                    current == SessionState.DISCARDED ||
                    current == SessionState.FAILED ||
                    current == SessionState.RECOVER_OR_DISCARD ||
                    current == SessionState.FINALIZING,
            ) {
                "Não é possível resetar para IDLE no estado $current"
            }

            countdownJob?.cancel()
            countdownJob = null
            metronomeClock.stop()
            releaseActiveAudioLocked()
            resetSessionData()
            _snapshot.value = SessionControllerSnapshot(state = SessionState.IDLE)
        }
    }

    private suspend fun beginRecordingAfterCountdown() {
        mutex.withLock {
            if (_snapshot.value.state != SessionState.COUNTDOWN) return
            transitionTo(SessionState.RECORDING)
            updateSnapshot(countdownRemainingSec = 0)
            startCaptureSegmentLocked()
        }
    }

    private fun startCaptureSegmentLocked() {
        val startElapsed = nowMs()
        activeSegmentElapsedStartMs = startElapsed
        activeSegmentStartMediaMs = accumulatedActiveMs
        activeSegmentIndex++

        if (currentMetronomeEnabled) {
            metronomeClock.start(scope, currentBpm) { tick ->
                updateSnapshot(pulseTick = tick)
            }
        }

        val source = audioSourceFactory()
        activeSource = source
        activeSegmentDroppedFrames = 0

        captureJob?.cancel()
        captureJob =
            scope.launch {
                try {
                    source.frames().collect { frame ->
                        handleFrame(frame)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    interrupt(t.message ?: "Erro de captura de áudio")
                } finally {
                    if (source is AudioRecordSource && activeSource === source) {
                        activeSegmentDroppedFrames = maxOf(activeSegmentDroppedFrames, source.droppedFrames)
                    }
                    try {
                        withTimeoutOrNull(STOP_TIMEOUT_MS) {
                            source.stop()
                        }
                    } catch (_: Throwable) {
                        // Garante liberação sem propagar falha em cleanup.
                    }
                }
            }
    }

    private fun handleFrame(frame: PcmFrame) {
        val snapshotFrame = frame.snapshot()
        sampleRate = snapshotFrame.rate
        totalSamples += snapshotFrame.samples.size.toLong()
        pcmChunkSink.write(snapshotFrame)
        qualityAccumulator.add(snapshotFrame.samples)

        val level = levelMeter.measure(snapshotFrame.samples)
        recentAmplitudesBuffer.addLast(level.normalizedLevel)
        while (recentAmplitudesBuffer.size > MAX_RECENT_AMPLITUDES) {
            recentAmplitudesBuffer.removeFirst()
        }

        val offsetSamples = activeSegmentStartMediaMs * snapshotFrame.rate / 1_000L
        val adjustedFrame =
            PcmFrame(
                startSample = snapshotFrame.startSample + offsetSamples,
                samples = snapshotFrame.samples,
                rate = snapshotFrame.rate,
            )
        val emittedIntervals = voiceDetector.accept(adjustedFrame)
        if (emittedIntervals.isNotEmpty()) {
            collectedSpeechIntervals += emittedIntervals
        }

        val currentSource = activeSource
        if (currentSource is AudioRecordSource) {
            activeSegmentDroppedFrames = maxOf(activeSegmentDroppedFrames, currentSource.droppedFrames)
        }

        val elapsedStart = activeSegmentElapsedStartMs
        val currentActiveMs =
            if (elapsedStart != null) {
                accumulatedActiveMs + (nowMs() - elapsedStart).coerceAtLeast(0L)
            } else {
                accumulatedActiveMs
            }

        updateSnapshot(
            durationActiveMs = currentActiveMs,
            currentLevelNormalized = level.normalizedLevel,
            recentAmplitudes = recentAmplitudesBuffer.toList(),
            droppedFrames = totalDroppedFrames,
        )
    }

    private fun buildCaptureResult(): SessionCaptureResult {
        val finalDropped = totalDroppedFrames
        val quality = qualityAccumulator.buildMetrics(droppedFrames = finalDropped)
        return SessionCaptureResult(
            sessionId = currentSessionId ?: sessionIdGenerator(),
            durationActiveMs = accumulatedActiveMs,
            totalSamples = totalSamples,
            sampleRate = sampleRate,
            segments = closedSegments.toList(),
            speechIntervals = collectedSpeechIntervals.toList(),
            audioQuality = quality,
            droppedFrames = finalDropped,
            topic = currentTopic,
            goalId = currentGoalId,
            route = routeProvider(),
        )
    }

    private fun closeCurrentSegment(interruptionReason: String?) {
        val elapsedStart = activeSegmentElapsedStartMs ?: return
        val deltaMs = (nowMs() - elapsedStart).coerceAtLeast(0L)
        val segmentStartMedia = activeSegmentStartMediaMs
        val segmentEndMedia = segmentStartMedia + deltaMs

        accumulatedActiveMs = segmentEndMedia
        activeSegmentElapsedStartMs = null

        val sessionId = currentSessionId ?: return
        closedSegments +=
            CaptureSegment(
                id = "${sessionId}_seg_$activeSegmentIndex",
                sessionId = sessionId,
                mediaStartMs = segmentStartMedia,
                mediaEndMs = segmentEndMedia,
                elapsedStartMs = elapsedStart,
                route = routeProvider(),
                interruptionReason = interruptionReason,
            )
    }

    private suspend fun releaseActiveAudioLocked() {
        val source = activeSource
        val job = captureJob
        activeSource = null
        captureJob = null

        if (source != null) {
            try {
                withTimeoutOrNull(STOP_TIMEOUT_MS) {
                    source.stop()
                }
            } catch (_: Throwable) {
                // Garante continuidade do finally mesmo se stop falhar.
            }
            if (source is AudioRecordSource) {
                activeSegmentDroppedFrames = maxOf(activeSegmentDroppedFrames, source.droppedFrames)
            }
            committedDroppedFrames += activeSegmentDroppedFrames
            activeSegmentDroppedFrames = 0
        }

        if (job != null) {
            val currentJob = coroutineContext[Job]
            if (job !== currentJob) {
                withTimeoutOrNull(STOP_TIMEOUT_MS) {
                    job.cancelAndJoin()
                } ?: job.cancel()
            } else {
                job.cancel()
            }
        }
    }

    private fun transitionTo(next: SessionState) {
        val current = _snapshot.value.state
        check(SessionStateMachine.canTransition(current, next)) {
            "Transição inválida: $current -> $next"
        }
        updateSnapshot(state = next)
    }

    private fun resetSessionData() {
        voiceDetector.reset()
        qualityAccumulator.reset()
        recentAmplitudesBuffer.clear()
        collectedSpeechIntervals.clear()
        closedSegments.clear()
        activeSegmentStartMediaMs = 0L
        activeSegmentElapsedStartMs = null
        activeSegmentIndex = 0
        accumulatedActiveMs = 0L
        totalSamples = 0L
        committedDroppedFrames = 0
        activeSegmentDroppedFrames = 0
        pendingCaptureResult = null
        sampleRate = PcmResampler.TARGET_SAMPLE_RATE
    }

    private fun updateSnapshot(
        state: SessionState = _snapshot.value.state,
        sessionId: String? = _snapshot.value.sessionId,
        durationActiveMs: Long = _snapshot.value.durationActiveMs,
        countdownRemainingSec: Int = _snapshot.value.countdownRemainingSec,
        currentLevelNormalized: Float = _snapshot.value.currentLevelNormalized,
        recentAmplitudes: List<Float> = _snapshot.value.recentAmplitudes,
        pulseTick: Long = _snapshot.value.pulseTick,
        segments: List<CaptureSegment> = _snapshot.value.segments,
        droppedFrames: Int = _snapshot.value.droppedFrames,
        interruptionReason: String? = _snapshot.value.interruptionReason,
        bpm: Int = _snapshot.value.bpm,
        metronomeEnabled: Boolean = _snapshot.value.metronomeEnabled,
        durationLimitSec: Int = _snapshot.value.durationLimitSec,
        topic: String? = _snapshot.value.topic,
        goalId: String? = _snapshot.value.goalId,
    ) {
        _snapshot.value =
            SessionControllerSnapshot(
                state = state,
                sessionId = sessionId,
                durationActiveMs = durationActiveMs,
                countdownRemainingSec = countdownRemainingSec,
                currentLevelNormalized = currentLevelNormalized,
                recentAmplitudes = recentAmplitudes,
                pulseTick = pulseTick,
                segments = segments,
                droppedFrames = droppedFrames,
                interruptionReason = interruptionReason,
                bpm = bpm,
                metronomeEnabled = metronomeEnabled,
                durationLimitSec = durationLimitSec,
                topic = topic,
                goalId = goalId,
            )
    }

    companion object {
        const val DEFAULT_COUNTDOWN_SECONDS = 3
        const val DEFAULT_COUNTDOWN_STEP_DELAY_MS = 1_000L
        const val STOP_TIMEOUT_MS = 1_000L
        const val MAX_RECENT_AMPLITUDES = 60
        const val DEFAULT_ROUTE = "BUILTIN_MIC"
    }
}
