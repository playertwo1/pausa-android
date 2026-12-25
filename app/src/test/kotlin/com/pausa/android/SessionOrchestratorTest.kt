package com.pausa.android

import com.pausa.android.core.audio.SessionCaptureResult
import com.pausa.android.core.audio.SessionController
import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.PcmFrame
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.core.domain.port.AudioSource
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import com.pausa.android.core.domain.port.SessionRepository
import com.pausa.android.core.domain.port.SpeechRecognizer
import com.pausa.android.core.metrics.DeterministicMetricsEngine
import com.pausa.android.core.metrics.RuleBasedCoach
import com.pausa.android.core.storage.export.JsonSessionExporter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class SessionOrchestratorTest {

    @Test
    fun ac01_acousticOnlyFlowSavesSessionWithUnavailableWpmNotZero() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val harness = createHarness(
            testScope = this,
            ioDispatcher = dispatcher,
            initialPrefs = UserPreferences(activeModelId = null, saveTranscriptByDefault = false),
        )

        val capture = SessionCaptureResult(
            sessionId = "s-ac01",
            durationActiveMs = 30_000L,
            totalSamples = 480_000L,
            sampleRate = 16_000,
            segments = listOf(CaptureSegment("seg-1", "s-ac01", 0L, 30_000L, 0L, "BUILTIN_MIC")),
            speechIntervals = listOf(Interval(0L, 10_000L), Interval(12_000L, 25_000L)),
            audioQuality = AudioQualityMetrics(
                rmsDbfs = -18.0,
                clippingRatio = 0.0,
                droppedFrames = 0,
                isSilent = false,
                isNoisy = false,
                qualityState = QualityState.GOOD,
                sampleCount = 480_000L,
            ),
            droppedFrames = 0,
            topic = "Teste acústico",
            goalId = null,
            route = "BUILTIN_MIC",
        )

        val savedId = harness.orchestrator.analyzeCapture(capture, forceAcousticOnly = false)
        assertEquals("s-ac01", savedId)
        assertEquals(0, harness.asrCalls)

        val detail = harness.sessionRepository.observe("s-ac01").first()
        assertNotNull(detail)
        assertTrue(detail!!.session.isAcousticOnly)
        assertNull(detail.latestTranscript)

        val wpm = detail.metrics.first { it.key == MetricKey.WPM_GLOBAL }
        assertEquals(MetricState.UNAVAILABLE, wpm.state)
        assertNull("WPM indisponível nunca pode ser zero", wpm.value)

        val speechRatio = detail.metrics.first { it.key == MetricKey.SPEECH_RATIO }
        assertNotNull(speechRatio.value)
    }

    @Test
    fun ac06_noisySessionSkipsAsrZerosSpeechAndPreservesNoisyOnRevision() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val installedModel = ModelManifest(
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
        val harness = createHarness(
            testScope = this,
            ioDispatcher = dispatcher,
            initialPrefs = UserPreferences(
                activeModelId = installedModel.id,
                saveTranscriptByDefault = true,
            ),
            initialManifests = listOf(installedModel),
        )

        val noisyCapture = SessionCaptureResult(
            sessionId = "s-noisy",
            durationActiveMs = 30_000L,
            totalSamples = 480_000L,
            sampleRate = 16_000,
            segments = listOf(CaptureSegment("seg-1", "s-noisy", 0L, 30_000L, 0L, "BUILTIN_MIC")),
            speechIntervals = listOf(Interval(0L, 20_000L)),
            audioQuality = AudioQualityMetrics(
                rmsDbfs = -12.0,
                clippingRatio = 0.0,
                droppedFrames = 0,
                isSilent = false,
                isNoisy = true,
                qualityState = QualityState.NOISY,
                sampleCount = 480_000L,
            ),
            droppedFrames = 0,
            topic = "Ambiente ruidoso",
            goalId = null,
            route = "BUILTIN_MIC",
        )

        harness.orchestrator.analyzeCapture(noisyCapture, forceAcousticOnly = false)
        assertEquals("ASR não deve ser chamado em sessão NOISY", 0, harness.asrCalls)

        val initialDetail = harness.sessionRepository.observe("s-noisy").first()!!
        assertEquals(QualityState.NOISY, initialDetail.session.qualityState)
        assertEquals(0L, initialDetail.session.speechMs)

        // Recálculo na revisão deve preservar NOISY e não virar SILENT.
        harness.orchestrator.saveRevision(
            sessionId = "s-noisy",
            editedText = "texto editado manualmente em ambiente com ruído",
            updatedFillers = emptyList(),
        )

        val updatedDetail = harness.sessionRepository.observe("s-noisy").first()!!
        assertEquals(
            "Recálculo de sessão NOISY não pode degradar para SILENT",
            QualityState.NOISY,
            updatedDetail.session.qualityState,
        )
        assertEquals(0L, updatedDetail.session.speechMs)
    }

    @Test
    fun ac09_exportJsonExcludesTranscriptByDefaultAndClearsPreviewOnToggle() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val harness = createHarness(
            testScope = this,
            ioDispatcher = dispatcher,
            initialPrefs = UserPreferences(activeModelId = null, saveTranscriptByDefault = true),
        )

        val sessionId = "s-export"
        val now = 1_766_500_000_000L
        harness.sessionRepository.commit(
            session = Session(
                id = sessionId,
                createdAtUtcMs = now,
                mode = com.pausa.android.core.domain.model.SessionMode.FREE_SPEECH,
                durationActiveMs = 60_000L,
                speechMs = 40_000L,
                status = com.pausa.android.core.domain.model.SessionStatus.SAVED,
                metricsVersion = "1.0.0",
                qualityState = QualityState.GOOD,
                isAcousticOnly = false,
            ),
            report = AnalysisReport(
                sessionId = sessionId,
                metricsVersion = "1.0.0",
                qualityState = QualityState.GOOD,
                speechMs = 40_000L,
                metrics = emptyList(),
                fillers = emptyList(),
                speechIntervals = listOf(Interval(0L, 40_000L)),
                tip = null,
            ),
            transcript = TranscriptRevision(
                id = "tr-1",
                sessionId = sessionId,
                revision = 1,
                origin = TranscriptOrigin.ASR_AUTO,
                rawText = "SEGREDO_DA_TRANSCRICAO_LOCAL",
                modelId = "whisper-tiny-pt",
                createdAtUtcMs = now,
            ),
        )

        assertFalse(harness.orchestrator.privacyExportState.value.includeTranscript)
        val defaultPreview = harness.orchestrator.generateExportPreview()
        assertNotNull(defaultPreview)
        assertFalse(
            "Exportação padrão não pode conter transcrição",
            defaultPreview!!.contains("SEGREDO_DA_TRANSCRICAO_LOCAL"),
        )
        assertFalse(defaultPreview.contains("\"transcript\""))

        // Alterar a flag invalida a prévia anterior.
        harness.orchestrator.toggleIncludeTranscript(true)
        assertNull(harness.orchestrator.privacyExportState.value.exportPreviewJson)

        val optInPreview = harness.orchestrator.generateExportPreview(includeTranscript = true)
        assertNotNull(optInPreview)
        assertTrue(optInPreview!!.contains("SEGREDO_DA_TRANSCRICAO_LOCAL"))
    }

    private class Harness(
        val orchestrator: SessionOrchestrator,
        val sessionRepository: FakeSessionRepository,
        var asrCalls: Int = 0,
    )

    private fun createHarness(
        testScope: TestScope,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher,
        initialPrefs: UserPreferences,
        initialManifests: List<ModelManifest> = emptyList(),
    ): Harness {
        val sessionRepo = FakeSessionRepository()
        val prefsRepo = FakePreferencesRepository(initialPrefs)
        val modelRepo = FakeModelRepository(initialManifests)
        val controller = SessionController(
            scope = testScope.backgroundScope,
            audioSourceFactory = { EmptyAudioSource() },
        )
        lateinit var harness: Harness
        val orchestrator = SessionOrchestrator(
            scope = testScope.backgroundScope,
            sessionController = controller,
            sessionRepository = sessionRepo,
            preferencesRepository = prefsRepo,
            modelRepository = modelRepo,
            metricsEngine = DeterministicMetricsEngine(),
            coach = RuleBasedCoach(),
            sessionExporter = JsonSessionExporter(
                clock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC),
                eventIdFactory = { "11111111-1111-4111-8111-111111111111" },
            ),
            speechRecognizerFactory = { modelId, _ ->
                object : SpeechRecognizer {
                    override val modelId: String = modelId
                    override val isReady: Boolean = true
                    override suspend fun transcribe(
                        audio: AudioHandle,
                        language: String,
                        onProgress: (Float?) -> Unit,
                    ): Transcript {
                        harness.asrCalls++
                        return Transcript(
                            rawText = "texto sintético",
                            words = emptyList(),
                            language = language,
                            modelId = modelId,
                        )
                    }

                    override fun cancel() = Unit
                }
            },
            clock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC),
            ioDispatcher = ioDispatcher,
        )
        harness = Harness(orchestrator = orchestrator, sessionRepository = sessionRepo)
        return harness
    }

    private class EmptyAudioSource : AudioSource {
        override fun frames(): Flow<PcmFrame> = emptyFlow()
        override suspend fun stop() = Unit
    }

    private class FakePreferencesRepository(initial: UserPreferences) : PreferencesRepository {
        private val state = MutableStateFlow(initial)
        override fun observe(): Flow<UserPreferences> = state
        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            state.value = transform(state.value)
        }
    }

    private class FakeModelRepository(initial: List<ModelManifest>) : ModelRepository {
        private val state = MutableStateFlow(initial)
        override fun observeManifests(): Flow<List<ModelManifest>> = state
        override suspend fun verifyAndInstall(manifest: ModelManifest, filePath: String): Result<ModelManifest> =
            Result.success(manifest.copy(installState = ModelInstallState.INSTALLED, localPath = filePath))
        override suspend fun removeModel(id: String) {
            state.value = state.value.filterNot { it.id == id }
        }
    }

    private class FakeSessionRepository : SessionRepository {
        private val details = MutableStateFlow<Map<String, SessionDetail>>(emptyMap())

        override fun observeAll(): Flow<List<Session>> =
            details.map { map -> map.values.map { it.session } }

        override fun observe(id: String): Flow<SessionDetail?> =
            details.map { it[id] }

        override suspend fun commit(
            session: Session,
            report: AnalysisReport?,
            transcript: TranscriptRevision?,
            segments: List<CaptureSegment>,
            audioAsset: AudioAsset?,
        ) {
            val detail = SessionDetail(
                session = session,
                audioAsset = audioAsset,
                segments = segments,
                latestTranscript = transcript,
                speechIntervals = report?.speechIntervals.orEmpty(),
                metrics = report?.metrics.orEmpty(),
                fillers = report?.fillers.orEmpty(),
                tip = report?.tip,
            )
            details.value = details.value + (session.id to detail)
        }

        override suspend fun updateTranscriptRevision(
            sessionId: String,
            editedText: String,
            fillers: List<FillerEvent>,
            recalculatedReport: AnalysisReport,
        ) {
            val current = details.value[sessionId] ?: return
            val nextRev = current.session.revision + 1
            val updated = current.copy(
                session = current.session.copy(
                    revision = nextRev,
                    speechMs = recalculatedReport.speechMs,
                    qualityState = recalculatedReport.qualityState,
                    metricsVersion = recalculatedReport.metricsVersion,
                ),
                latestTranscript = TranscriptRevision(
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
            details.value = details.value + (sessionId to updated)
        }

        override suspend fun delete(id: String) {
            details.value = details.value - id
        }

        override suspend fun deleteAll() {
            details.value = emptyMap()
        }

        override suspend fun cleanupPendingDeletes() = Unit
    }
}
