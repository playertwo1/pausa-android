package com.pausa.android

import com.pausa.android.core.audio.SessionCaptureResult
import com.pausa.android.core.audio.SessionController
import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.GoalStatus
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.PcmFrame
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.SessionSummary
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.core.domain.model.evaluate
import com.pausa.android.core.domain.port.AudioSource
import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import com.pausa.android.core.domain.port.SessionRepository
import com.pausa.android.core.domain.port.SpeechRecognizer
import com.pausa.android.core.metrics.DeterministicMetricsEngine
import com.pausa.android.core.metrics.RuleBasedCoach
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.export.JsonSessionExporter
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.repository.RetentionCalculator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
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
class SessionOrchestratorTest {
    @Test
    fun ac01_acousticOnlyFlowSavesSessionWithUnavailableWpmNotZero() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null, saveTranscriptByDefault = false),
                )

            val capture =
                SessionCaptureResult(
                    sessionId = "s-ac01",
                    durationActiveMs = 30_000L,
                    totalSamples = 480_000L,
                    sampleRate = 16_000,
                    segments = listOf(CaptureSegment("seg-1", "s-ac01", 0L, 30_000L, 0L, "BUILTIN_MIC")),
                    speechIntervals = listOf(Interval(0L, 10_000L), Interval(12_000L, 25_000L)),
                    audioQuality =
                        AudioQualityMetrics(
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
    fun ac06_noisySessionSkipsAsrZerosSpeechAndPreservesNoisyOnRevision() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val installedModel =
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
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs =
                        UserPreferences(
                            activeModelId = installedModel.id,
                            saveTranscriptByDefault = true,
                        ),
                    initialManifests = listOf(installedModel),
                )

            val noisyCapture =
                SessionCaptureResult(
                    sessionId = "s-noisy",
                    durationActiveMs = 30_000L,
                    totalSamples = 480_000L,
                    sampleRate = 16_000,
                    segments = listOf(CaptureSegment("seg-1", "s-noisy", 0L, 30_000L, 0L, "BUILTIN_MIC")),
                    speechIntervals = listOf(Interval(0L, 20_000L)),
                    audioQuality =
                        AudioQualityMetrics(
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
    fun ac09_exportJsonExcludesTranscriptByDefaultAndClearsPreviewOnToggle() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null, saveTranscriptByDefault = true),
                )

            val sessionId = "s-export"
            val now = 1_766_500_000_000L
            harness.sessionRepository.commit(
                session =
                    Session(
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
                report =
                    AnalysisReport(
                        sessionId = sessionId,
                        metricsVersion = "1.0.0",
                        qualityState = QualityState.GOOD,
                        speechMs = 40_000L,
                        metrics = emptyList(),
                        fillers = emptyList(),
                        speechIntervals = listOf(Interval(0L, 40_000L)),
                        tip = null,
                    ),
                transcript =
                    TranscriptRevision(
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

    @Test
    fun deleteAfterReview_sets24hCeilingAndDeletesAudioOnFinishReview() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs =
                        UserPreferences(
                            activeModelId = null,
                            saveTranscriptByDefault = false,
                            retentionPolicy = RetentionPolicy.DELETE_AFTER_REVIEW,
                        ),
                )

            val fixedNowMs = Instant.parse("2026-12-24T12:00:00Z").toEpochMilli()
            val capture = sampleCapture(sessionId = "s-delete-after-review")

            // Coloca controlador em REVIEW para validar transição completa ao concluir revisão.
            harness.controller.startCountdown(durationLimitSec = 60, bpm = 60, metronomeEnabled = false)
            finishCountdown()
            harness.controller.stopAndFinalize()
            harness.controller.markAnalyzing()

            val savedId = harness.orchestrator.analyzeCapture(capture, forceAcousticOnly = false)
            harness.controller.markReview()

            val detail = harness.sessionRepository.observe(savedId).first()
            assertNotNull(detail)
            val expectedCeiling = fixedNowMs + RetentionCalculator.DAY_MS
            assertEquals(
                "DELETE_AFTER_REVIEW deve ter teto de 24 h",
                expectedCeiling,
                detail!!.session.retentionUntilUtcMs,
            )

            harness.orchestrator.finishReview(savedId)
            assertEquals(listOf(savedId), harness.deletedAudioIds)
            assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)
        }

    @Test
    fun startSession_whileRecordingDoesNotClearCaptureBuffer() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null),
                )

            harness.controller.startCountdown(durationLimitSec = 60, bpm = 60, metronomeEnabled = false)
            finishCountdown()
            assertEquals(SessionState.RECORDING, harness.controller.snapshot.value.state)

            harness.pcmBuffer.append(PcmFrame(0L, ShortArray(160) { 1000 }, 16_000))
            assertTrue(harness.pcmBuffer.hasSamples())

            // Tentar iniciar nova sessão durante RECORDING não pode limpar o buffer.
            harness.orchestrator.startSession(durationSec = 60, bpm = 60, metronomeEnabled = false)
            testScheduler.runCurrent()
            assertTrue("Buffer não pode ser limpo durante RECORDING", harness.pcmBuffer.hasSamples())
            assertEquals(SessionState.RECORDING, harness.controller.snapshot.value.state)

            // Interrompe para RECOVER_OR_DISCARD e tenta iniciar novamente: buffer continua intacto.
            harness.controller.interrupt("Interrupção de teste")
            testScheduler.runCurrent()
            assertEquals(SessionState.RECOVER_OR_DISCARD, harness.controller.snapshot.value.state)

            harness.orchestrator.startSession(durationSec = 60, bpm = 60, metronomeEnabled = false)
            testScheduler.runCurrent()
            assertTrue("Buffer não pode ser limpo durante RECOVER_OR_DISCARD", harness.pcmBuffer.hasSamples())
            assertEquals(SessionState.RECOVER_OR_DISCARD, harness.controller.snapshot.value.state)
        }

    @Test
    fun discardDuringAnalysis_cancelsJobAndAllowsNewSession() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val tempDir = Files.createTempDirectory("pausa-test-discard").toFile()
            try {
                val asrStarted = CompletableDeferred<Unit>()
                val asrGate = CompletableDeferred<Unit>()
                val installedModel = testInstalledModel()
                val nonSilentFrame = sinePcmFrame(durationMs = 1_000, amplitude = 4_000)
                val harness =
                    createHarness(
                        testScope = this,
                        ioDispatcher = dispatcher,
                        initialPrefs =
                            UserPreferences(
                                activeModelId = installedModel.id,
                                saveTranscriptByDefault = true,
                            ),
                        initialManifests = listOf(installedModel),
                        audioStore = EncryptedPcmFileStore(tempDir, TestPassThroughCipher()),
                        audioFrames = listOf(nonSilentFrame),
                        asrOnTranscribe = { modelId, language ->
                            asrStarted.complete(Unit)
                            asrGate.await()
                            Transcript(
                                rawText = "texto lento",
                                words = emptyList(),
                                language = language,
                                modelId = modelId,
                            )
                        },
                    )

                harness.controller.startCountdown(durationLimitSec = 60, bpm = 60, metronomeEnabled = false)
                finishCountdown()
                harness.pcmBuffer.append(nonSilentFrame)

                harness.orchestrator.stopAndAnalyze()
                testScheduler.runCurrent()
                asrStarted.await()
                assertEquals(SessionState.ANALYZING, harness.controller.snapshot.value.state)

                harness.orchestrator.discardCurrentSession()
                testScheduler.runCurrent()

                assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)
                assertFalse(harness.pcmBuffer.hasSamples())
                assertFalse(harness.orchestrator.analysisState.value.isRunning)

                // Confirma que uma nova sessão pode ser iniciada normalmente.
                harness.orchestrator.startSession(durationSec = 60, bpm = 60, metronomeEnabled = false)
                finishCountdown()
                assertEquals(SessionState.RECORDING, harness.controller.snapshot.value.state)
            } finally {
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun keepIncompleteDuringAnalysis_savesInterruptedStatusAndAllowsNewSession() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val tempDir = Files.createTempDirectory("pausa-test-incomplete").toFile()
            try {
                val asrStarted = CompletableDeferred<Unit>()
                val asrGate = CompletableDeferred<Unit>()
                val installedModel = testInstalledModel()
                val nonSilentFrame = sinePcmFrame(durationMs = 1_000, amplitude = 4_000)
                val harness =
                    createHarness(
                        testScope = this,
                        ioDispatcher = dispatcher,
                        initialPrefs =
                            UserPreferences(
                                activeModelId = installedModel.id,
                                saveTranscriptByDefault = true,
                            ),
                        initialManifests = listOf(installedModel),
                        audioStore = EncryptedPcmFileStore(tempDir, TestPassThroughCipher()),
                        audioFrames = listOf(nonSilentFrame),
                        asrOnTranscribe = { modelId, language ->
                            asrStarted.complete(Unit)
                            asrGate.await()
                            Transcript(
                                rawText = "texto lento",
                                words = emptyList(),
                                language = language,
                                modelId = modelId,
                            )
                        },
                    )

                harness.controller.startCountdown(durationLimitSec = 60, bpm = 60, metronomeEnabled = false)
                finishCountdown()
                val expectedSessionId = harness.controller.snapshot.value.sessionId!!
                harness.pcmBuffer.append(nonSilentFrame)

                harness.orchestrator.stopAndAnalyze()
                testScheduler.runCurrent()
                asrStarted.await()
                assertEquals(SessionState.ANALYZING, harness.controller.snapshot.value.state)

                harness.orchestrator.keepIncompleteDuringAnalysis()
                testScheduler.runCurrent()

                assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)
                assertFalse(harness.orchestrator.analysisState.value.isRunning)

                val saved = harness.sessionRepository.observe(expectedSessionId).first()
                assertNotNull("Sessão incompleta deve ser persistida", saved)
                assertEquals(SessionStatus.INTERRUPTED, saved!!.session.status)
                assertTrue(saved.session.isAcousticOnly)
                assertNull(saved.latestTranscript)

                // Confirma que uma nova sessão pode ser iniciada normalmente.
                harness.orchestrator.startSession(durationSec = 60, bpm = 60, metronomeEnabled = false)
                finishCountdown()
                assertEquals(SessionState.RECORDING, harness.controller.snapshot.value.state)
            } finally {
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun onAppBackgrounded_interruptsRecordingAndPreservesPartialResult() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null),
                )

            harness.controller.startCountdown(durationLimitSec = 60, bpm = 60, metronomeEnabled = false)
            finishCountdown()
            assertEquals(SessionState.RECORDING, harness.controller.snapshot.value.state)

            harness.orchestrator.onAppBackgrounded()
            testScheduler.runCurrent()

            assertEquals(SessionState.RECOVER_OR_DISCARD, harness.controller.snapshot.value.state)
            assertNotNull(harness.controller.getPendingCaptureResult())
            assertEquals(
                SessionOrchestrator.BACKGROUND_INTERRUPTION_REASON,
                harness.controller.snapshot.value.interruptionReason,
            )
        }

    @Test
    fun finishReview_defaultsToSessionRepositoryDeleteAudio() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val sessionRepo = FakeSessionRepository()
            val prefsRepo =
                FakePreferencesRepository(
                    UserPreferences(
                        activeModelId = null,
                        retentionPolicy = RetentionPolicy.DELETE_AFTER_REVIEW,
                    ),
                )
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { EmptyAudioSource() },
                    countdownSeconds = 1,
                    countdownStepDelayMs = 1L,
                )
            val orchestrator =
                SessionOrchestrator(
                    scope = backgroundScope,
                    sessionController = controller,
                    sessionRepository = sessionRepo,
                    goalRepository = FakeGoalRepository(),
                    preferencesRepository = prefsRepo,
                    modelRepository = FakeModelRepository(emptyList()),
                    metricsEngine = DeterministicMetricsEngine(),
                    coach = RuleBasedCoach(),
                    sessionExporter = JsonSessionExporter(),
                    ioDispatcher = dispatcher,
                )

            orchestrator.finishReview("s-default-delete")
            assertEquals(listOf("s-default-delete"), sessionRepo.deletedAudioIds)
        }

    @Test
    fun cancelCountdown_abortsPendingStartSessionAwaitingStartupMaintenance() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val maintenanceGate = CompletableDeferred<Unit>()
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null),
                    awaitStartupMaintenance = { maintenanceGate.await() },
                )

            harness.orchestrator.startSession(
                durationSec = 60,
                bpm = 45,
                metronomeEnabled = true,
                topic = "Tema de teste",
            )
            testScheduler.runCurrent()
            assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)

            harness.orchestrator.cancelCountdown()
            testScheduler.runCurrent()

            maintenanceGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)
            assertNull(harness.controller.snapshot.value.topic)
        }

    @Test
    fun onAppBackgrounded_duringCountdownResetsControllerToIdle() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null),
                )

            harness.orchestrator.startSession(
                durationSec = 60,
                bpm = 45,
                metronomeEnabled = true,
                topic = "Apresentação",
            )
            testScheduler.runCurrent()
            assertEquals(SessionState.COUNTDOWN, harness.controller.snapshot.value.state)
            assertEquals("Apresentação", harness.controller.snapshot.value.topic)

            harness.orchestrator.onAppBackgrounded()
            testScheduler.runCurrent()

            assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)
        }

    @Test
    fun onAppBackgrounded_whileStartJobPastLastSuspensionResetsToIdleWithoutOpeningMic() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null),
                )

            var backgroundTriggeredWhileIdle = false
            harness.goalRepository.onObserveActiveAfterEmit = {
                harness.goalRepository.onObserveActiveAfterEmit = null
                backgroundTriggeredWhileIdle = harness.controller.snapshot.value.state == SessionState.IDLE
                harness.orchestrator.onAppBackgrounded()
            }

            harness.orchestrator.startSession(
                durationSec = 60,
                bpm = 45,
                metronomeEnabled = true,
                topic = "Corrida de startup",
            )
            testScheduler.runCurrent()
            finishCountdown()

            assertTrue("onAppBackgrounded deve disparar enquanto o estado ainda é IDLE", backgroundTriggeredWhileIdle)
            assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)
            assertEquals(
                "Microfone não pode abrir em background após startJob em andamento",
                0,
                harness.audioSourceOpens,
            )
        }

    @Test
    fun onAppBackgrounded_followedImmediatelyByStartSessionStartsNewSessionCleanly() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null),
                )

            harness.orchestrator.startSession(
                durationSec = 60,
                bpm = 45,
                metronomeEnabled = true,
                topic = "Primeira sessão",
            )
            testScheduler.runCurrent()
            assertEquals(SessionState.COUNTDOWN, harness.controller.snapshot.value.state)

            harness.orchestrator.onAppBackgrounded()
            harness.orchestrator.startSession(
                durationSec = 60,
                bpm = 50,
                metronomeEnabled = false,
                topic = "Nova sessão",
            )
            testScheduler.runCurrent()

            assertEquals(SessionState.COUNTDOWN, harness.controller.snapshot.value.state)
            assertEquals("Nova sessão", harness.controller.snapshot.value.topic)

            finishCountdown()
            assertEquals(SessionState.RECORDING, harness.controller.snapshot.value.state)
            assertEquals("Nova sessão", harness.controller.snapshot.value.topic)
            assertEquals(1, harness.audioSourceOpens)
        }

    @Test
    fun onAppBackgrounded_duringAnalyzingAndReviewLeavesStateUnchanged() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val tempDir = Files.createTempDirectory("pausa-test-bg-non-capture").toFile()
            try {
                val asrStarted = CompletableDeferred<Unit>()
                val asrGate = CompletableDeferred<Unit>()
                val installedModel = testInstalledModel()
                val nonSilentFrame = sinePcmFrame(durationMs = 1_000, amplitude = 4_000)
                val harness =
                    createHarness(
                        testScope = this,
                        ioDispatcher = dispatcher,
                        initialPrefs =
                            UserPreferences(
                                activeModelId = installedModel.id,
                                saveTranscriptByDefault = true,
                            ),
                        initialManifests = listOf(installedModel),
                        audioStore = EncryptedPcmFileStore(tempDir, TestPassThroughCipher()),
                        audioFrames = listOf(nonSilentFrame),
                        asrOnTranscribe = { modelId, language ->
                            asrStarted.complete(Unit)
                            asrGate.await()
                            Transcript(
                                rawText = "texto analisado",
                                words = emptyList(),
                                language = language,
                                modelId = modelId,
                            )
                        },
                    )

                harness.controller.startCountdown(durationLimitSec = 60, bpm = 60, metronomeEnabled = false)
                finishCountdown()
                harness.pcmBuffer.append(nonSilentFrame)

                harness.orchestrator.stopAndAnalyze()
                testScheduler.runCurrent()
                asrStarted.await()
                assertEquals(SessionState.ANALYZING, harness.controller.snapshot.value.state)

                harness.orchestrator.onAppBackgrounded()
                testScheduler.runCurrent()
                assertEquals(SessionState.ANALYZING, harness.controller.snapshot.value.state)

                asrGate.complete(Unit)
                testScheduler.runCurrent()
                assertEquals(SessionState.REVIEW, harness.controller.snapshot.value.state)

                harness.orchestrator.onAppBackgrounded()
                testScheduler.runCurrent()
                assertEquals(SessionState.REVIEW, harness.controller.snapshot.value.state)
            } finally {
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun discardCurrentSession_fromRecordingAndPausedClearsBufferWithoutSaving() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null),
                )

            // Descarte a partir de RECORDING
            harness.controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            finishCountdown()
            assertEquals(SessionState.RECORDING, harness.controller.snapshot.value.state)
            harness.pcmBuffer.append(sinePcmFrame(durationMs = 100, amplitude = 8_000))
            assertTrue(harness.pcmBuffer.hasSamples())

            harness.orchestrator.discardCurrentSession()
            testScheduler.runCurrent()

            assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)
            assertFalse(harness.pcmBuffer.hasSamples())
            assertTrue(
                harness.sessionRepository
                    .observeAll()
                    .first()
                    .isEmpty(),
            )

            // Descarte a partir de USER_PAUSED
            harness.controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            finishCountdown()
            harness.orchestrator.pauseSession()
            testScheduler.runCurrent()
            assertEquals(SessionState.USER_PAUSED, harness.controller.snapshot.value.state)
            harness.pcmBuffer.append(sinePcmFrame(durationMs = 100, amplitude = 8_000))
            assertTrue(harness.pcmBuffer.hasSamples())

            harness.orchestrator.discardCurrentSession()
            testScheduler.runCurrent()

            assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)
            assertFalse(harness.pcmBuffer.hasSamples())
            assertTrue(
                harness.sessionRepository
                    .observeAll()
                    .first()
                    .isEmpty(),
            )
        }

    @Test
    fun sessionRunIdleRecoveryTracker_popsToConfigOnlyAfterEnteringPreparingOrCountdown() {
        val tracker = SessionRunIdleRecoveryTracker()

        // IDLE inicial enquanto startSession aguarda startup maintenance não deve dar pop.
        assertFalse(tracker.onStateChanged(SessionState.IDLE, isOnSessionRun = true))

        // Entrou em COUNTDOWN e depois voltou para IDLE (ex.: background) -> deve retornar a SESSION_CONFIG.
        assertFalse(tracker.onStateChanged(SessionState.COUNTDOWN, isOnSessionRun = true))
        assertTrue(tracker.onStateChanged(SessionState.IDLE, isOnSessionRun = true))

        // Uma segunda emissão de IDLE não dispara pop duplicado.
        assertFalse(tracker.onStateChanged(SessionState.IDLE, isOnSessionRun = true))

        // Entrou em PREPARING -> IDLE também retorna a SESSION_CONFIG.
        assertFalse(tracker.onStateChanged(SessionState.PREPARING, isOnSessionRun = true))
        assertTrue(tracker.onStateChanged(SessionState.IDLE, isOnSessionRun = true))

        // Após avançar para RECORDING, um descarte para IDLE não deve acionar recuperação de countdown.
        assertFalse(tracker.onStateChanged(SessionState.COUNTDOWN, isOnSessionRun = true))
        assertFalse(tracker.onStateChanged(SessionState.RECORDING, isOnSessionRun = true))
        assertFalse(tracker.onStateChanged(SessionState.IDLE, isOnSessionRun = true))
    }

    @Test
    fun selectedGoal_reachesSessionCoachAndSurvivesGoalChange() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null),
                )

            harness.orchestrator.selectGoal(GoalPreset.PAUSE_BETWEEN_IDEAS)
            testScheduler.runCurrent()
            val pauseGoal = harness.goalRepository.observeActive(SessionMode.FREE_SPEECH).first()!!

            harness.orchestrator.startSession(durationSec = 60, bpm = 60, metronomeEnabled = false, topic = "Proposta")
            finishCountdown()
            assertEquals(SessionState.RECORDING, harness.controller.snapshot.value.state)
            assertEquals(pauseGoal.id, harness.controller.snapshot.value.goalId)

            // Trocar a meta durante a gravação não muda o alvo da sessão em andamento.
            val sessionId = harness.controller.snapshot.value.sessionId!!
            harness.orchestrator.selectGoal(GoalPreset.FEWER_FILLERS)
            testScheduler.runCurrent()
            assertFalse(harness.goalRepository.get(pauseGoal.id)!!.active)
            assertEquals(pauseGoal.id, harness.controller.snapshot.value.goalId)
            harness.orchestrator.stopAndAnalyze()
            testScheduler.runCurrent()
            assertEquals(
                pauseGoal.id,
                harness.sessionRepository
                    .observe(sessionId)
                    .first()!!
                    .session.goalId,
            )

            harness.orchestrator.analyzeCapture(sampleCapture("s-goal").copy(goalId = pauseGoal.id, topic = "Proposta"))
            val saved = harness.sessionRepository.observe("s-goal").first()!!
            assertEquals(pauseGoal.id, saved.session.goalId)
            assertTrue(saved.tip!!.text, saved.tip!!.text.contains("Pausar entre ideias"))

            // Repetir restaura o tema e a meta daquela sessão, não a escolhida depois.
            harness.orchestrator.setCurrentTopic("Outro tema")
            harness.orchestrator.prepareRepeat(saved.session)
            assertEquals("Proposta", harness.orchestrator.currentTopic.value)
            assertEquals(
                pauseGoal.id,
                harness.goalRepository
                    .observeActive(SessionMode.FREE_SPEECH)
                    .first()!!
                    .id,
            )

            harness.orchestrator.selectGoal(null)
            testScheduler.runCurrent()
            assertNull(harness.goalRepository.observeActive(SessionMode.FREE_SPEECH).first())
        }

    @Test
    fun deleteAllSessions_alsoRemovesGoals() =
        runTest {
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                    initialPrefs = UserPreferences(activeModelId = null),
                )
            harness.orchestrator.selectGoal(GoalPreset.PAUSE_BETWEEN_IDEAS)
            testScheduler.runCurrent()
            val goal = harness.goalRepository.observeActive(SessionMode.FREE_SPEECH).first()!!

            harness.orchestrator.deleteAllSessions()
            testScheduler.runCurrent()

            assertNull(harness.goalRepository.observeActive(SessionMode.FREE_SPEECH).first())
            assertNull(harness.goalRepository.get(goal.id))
        }

    @Test
    fun saveRevision_keepsSessionGoalInCoachTip() =
        runTest {
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                    initialPrefs = UserPreferences(activeModelId = null),
                )
            harness.orchestrator.selectGoal(GoalPreset.PACE_IN_RANGE)
            testScheduler.runCurrent()
            val goalId =
                harness.goalRepository
                    .observeActive(SessionMode.FREE_SPEECH)
                    .first()!!
                    .id
            harness.orchestrator.analyzeCapture(sampleCapture("s-rev").copy(goalId = goalId))

            harness.orchestrator.saveRevision("s-rev", List(150) { "teste" }.joinToString(" "), emptyList())

            val tip =
                harness.sessionRepository
                    .observe("s-rev")
                    .first()!!
                    .tip!!
            assertTrue(tip.text, tip.text.contains("ficou acima da sua meta"))
            assertTrue(tip.evidenceRefsJson.contains(goalId))
        }

    @Test
    fun startSession_waitsForGoalChosenJustBefore() =
        runTest {
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                    initialPrefs = UserPreferences(activeModelId = null),
                )
            harness.goalRepository.activateDelayMs = 5L
            harness.orchestrator.selectGoal(GoalPreset.PACE_IN_RANGE)
            harness.orchestrator.selectGoal(GoalPreset.PAUSE_BETWEEN_IDEAS)
            harness.orchestrator.startSession(durationSec = 60, bpm = 60, metronomeEnabled = false)
            testScheduler.advanceTimeBy(30L)
            testScheduler.runCurrent()

            val goalId = harness.controller.snapshot.value.goalId!!
            assertEquals(GoalPreset.PAUSE_BETWEEN_IDEAS, GoalPreset.of(harness.goalRepository.get(goalId)))
        }

    @Test
    fun prepareRepeat_withoutSessionGoalKeepsCurrentChoice() =
        runTest {
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                    initialPrefs = UserPreferences(activeModelId = null),
                )
            harness.orchestrator.analyzeCapture(sampleCapture("s-sem-meta"))
            harness.orchestrator.selectGoal(GoalPreset.PAUSE_BETWEEN_IDEAS)
            testScheduler.runCurrent()
            val chosen = harness.goalRepository.observeActive(SessionMode.FREE_SPEECH).first()!!

            harness.orchestrator.prepareRepeat(
                harness.sessionRepository
                    .observe("s-sem-meta")
                    .first()!!
                    .session,
            )
            assertEquals(
                chosen.id,
                harness.goalRepository
                    .observeActive(SessionMode.FREE_SPEECH)
                    .first()!!
                    .id,
            )
        }

    @Test
    fun saveRevision_onAcousticSessionDoesNotInvalidatePauseGoal() =
        runTest {
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                    initialPrefs = UserPreferences(activeModelId = null),
                )
            harness.orchestrator.selectGoal(GoalPreset.PAUSE_BETWEEN_IDEAS)
            testScheduler.runCurrent()
            val goal = harness.goalRepository.observeActive(SessionMode.FREE_SPEECH).first()!!
            harness.orchestrator.analyzeCapture(sampleCapture("s-ac").copy(goalId = goal.id))
            val before = harness.sessionRepository.observe("s-ac").first()!!

            harness.orchestrator.saveRevision("s-ac", "  ", emptyList())
            assertEquals(before, harness.sessionRepository.observe("s-ac").first())

            harness.orchestrator.saveRevision("s-ac", "só cinco palavras digitadas aqui", emptyList())
            val after = harness.sessionRepository.observe("s-ac").first()!!
            assertNotNull(after.latestTranscript)
            val result = goal.evaluate(after.session.qualityState, after.session.speechMs, after.metrics)
            assertEquals(GoalStatus.MET, result.status)
            assertTrue(after.tip!!.text, after.tip!!.text.contains("dentro da meta"))
        }

    @Test
    fun saveRevision_detectsFillersInTypedTextInsteadOfReportingZero() =
        runTest {
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = StandardTestDispatcher(testScheduler),
                    initialPrefs = UserPreferences(activeModelId = null),
                )
            harness.orchestrator.selectGoal(GoalPreset.FEWER_FILLERS)
            testScheduler.runCurrent()
            val goal = harness.goalRepository.observeActive(SessionMode.FREE_SPEECH).first()!!
            harness.orchestrator.analyzeCapture(sampleCapture("s-mul").copy(goalId = goal.id))

            suspend fun saved() = harness.sessionRepository.observe("s-mul").first()!!

            suspend fun evaluation() = saved().let { goal.evaluate(it.session.qualityState, it.session.speechMs, it.metrics) }

            // Sessão acústica: a tela não tem candidatos e envia lista vazia.
            val filler = List(30) { "palavra" }.joinToString(" ")
            harness.orchestrator.saveRevision("s-mul", "né $filler hum", emptyList())
            assertEquals(listOf("né", "hum"), saved().fillers.map { it.label })
            assertEquals(GoalStatus.ABOVE, evaluation().status)
            assertEquals(4.0, evaluation().value!!, 0.0)
            assertTrue(evaluation().isEstimate)
            assertTrue(saved().tip!!.text, saved().tip!!.text.contains("apareceu 1 vez como candidato"))

            // Salvar de novo com a lista antiga e vazia não zera as muletas nem o rótulo de estimativa.
            harness.orchestrator.saveRevision("s-mul", "né $filler hum", emptyList())
            assertEquals(4.0, evaluation().value!!, 0.0)
            assertTrue(evaluation().isEstimate)

            // Nova edição: a rejeição do usuário continua e a muleta acrescentada é contada.
            val rejected =
                saved().fillers.map {
                    if (it.label == "né") it.copy(state = FillerState.REJECTED, source = FillerSource.USER) else it
                }
            harness.orchestrator.saveRevision("s-mul", "né $filler hum tipo", rejected)
            assertEquals(
                listOf("né" to FillerState.REJECTED, "hum" to FillerState.CANDIDATE, "tipo" to FillerState.CANDIDATE),
                saved().fillers.map { it.label to it.state },
            )
            assertEquals(4.0, evaluation().value!!, 0.0)

            // Só a classificação muda: vale exatamente o que o usuário decidiu.
            harness.orchestrator.saveRevision(
                "s-mul",
                "né $filler hum tipo",
                saved().fillers.map { it.copy(state = FillerState.REJECTED, source = FillerSource.USER) },
            )
            assertEquals(GoalStatus.MET, evaluation().status)
            assertEquals(0.0, evaluation().value!!, 0.0)
        }

    private fun TestScope.finishCountdown() {
        testScheduler.advanceTimeBy(10L)
        testScheduler.runCurrent()
    }

    private fun sampleCapture(sessionId: String): SessionCaptureResult =
        SessionCaptureResult(
            sessionId = sessionId,
            durationActiveMs = 30_000L,
            totalSamples = 480_000L,
            sampleRate = 16_000,
            segments = listOf(CaptureSegment("seg-1", sessionId, 0L, 30_000L, 0L, "BUILTIN_MIC")),
            speechIntervals = listOf(Interval(0L, 10_000L), Interval(12_000L, 25_000L)),
            audioQuality =
                AudioQualityMetrics(
                    rmsDbfs = -18.0,
                    clippingRatio = 0.0,
                    droppedFrames = 0,
                    isSilent = false,
                    isNoisy = false,
                    qualityState = QualityState.GOOD,
                    sampleCount = 480_000L,
                ),
            droppedFrames = 0,
            topic = "Teste",
            goalId = null,
            route = "BUILTIN_MIC",
        )

    @Test
    fun stopAndAnalyze_failureTransitionsToTypedFailedStateAndRetryRecovers() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val tempDir = Files.createTempDirectory("pausa-retry-test").toFile()
            var shouldFailAsr = true
            try {
                val audioStore = EncryptedPcmFileStore(rootDir = tempDir, cipher = TestPassThroughCipher())
                val installedModel = testInstalledModel()
                val voiceFrame = sinePcmFrame(durationMs = 1_500, amplitude = 8_000)
                val harness =
                    createHarness(
                        testScope = this,
                        ioDispatcher = dispatcher,
                        initialPrefs =
                            UserPreferences(
                                activeModelId = installedModel.id,
                                saveTranscriptByDefault = true,
                            ),
                        initialManifests = listOf(installedModel),
                        audioStore = audioStore,
                        audioFrames = listOf(voiceFrame),
                        asrOnTranscribe = { modelId, language ->
                            if (shouldFailAsr) {
                                error("erro interno simulado com texto sensível que não deve vazar")
                            }
                            Transcript(
                                rawText = "recuperação concluída com sucesso",
                                words = emptyList(),
                                language = language,
                                modelId = modelId,
                            )
                        },
                    )

                harness.controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
                finishCountdown()
                harness.pcmBuffer.append(voiceFrame)
                assertEquals(SessionState.RECORDING, harness.controller.snapshot.value.state)

                harness.orchestrator.stopAndAnalyze()
                testScheduler.runCurrent()

                val failedPhase = harness.orchestrator.analysisState.value.phase
                assertTrue("Deve expor AnalysisPhase.Failed", failedPhase is AnalysisPhase.Failed)
                val failed = failedPhase as AnalysisPhase.Failed
                assertFalse(failed.isAcousticFallbackFailure)
                assertFalse(
                    "Mensagem de erro nunca deve vazar detalhes internos brutos",
                    failed.errorMessage.contains("texto sensível"),
                )
                assertFalse(harness.orchestrator.analysisState.value.isRunning)

                shouldFailAsr = false
                harness.orchestrator.retryAnalysis()
                testScheduler.runCurrent()

                val completedPhase = harness.orchestrator.analysisState.value.phase
                assertTrue("Retry deve concluir análise", completedPhase is AnalysisPhase.Completed)
                assertEquals(SessionState.REVIEW, harness.controller.snapshot.value.state)
                val savedId = (completedPhase as AnalysisPhase.Completed).sessionId
                val detail = harness.sessionRepository.observe(savedId).first()
                assertNotNull(detail)
                assertEquals("recuperação concluída com sucesso", detail!!.latestTranscript?.rawText)
            } finally {
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun switchToAcousticOnlyDuringAnalysis_recoversAfterTranscriptionFailure() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val tempDir = Files.createTempDirectory("pausa-acoustic-recover-test").toFile()
            try {
                val audioStore = EncryptedPcmFileStore(rootDir = tempDir, cipher = TestPassThroughCipher())
                val installedModel = testInstalledModel()
                val voiceFrame = sinePcmFrame(durationMs = 1_500, amplitude = 8_000)
                val harness =
                    createHarness(
                        testScope = this,
                        ioDispatcher = dispatcher,
                        initialPrefs =
                            UserPreferences(
                                activeModelId = installedModel.id,
                                saveTranscriptByDefault = true,
                            ),
                        initialManifests = listOf(installedModel),
                        audioStore = audioStore,
                        audioFrames = listOf(voiceFrame),
                        asrOnTranscribe = { _, _ -> error("falha ASR") },
                    )

                harness.controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
                finishCountdown()
                harness.pcmBuffer.append(voiceFrame)

                harness.orchestrator.stopAndAnalyze()
                testScheduler.runCurrent()
                assertTrue(harness.orchestrator.analysisState.value.phase is AnalysisPhase.Failed)

                harness.orchestrator.switchToAcousticOnlyDuringAnalysis()
                testScheduler.runCurrent()

                val completedPhase = harness.orchestrator.analysisState.value.phase
                assertTrue(completedPhase is AnalysisPhase.Completed)
                assertEquals(SessionState.REVIEW, harness.controller.snapshot.value.state)
                val detail = harness.sessionRepository.observe((completedPhase as AnalysisPhase.Completed).sessionId).first()
                assertNotNull(detail)
                assertTrue(detail!!.session.isAcousticOnly)
            } finally {
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun switchToAcousticOnlyDuringAnalysis_catchesThrowableAndMarksAcousticFallbackFailure() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val failingRepo =
                object : SessionRepository {
                    override fun observeAll(): Flow<List<Session>> = emptyFlow()

                    override fun observeSummaries(): Flow<List<SessionSummary>> = emptyFlow()

                    override fun observe(id: String): Flow<SessionDetail?> = emptyFlow()

                    override suspend fun commit(
                        session: Session,
                        report: AnalysisReport?,
                        transcript: TranscriptRevision?,
                        segments: List<CaptureSegment>,
                        audioAsset: AudioAsset?,
                    ) {
                        error("falha de persistência simulada")
                    }

                    override suspend fun updateTranscriptRevision(
                        sessionId: String,
                        editedText: String,
                        fillers: List<FillerEvent>,
                        recalculatedReport: AnalysisReport,
                    ) = Unit

                    override suspend fun delete(id: String) = Unit

                    override suspend fun deleteAudio(sessionId: String) = Unit

                    override suspend fun deleteAll() = Unit

                    override suspend fun cleanupPendingDeletes() = Unit
                }
            val voiceFrame = sinePcmFrame(durationMs = 1_500, amplitude = 8_000)
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { StaticAudioSource(listOf(voiceFrame)) },
                    countdownSeconds = 1,
                    countdownStepDelayMs = 1L,
                )
            val orchestrator =
                SessionOrchestrator(
                    scope = backgroundScope,
                    sessionController = controller,
                    sessionRepository = failingRepo,
                    goalRepository = FakeGoalRepository(),
                    preferencesRepository = FakePreferencesRepository(UserPreferences(activeModelId = null)),
                    modelRepository = FakeModelRepository(emptyList()),
                    metricsEngine = DeterministicMetricsEngine(),
                    coach = RuleBasedCoach(),
                    sessionExporter = JsonSessionExporter(),
                    ioDispatcher = dispatcher,
                )

            controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            finishCountdown()
            orchestrator.stopAndAnalyze()
            testScheduler.runCurrent()
            assertTrue(orchestrator.analysisState.value.phase is AnalysisPhase.Failed)

            orchestrator.switchToAcousticOnlyDuringAnalysis()
            testScheduler.runCurrent()

            val phase = orchestrator.analysisState.value.phase
            assertTrue(phase is AnalysisPhase.Failed)
            assertTrue((phase as AnalysisPhase.Failed).isAcousticFallbackFailure)
            assertFalse(orchestrator.analysisState.value.isRunning)
        }

    @Test
    fun analyzePartialInterrupted_resetsToIdleWhenNoPendingCapture() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val harness =
                createHarness(
                    testScope = this,
                    ioDispatcher = dispatcher,
                    initialPrefs = UserPreferences(activeModelId = null),
                )

            harness.orchestrator.analyzePartialInterrupted()
            advanceUntilIdle()

            assertEquals(SessionState.IDLE, harness.controller.snapshot.value.state)
            assertEquals(AnalysisPhase.Idle, harness.orchestrator.analysisState.value.phase)
        }

    private fun testInstalledModel(): ModelManifest =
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

    private class Harness(
        val orchestrator: SessionOrchestrator,
        val sessionRepository: FakeSessionRepository,
        val goalRepository: FakeGoalRepository,
        val controller: SessionController,
        val pcmBuffer: PcmCaptureBuffer,
        val deletedAudioIds: MutableList<String> = mutableListOf(),
        var asrCalls: Int = 0,
        var audioSourceOpens: Int = 0,
    )

    private fun sinePcmFrame(
        durationMs: Int,
        amplitude: Int,
        sampleRate: Int = 16_000,
    ): PcmFrame {
        val count = sampleRate * durationMs / 1_000
        val samples =
            ShortArray(count) { i ->
                (kotlin.math.sin(2.0 * kotlin.math.PI * 440.0 * i / sampleRate) * amplitude).toInt().toShort()
            }
        return PcmFrame(startSample = 0L, samples = samples, rate = sampleRate)
    }

    private fun createHarness(
        testScope: TestScope,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher,
        initialPrefs: UserPreferences,
        initialManifests: List<ModelManifest> = emptyList(),
        audioStore: EncryptedPcmFileStore? = null,
        audioFrames: List<PcmFrame> = emptyList(),
        asrOnTranscribe: (suspend (modelId: String, language: String) -> Transcript)? = null,
        awaitStartupMaintenance: suspend () -> Unit = {},
    ): Harness {
        val sessionRepo = FakeSessionRepository()
        val goalRepo = FakeGoalRepository()
        val prefsRepo = FakePreferencesRepository(initialPrefs)
        val modelRepo = FakeModelRepository(initialManifests)
        val pcmBuffer = PcmCaptureBuffer()
        val deletedAudioIds = mutableListOf<String>()
        lateinit var harness: Harness
        val controller =
            SessionController(
                scope = testScope.backgroundScope,
                audioSourceFactory = {
                    harness.audioSourceOpens++
                    if (audioFrames.isEmpty()) EmptyAudioSource() else StaticAudioSource(audioFrames)
                },
                countdownSeconds = 1,
                countdownStepDelayMs = 1L,
            )
        val orchestrator =
            SessionOrchestrator(
                scope = testScope.backgroundScope,
                sessionController = controller,
                sessionRepository = sessionRepo,
                goalRepository = goalRepo,
                preferencesRepository = prefsRepo,
                modelRepository = modelRepo,
                metricsEngine = DeterministicMetricsEngine(),
                coach = RuleBasedCoach(),
                sessionExporter =
                    JsonSessionExporter(
                        clock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC),
                        eventIdFactory = { "11111111-1111-4111-8111-111111111111" },
                    ),
                pcmBuffer = pcmBuffer,
                audioStore = audioStore,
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
                            return if (asrOnTranscribe != null) {
                                asrOnTranscribe(modelId, language)
                            } else {
                                Transcript(
                                    rawText = "texto sintético",
                                    words = emptyList(),
                                    language = language,
                                    modelId = modelId,
                                )
                            }
                        }

                        override fun cancel() = Unit
                    }
                },
                clock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC),
                ioDispatcher = ioDispatcher,
                deleteAudio = { id -> deletedAudioIds += id },
                awaitStartupMaintenance = awaitStartupMaintenance,
            )
        harness =
            Harness(
                orchestrator = orchestrator,
                sessionRepository = sessionRepo,
                goalRepository = goalRepo,
                controller = controller,
                pcmBuffer = pcmBuffer,
                deletedAudioIds = deletedAudioIds,
            )
        return harness
    }

    private class TestPassThroughCipher : PayloadCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = ByteArray(12) + plaintext

        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext.copyOfRange(12, ciphertext.size)
    }

    private class EmptyAudioSource : AudioSource {
        override fun frames(): Flow<PcmFrame> = emptyFlow()

        override suspend fun stop() = Unit
    }

    private class StaticAudioSource(
        private val items: List<PcmFrame>,
    ) : AudioSource {
        override fun frames(): Flow<PcmFrame> = kotlinx.coroutines.flow.flowOf(*items.toTypedArray())

        override suspend fun stop() = Unit
    }

    private class FakePreferencesRepository(
        initial: UserPreferences,
    ) : PreferencesRepository {
        private val state = MutableStateFlow(initial)

        override fun observe(): Flow<UserPreferences> = state

        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            state.value = transform(state.value)
        }
    }

    private class FakeModelRepository(
        initial: List<ModelManifest>,
    ) : ModelRepository {
        private val state = MutableStateFlow(initial)

        override fun observeManifests(): Flow<List<ModelManifest>> = state

        override suspend fun verifyAndInstall(
            manifest: ModelManifest,
            filePath: String,
        ): Result<ModelManifest> = Result.success(manifest.copy(installState = ModelInstallState.INSTALLED, localPath = filePath))

        override suspend fun removeModel(id: String) {
            state.value = state.value.filterNot { it.id == id }
        }
    }

    private class FakeGoalRepository : GoalRepository {
        private val goals = MutableStateFlow<Map<String, TrainingGoal>>(emptyMap())

        var onObserveActiveAfterEmit: (() -> Unit)? = null

        override fun observeActive(mode: SessionMode): Flow<TrainingGoal?> {
            val hook = onObserveActiveAfterEmit
            if (hook == null) {
                return goals.map { all -> all.values.firstOrNull { it.mode == mode && it.active } }
            }
            return object : Flow<TrainingGoal?> {
                override suspend fun collect(collector: FlowCollector<TrainingGoal?>) {
                    val active = goals.value.values.firstOrNull { it.mode == mode && it.active }
                    try {
                        collector.emit(active)
                    } finally {
                        hook()
                    }
                }
            }
        }

        override suspend fun get(id: String): TrainingGoal? = goals.value[id]

        var activateDelayMs = 0L

        override suspend fun activate(goal: TrainingGoal) {
            kotlinx.coroutines.delay(activateDelayMs)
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

    private class FakeSessionRepository : SessionRepository {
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
                                    .firstOrNull { it.key == MetricKey.WPM_GLOBAL && it.state != MetricState.UNAVAILABLE }
                                    ?.value,
                            pauseMedianMs =
                                detail.metrics
                                    .firstOrNull { it.key == MetricKey.PAUSE_MEDIAN_MS && it.state != MetricState.UNAVAILABLE }
                                    ?.value,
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
            val detail =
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
            val updated =
                current.copy(
                    session =
                        current.session.copy(
                            revision = nextRev,
                            speechMs = recalculatedReport.speechMs,
                            qualityState = recalculatedReport.qualityState,
                            metricsVersion = recalculatedReport.metricsVersion,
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
            details.value = details.value + (sessionId to updated)
        }

        val deletedAudioIds = mutableListOf<String>()

        override suspend fun delete(id: String) {
            details.value = details.value - id
        }

        override suspend fun deleteAudio(sessionId: String) {
            deletedAudioIds += sessionId
            val current = details.value[sessionId] ?: return
            details.value = details.value + (
                sessionId to
                    current.copy(
                        session = current.session.copy(audioId = null),
                        audioAsset = null,
                    )
            )
        }

        override suspend fun deleteAll() {
            details.value = emptyMap()
        }

        override suspend fun cleanupPendingDeletes() = Unit
    }
}
