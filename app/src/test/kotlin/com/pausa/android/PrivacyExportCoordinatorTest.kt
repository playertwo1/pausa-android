package com.pausa.android

import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.domain.port.SessionExporter
import com.pausa.android.core.domain.port.SessionRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PrivacyExportCoordinatorTest {
    @Test
    fun generateExportPreview_returnsNullWithErrorWhenRepositoryIsEmpty() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = InMemorySessionRepository()
            val coordinator =
                PrivacyExportCoordinator(
                    scope = this,
                    sessionRepository = repo,
                    goalRepository = InMemoryGoalRepository(),
                    sessionExporter = FakeSessionExporter(),
                    ioDispatcher = dispatcher,
                )

            val result = coordinator.generateExportPreview()
            assertNull(result)
            assertFalse(coordinator.privacyExportState.value.isGeneratingPreview)
            assertEquals(
                "Nenhuma sessão disponível para exportar.",
                coordinator.privacyExportState.value.errorMessage,
            )
        }

    @Test
    fun authorizeExport_reusesCachedPreviewWhenFlagMatchesAndSetsStatusMessage() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo = InMemorySessionRepository().apply { seedSession("s-1") }
            val exporter = FakeSessionExporter()
            val coordinator =
                PrivacyExportCoordinator(
                    scope = this,
                    sessionRepository = repo,
                    goalRepository = InMemoryGoalRepository(),
                    sessionExporter = exporter,
                    ioDispatcher = dispatcher,
                )

            val preview = coordinator.generateExportPreview(includeTranscript = false)
            assertNotNull(preview)
            assertEquals(1, exporter.calls)

            val authorized = coordinator.authorizeExport(includeTranscript = false)
            assertEquals(preview, authorized)
            assertEquals(1, exporter.calls)
            assertEquals(
                "Resumo pronto para compartilhamento.",
                coordinator.privacyExportState.value.statusMessage,
            )

            // Toggling flag invalidates cached preview and forces regeneration on next authorize.
            coordinator.toggleIncludeTranscript(true)
            assertNull(coordinator.privacyExportState.value.exportPreviewJson)

            val optInAuthorized = coordinator.authorizeExport(includeTranscript = true)
            assertNotNull(optInAuthorized)
            assertEquals(2, exporter.calls)
            assertTrue(optInAuthorized!!.contains("includeTranscript=true"))
        }

    @Test
    fun deleteSessionAndDeleteAllSessions_updateRepositoryAndClearPreview() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo =
                InMemorySessionRepository().apply {
                    seedSession("s-1")
                    seedSession("s-2")
                }
            val goalRepo = InMemoryGoalRepository()
            val coordinator =
                PrivacyExportCoordinator(
                    scope = this,
                    sessionRepository = repo,
                    goalRepository = goalRepo,
                    sessionExporter = FakeSessionExporter(),
                    ioDispatcher = dispatcher,
                )

            coordinator.generateExportPreview()
            assertNotNull(coordinator.privacyExportState.value.exportPreviewJson)

            coordinator.deleteSession("s-1")
            advanceUntilIdle()
            assertEquals(listOf("s-1"), repo.deletedIds)

            coordinator.deleteAllSessions()
            advanceUntilIdle()
            assertTrue(repo.deleteAllCalled)
            assertTrue(goalRepo.deleteAllCalled)
            assertNull(coordinator.privacyExportState.value.exportPreviewJson)
            assertFalse(coordinator.privacyExportState.value.isDeletingAll)
            assertEquals(
                "Sessões e metas locais foram removidas.",
                coordinator.privacyExportState.value.statusMessage,
            )
            assertEquals(
                "Sessões e metas locais foram removidas.",
                coordinator.privacyExportState.value.deleteStatusMessage,
            )

            coordinator.dismissDeleteFeedback()
            assertNull(coordinator.privacyExportState.value.deleteStatusMessage)

            coordinator.generateExportPreview()
            assertNotNull(coordinator.privacyExportState.value.exportErrorMessage)
            coordinator.clearTransientMessages()
            assertNull(coordinator.privacyExportState.value.exportErrorMessage)
            assertNull(coordinator.privacyExportState.value.exportStatusMessage)
            assertNull(coordinator.privacyExportState.value.deleteStatusMessage)
            assertNull(coordinator.privacyExportState.value.deleteErrorMessage)
        }

    @Test
    fun selectSessionAndGenerateExportPreview_exportsSelectedSessionAndPopulatesMetadata() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val repo =
                InMemorySessionRepository().apply {
                    seedSession(id = "s-older", createdAtUtcMs = 1_000L, modelId = "whisper-tiny-pt", isAcousticOnly = false)
                    seedSession(id = "s-newer", createdAtUtcMs = 2_000L, modelId = null, isAcousticOnly = true)
                }
            val coordinator =
                PrivacyExportCoordinator(
                    scope = this,
                    sessionRepository = repo,
                    goalRepository = InMemoryGoalRepository(),
                    sessionExporter = FakeSessionExporter(),
                    ioDispatcher = dispatcher,
                )

            coordinator.refreshAvailableSessions()
            advanceUntilIdle()
            assertEquals(
                listOf("s-newer", "s-older"),
                coordinator.privacyExportState.value.availableSessions
                    .map { it.sessionId },
            )
            assertEquals("s-newer", coordinator.privacyExportState.value.selectedSessionId)

            coordinator.selectSession("s-older")
            assertEquals("s-older", coordinator.privacyExportState.value.selectedSessionId)

            val preview = coordinator.generateExportPreview(includeTranscript = false)
            assertTrue(preview!!.contains("\"sessionId\":\"s-older\""))
            val metadata = coordinator.privacyExportState.value.exportSummaryMetadata
            assertNotNull(metadata)
            assertEquals("s-older", metadata!!.sessionId)
            assertEquals("Fala livre", metadata.modeLabel)
            assertEquals("Voz Compacta (PT-BR)", metadata.modelDisplayName)
            assertFalse(metadata.includesTranscript)
        }

    private class FakeSessionExporter : SessionExporter {
        var calls = 0

        override fun exportSummaryJson(
            detail: SessionDetail,
            includeTranscript: Boolean,
        ): String {
            calls++
            return "{\"sessionId\":\"${detail.session.id}\",\"includeTranscript=$includeTranscript\"}"
        }
    }

    private class InMemorySessionRepository : SessionRepository {
        private val details = MutableStateFlow<Map<String, SessionDetail>>(emptyMap())
        val deletedIds = mutableListOf<String>()
        var deleteAllCalled = false

        fun seedSession(
            id: String,
            createdAtUtcMs: Long = 1_000L,
            modelId: String? = null,
            isAcousticOnly: Boolean = true,
        ) {
            val session =
                Session(
                    id = id,
                    createdAtUtcMs = createdAtUtcMs,
                    mode = SessionMode.FREE_SPEECH,
                    durationActiveMs = 10_000L,
                    speechMs = 5_000L,
                    status = SessionStatus.SAVED,
                    modelId = modelId,
                    metricsVersion = "1.0.0",
                    qualityState = QualityState.GOOD,
                    isAcousticOnly = isAcousticOnly,
                )
            details.value = details.value + (
                id to
                    SessionDetail(
                        session = session,
                        audioAsset = null,
                        segments = emptyList(),
                        latestTranscript = null,
                        speechIntervals = emptyList(),
                        metrics = emptyList(),
                        fillers = emptyList(),
                        tip = null,
                    )
            )
        }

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
        ) = Unit

        override suspend fun updateTranscriptRevision(
            sessionId: String,
            editedText: String,
            fillers: List<FillerEvent>,
            recalculatedReport: AnalysisReport,
        ) = Unit

        override suspend fun delete(id: String) {
            deletedIds += id
            details.value = details.value - id
        }

        override suspend fun deleteAudio(sessionId: String) = Unit

        override suspend fun deleteAll() {
            deleteAllCalled = true
            details.value = emptyMap()
        }

        override suspend fun cleanupPendingDeletes() = Unit
    }

    private class InMemoryGoalRepository : GoalRepository {
        var deleteAllCalled = false

        override fun observeActive(mode: SessionMode): Flow<TrainingGoal?> = MutableStateFlow(null)

        override suspend fun get(id: String): TrainingGoal? = null

        override suspend fun activate(goal: TrainingGoal) = Unit

        override suspend fun clearActive(mode: SessionMode) = Unit

        override suspend fun deleteAll() {
            deleteAllCalled = true
        }
    }
}
