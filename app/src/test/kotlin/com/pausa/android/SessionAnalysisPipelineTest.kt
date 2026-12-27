package com.pausa.android

import com.pausa.android.core.asr.AsrUnavailableException
import com.pausa.android.core.audio.SessionCaptureResult
import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.PcmFrame
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import com.pausa.android.core.domain.port.SessionRepository
import com.pausa.android.core.domain.port.SpeechRecognizer
import com.pausa.android.core.metrics.DeterministicMetricsEngine
import com.pausa.android.core.metrics.RuleBasedCoach
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.repository.RetentionCalculator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class SessionAnalysisPipelineTest {
    private val fixedInstant = Instant.parse("2026-12-24T12:00:00Z")
    private val fixedClock = Clock.fixed(fixedInstant, ZoneOffset.UTC)

    @Test
    fun analyzeCapture_fallsBackToAcousticWhenAsrUnavailable() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val tempDir = Files.createTempDirectory("pausa-pipeline-asr-fallback").toFile()
            try {
                val sessionRepo = InMemorySessionRepository()
                val pcmBuffer =
                    PcmCaptureBuffer().apply {
                        append(PcmFrame(0L, ShortArray(1600) { 2000 }, 16_000))
                    }
                val model = installedModel()
                val pipeline =
                    SessionAnalysisPipeline(
                        sessionRepository = sessionRepo,
                        goalRepository = InMemoryGoalRepository(),
                        preferencesRepository =
                            InMemoryPreferencesRepository(
                                UserPreferences(activeModelId = model.id, saveTranscriptByDefault = true),
                            ),
                        modelRepository = InMemoryModelRepository(listOf(model)),
                        metricsEngine = DeterministicMetricsEngine(),
                        coach = RuleBasedCoach(),
                        pcmBuffer = pcmBuffer,
                        audioStore = EncryptedPcmFileStore(tempDir, PassThroughCipher()),
                        speechRecognizerFactory = { modelId, _ ->
                            object : SpeechRecognizer {
                                override val modelId: String = modelId
                                override val isReady: Boolean = false

                                override suspend fun transcribe(
                                    audio: AudioHandle,
                                    language: String,
                                    onProgress: (Float?) -> Unit,
                                ): Transcript = throw AsrUnavailableException("ASR indisponível")

                                override fun cancel() = Unit
                            }
                        },
                        clock = fixedClock,
                        idFactory = { "id-1" },
                        ioDispatcher = dispatcher,
                    )

                val savedId = pipeline.analyzeCapture(sampleCapture("s-fallback"))
                assertEquals("s-fallback", savedId)
                assertFalse(pcmBuffer.hasSamples())
                assertFalse(pipeline.analysisState.value.isRunning)
                assertEquals("s-fallback", pipeline.analysisState.value.lastReportSessionId)

                val detail = sessionRepo.observe("s-fallback").first()
                assertNotNull(detail)
                assertTrue(detail!!.session.isAcousticOnly)
                assertNull(detail.latestTranscript)
                assertTrue(detail.fillers.isEmpty())
                assertNotNull(detail.audioAsset)
            } finally {
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun analyzeCapture_omitsTranscriptAndFillersWhenSaveTranscriptByDefaultIsFalse() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val tempDir = Files.createTempDirectory("pausa-pipeline-no-transcript").toFile()
            try {
                val sessionRepo = InMemorySessionRepository()
                val pcmBuffer =
                    PcmCaptureBuffer().apply {
                        append(PcmFrame(0L, ShortArray(1600) { 2000 }, 16_000))
                    }
                val model = installedModel()
                val pipeline =
                    SessionAnalysisPipeline(
                        sessionRepository = sessionRepo,
                        goalRepository = InMemoryGoalRepository(),
                        preferencesRepository =
                            InMemoryPreferencesRepository(
                                UserPreferences(activeModelId = model.id, saveTranscriptByDefault = false),
                            ),
                        modelRepository = InMemoryModelRepository(listOf(model)),
                        metricsEngine = DeterministicMetricsEngine(),
                        coach = RuleBasedCoach(),
                        pcmBuffer = pcmBuffer,
                        audioStore = EncryptedPcmFileStore(tempDir, PassThroughCipher()),
                        speechRecognizerFactory = { modelId, _ ->
                            object : SpeechRecognizer {
                                override val modelId: String = modelId
                                override val isReady: Boolean = true

                                override suspend fun transcribe(
                                    audio: AudioHandle,
                                    language: String,
                                    onProgress: (Float?) -> Unit,
                                ): Transcript {
                                    onProgress(0.5f)
                                    return Transcript(
                                        rawText = "tipo assim né bom dia",
                                        words = emptyList(),
                                        language = language,
                                        modelId = modelId,
                                    )
                                }

                                override fun cancel() = Unit
                            }
                        },
                        clock = fixedClock,
                        idFactory = { "id-1" },
                        ioDispatcher = dispatcher,
                    )

                pipeline.analyzeCapture(sampleCapture("s-no-transcript"))
                val detail = sessionRepo.observe("s-no-transcript").first()
                assertNotNull(detail)
                assertFalse(detail!!.session.isAcousticOnly)
                assertNull(detail.latestTranscript)
                assertTrue("Fillers órfãos não podem ser persistidos sem transcrição", detail.fillers.isEmpty())
            } finally {
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun saveIncompleteSession_persistsInterruptedAcousticOnlyWithRetention() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val sessionRepo = InMemorySessionRepository()
            val pipeline =
                SessionAnalysisPipeline(
                    sessionRepository = sessionRepo,
                    goalRepository = InMemoryGoalRepository(),
                    preferencesRepository =
                        InMemoryPreferencesRepository(
                            UserPreferences(retentionPolicy = RetentionPolicy.DELETE_AFTER_REVIEW),
                        ),
                    modelRepository = InMemoryModelRepository(emptyList()),
                    metricsEngine = DeterministicMetricsEngine(),
                    coach = RuleBasedCoach(),
                    pcmBuffer = PcmCaptureBuffer(),
                    audioStore = null,
                    speechRecognizerFactory = { _, _ -> error("ASR não deve ser chamado") },
                    clock = fixedClock,
                    idFactory = { "id-1" },
                    ioDispatcher = dispatcher,
                )

            val savedId = pipeline.saveIncompleteSession(sampleCapture("s-incomplete"))
            assertEquals("s-incomplete", savedId)

            val detail = sessionRepo.observe("s-incomplete").first()
            assertNotNull(detail)
            assertEquals(SessionStatus.INTERRUPTED, detail!!.session.status)
            assertTrue(detail.session.isAcousticOnly)
            assertNull(detail.latestTranscript)
            assertTrue(detail.fillers.isEmpty())
            assertEquals(
                fixedInstant.toEpochMilli() + RetentionCalculator.DAY_MS,
                detail.session.retentionUntilUtcMs,
            )
        }

    @Test
    fun cancelActiveRecognizer_cancelsInFlightRecognizer() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val tempDir = Files.createTempDirectory("pausa-pipeline-cancel").toFile()
            try {
                val started = CompletableDeferred<Unit>()
                val gate = CompletableDeferred<Unit>()
                var cancelled = false
                val model = installedModel()
                val pcmBuffer =
                    PcmCaptureBuffer().apply {
                        append(PcmFrame(0L, ShortArray(1600) { 2000 }, 16_000))
                    }
                val pipeline =
                    SessionAnalysisPipeline(
                        sessionRepository = InMemorySessionRepository(),
                        goalRepository = InMemoryGoalRepository(),
                        preferencesRepository =
                            InMemoryPreferencesRepository(
                                UserPreferences(activeModelId = model.id, saveTranscriptByDefault = true),
                            ),
                        modelRepository = InMemoryModelRepository(listOf(model)),
                        metricsEngine = DeterministicMetricsEngine(),
                        coach = RuleBasedCoach(),
                        pcmBuffer = pcmBuffer,
                        audioStore = EncryptedPcmFileStore(tempDir, PassThroughCipher()),
                        speechRecognizerFactory = { modelId, _ ->
                            object : SpeechRecognizer {
                                override val modelId: String = modelId
                                override val isReady: Boolean = true

                                override suspend fun transcribe(
                                    audio: AudioHandle,
                                    language: String,
                                    onProgress: (Float?) -> Unit,
                                ): Transcript {
                                    started.complete(Unit)
                                    gate.await()
                                    return Transcript("ok", emptyList(), language, modelId)
                                }

                                override fun cancel() {
                                    cancelled = true
                                }
                            }
                        },
                        clock = fixedClock,
                        idFactory = { "id-1" },
                        ioDispatcher = dispatcher,
                    )

                val job = launch { pipeline.analyzeCapture(sampleCapture("s-cancel")) }
                testScheduler.runCurrent()
                started.await()

                pipeline.cancelActiveRecognizer()
                assertTrue(cancelled)

                job.cancel()
                job.join()
            } finally {
                tempDir.deleteRecursively()
            }
        }

    private fun installedModel() =
        ModelManifest(
            id = "whisper-tiny-pt",
            version = "1.0.0",
            architecture = "whisper.cpp",
            languages = listOf("pt"),
            url = "https://example.invalid/model.bin",
            sha256 = "0000",
            sizeBytes = 10_000L,
            license = "MIT",
            runtime = "whisper.cpp",
            installState = ModelInstallState.INSTALLED,
            localPath = "/tmp/model.bin",
        )

    private fun sampleCapture(sessionId: String) =
        SessionCaptureResult(
            sessionId = sessionId,
            durationActiveMs = 20_000L,
            totalSamples = 320_000L,
            sampleRate = 16_000,
            segments = listOf(CaptureSegment("seg-1", sessionId, 0L, 20_000L, 0L, "BUILTIN_MIC")),
            speechIntervals = listOf(Interval(0L, 12_000L)),
            audioQuality =
                AudioQualityMetrics(
                    rmsDbfs = -18.0,
                    clippingRatio = 0.0,
                    droppedFrames = 0,
                    isSilent = false,
                    isNoisy = false,
                    qualityState = QualityState.GOOD,
                    sampleCount = 320_000L,
                ),
            droppedFrames = 0,
            topic = "Pipeline",
            goalId = null,
            route = "BUILTIN_MIC",
        )

    private class PassThroughCipher : PayloadCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = ByteArray(12) + plaintext

        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext.copyOfRange(12, ciphertext.size)
    }

    private class InMemoryPreferencesRepository(
        initial: UserPreferences,
    ) : PreferencesRepository {
        private val state = MutableStateFlow(initial)

        override fun observe(): Flow<UserPreferences> = state

        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            state.value = transform(state.value)
        }
    }

    private class InMemoryModelRepository(
        initial: List<ModelManifest>,
    ) : ModelRepository {
        private val state = MutableStateFlow(initial)

        override fun observeManifests(): Flow<List<ModelManifest>> = state

        override suspend fun verifyAndInstall(
            manifest: ModelManifest,
            filePath: String,
        ): Result<ModelManifest> = Result.success(manifest)

        override suspend fun removeModel(id: String) {
            state.value = state.value.filterNot { it.id == id }
        }
    }

    private class InMemorySessionRepository : SessionRepository {
        private val details = MutableStateFlow<Map<String, SessionDetail>>(emptyMap())

        override fun observeAll(): Flow<List<Session>> = details.map { map -> map.values.map { it.session } }

        override fun observeSummaries(): Flow<List<com.pausa.android.core.domain.model.SessionSummary>> =
            details.map { map ->
                map.values
                    .filter { it.session.status != SessionStatus.PENDING_DELETE }
                    .sortedByDescending { it.session.createdAtUtcMs }
                    .map { detail ->
                        com.pausa.android.core.domain.model.SessionSummary(
                            session = detail.session,
                            wpmGlobal =
                                detail.metrics
                                    .firstOrNull {
                                        it.key == com.pausa.android.core.domain.model.MetricKey.WPM_GLOBAL &&
                                            it.state != com.pausa.android.core.domain.model.MetricState.UNAVAILABLE
                                    }?.value,
                            pauseMedianMs =
                                detail.metrics
                                    .firstOrNull {
                                        it.key == com.pausa.android.core.domain.model.MetricKey.PAUSE_MEDIAN_MS &&
                                            it.state != com.pausa.android.core.domain.model.MetricState.UNAVAILABLE
                                    }?.value,
                        )
                    }
            }

        override fun observe(id: String): Flow<SessionDetail?> = details.map { it[id] }

        override suspend fun commit(
            session: Session,
            report: AnalysisReport?,
            transcript: TranscriptRevision?,
            segments: List<CaptureSegment>,
            audioAsset: AudioAsset?,
        ) {
            details.value = details.value + (
                session.id to
                    SessionDetail(
                        session = session,
                        audioAsset = audioAsset,
                        segments = segments,
                        latestTranscript = transcript,
                        speechIntervals = report?.speechIntervals.orEmpty(),
                        metrics = report?.metrics.orEmpty(),
                        fillers = report?.fillers.orEmpty(),
                        tip = report?.tip,
                    )
            )
        }

        override suspend fun updateTranscriptRevision(
            sessionId: String,
            editedText: String,
            fillers: List<FillerEvent>,
            recalculatedReport: AnalysisReport,
        ) {
            val current = details.value[sessionId] ?: return
            val nextRev = current.session.revision + 1
            details.value = details.value + (
                sessionId to
                    current.copy(
                        session =
                            current.session.copy(
                                revision = nextRev,
                                speechMs = recalculatedReport.speechMs,
                                qualityState = recalculatedReport.qualityState,
                            ),
                        latestTranscript =
                            TranscriptRevision(
                                id = "rev-$nextRev",
                                sessionId = sessionId,
                                revision = nextRev,
                                origin = TranscriptOrigin.USER_EDITED,
                                rawText = editedText,
                                modelId = current.session.modelId,
                                createdAtUtcMs = 0L,
                            ),
                        metrics = recalculatedReport.metrics,
                        fillers = fillers,
                        tip = recalculatedReport.tip,
                    )
            )
        }

        override suspend fun delete(id: String) {
            details.value = details.value - id
        }

        override suspend fun deleteAudio(sessionId: String) = Unit

        override suspend fun deleteAll() {
            details.value = emptyMap()
        }

        override suspend fun cleanupPendingDeletes() = Unit
    }

    private class InMemoryGoalRepository : GoalRepository {
        private val goals = MutableStateFlow<Map<String, TrainingGoal>>(emptyMap())

        override fun observeActive(mode: SessionMode): Flow<TrainingGoal?> = goals.map { all -> all.values.firstOrNull { it.mode == mode && it.active } }

        override suspend fun get(id: String): TrainingGoal? = goals.value[id]

        override suspend fun activate(goal: TrainingGoal) {
            clearActive(goal.mode)
            goals.value = goals.value + (goal.id to goal.copy(active = true))
        }

        override suspend fun clearActive(mode: SessionMode) {
            goals.value = goals.value.mapValues { (_, g) -> if (g.mode == mode) g.copy(active = false) else g }
        }

        override suspend fun deleteAll() {
            goals.value = emptyMap()
        }
    }
}
