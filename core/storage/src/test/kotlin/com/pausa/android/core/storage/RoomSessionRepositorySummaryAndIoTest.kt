package com.pausa.android.core.storage

import androidx.room.InvalidationTracker
import com.pausa.android.core.domain.model.InputType
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.storage.crypto.InMemoryAesGcmCipher
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.db.AudioAssetEntity
import com.pausa.android.core.storage.db.CaptureSegmentEntity
import com.pausa.android.core.storage.db.CoachTipEntity
import com.pausa.android.core.storage.db.FillerEventEntity
import com.pausa.android.core.storage.db.MetricEntity
import com.pausa.android.core.storage.db.PausaDao
import com.pausa.android.core.storage.db.PausaDatabase
import com.pausa.android.core.storage.db.SessionAudioRefRow
import com.pausa.android.core.storage.db.SessionEntity
import com.pausa.android.core.storage.db.SessionSummaryRow
import com.pausa.android.core.storage.db.SpeechIntervalEntity
import com.pausa.android.core.storage.db.TrainingGoalEntity
import com.pausa.android.core.storage.db.TranscriptRevisionEntity
import com.pausa.android.core.storage.db.WordTokenEntity
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.repository.RoomSessionRepository
import com.pausa.android.core.storage.repository.SensitiveTextCodec
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class RoomSessionRepositorySummaryAndIoTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `observeSummaries nao toca tabelas criptografadas nem chama decrypt e executa em IO`() =
        runBlocking {
            val trackingCipher = TrackingCipher(InMemoryAesGcmCipher())
            val dao =
                FakePausaDao(
                    summaryRows =
                        listOf(
                            SessionSummaryRow(
                                session = sampleSessionEntity(id = "s-latest", createdAtUtcMs = 2_000L),
                                wpmGlobal = 145.0,
                                pauseMedianMs = 390.0,
                            ),
                            SessionSummaryRow(
                                session = sampleSessionEntity(id = "s-older", createdAtUtcMs = 1_000L, isAcousticOnly = true),
                                wpmGlobal = null,
                                pauseMedianMs = 510.0,
                            ),
                        ),
                )
            val ioExecutor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "pausa-io-test") }
            try {
                val repo =
                    RoomSessionRepository(
                        database = FakePausaDatabase(dao),
                        audioStore = EncryptedPcmFileStore(tempFolder.newFolder("audio-summary"), trackingCipher),
                        cipher = trackingCipher,
                        ioDispatcher = ioExecutor.asCoroutineDispatcher(),
                    )

                val summaries = repo.observeSummaries().first()

                assertEquals(2, summaries.size)
                assertEquals("s-latest", summaries[0].session.id)
                assertEquals(145.0, summaries[0].wpmGlobal)
                assertEquals(390.0, summaries[0].pauseMedianMs)
                assertEquals("s-older", summaries[1].session.id)
                assertNull(summaries[1].wpmGlobal)
                assertEquals(510.0, summaries[1].pauseMedianMs)

                assertEquals(0, trackingCipher.decryptCount.get())
                assertEquals(0, dao.observeLatestTranscriptCalls.get())
                assertEquals(0, dao.observeWordsCalls.get())
                assertEquals(1, dao.summaryQueryThreads.size)
                assertTrue(
                    "Esperado thread pausa-io-test, recebido ${dao.summaryQueryThreads}",
                    dao.summaryQueryThreads.single().startsWith("pausa-io-test"),
                )

                repo.observeAll().first()
                assertEquals(1, dao.sessionsQueryThreads.size)
                assertTrue(
                    "Esperado thread pausa-io-test, recebido ${dao.sessionsQueryThreads}",
                    dao.sessionsQueryThreads.single().startsWith("pausa-io-test"),
                )
            } finally {
                ioExecutor.shutdownNow()
            }
        }

    @Test
    fun `observe decifra transcricao e palavras em Dispatchers IO fora da thread coletora`() =
        runBlocking {
            val delegate = InMemoryAesGcmCipher()
            val codec = SensitiveTextCodec(delegate)
            val trackingCipher = TrackingCipher(delegate)
            val session = sampleSessionEntity(id = "s-detail")
            val transcript =
                TranscriptRevisionEntity(
                    id = "tr-1",
                    sessionId = session.id,
                    revision = 1,
                    origin = TranscriptOrigin.ASR_AUTO,
                    rawTextEncrypted = codec.seal("ola mundo"),
                    modelId = "whisper-tiny",
                    createdAtUtcMs = 2_000L,
                )
            val words =
                listOf(
                    WordTokenEntity(
                        id = 1L,
                        transcriptId = transcript.id,
                        position = 0,
                        textEncrypted = codec.seal("ola"),
                        startMs = 0L,
                        endMs = 400L,
                        confidence = 0.95f,
                        timestampQuality = TimestampQuality.EXACT,
                    ),
                    WordTokenEntity(
                        id = 2L,
                        transcriptId = transcript.id,
                        position = 1,
                        textEncrypted = codec.seal("mundo"),
                        startMs = 500L,
                        endMs = 900L,
                        confidence = 0.92f,
                        timestampQuality = TimestampQuality.EXACT,
                    ),
                )
            val dao =
                FakePausaDao(
                    sessionById = mapOf(session.id to session),
                    transcriptBySession = mapOf(session.id to transcript),
                    wordsByTranscript = mapOf(transcript.id to words),
                )
            val collectorThreadName = Thread.currentThread().name

            val repo =
                RoomSessionRepository(
                    database = FakePausaDatabase(dao),
                    audioStore = EncryptedPcmFileStore(tempFolder.newFolder("audio-detail"), trackingCipher),
                    cipher = trackingCipher,
                )

            val detail = repo.observe(session.id).first()

            assertNotNull(detail)
            assertEquals("ola mundo", detail?.latestTranscript?.rawText)
            assertEquals(listOf("ola", "mundo"), detail?.latestTranscript?.words?.map { it.text })
            assertEquals(3, trackingCipher.decryptCount.get())
            assertTrue(trackingCipher.decryptThreads.isNotEmpty())
            trackingCipher.decryptThreads.forEach { threadName ->
                assertNotEquals(
                    "Decifragem não deve rodar na thread coletora ($collectorThreadName)",
                    collectorThreadName,
                    threadName,
                )
            }
        }

    private fun sampleSessionEntity(
        id: String,
        createdAtUtcMs: Long = 1_700_000_000_000L,
        isAcousticOnly: Boolean = false,
    ): SessionEntity =
        SessionEntity(
            id = id,
            createdAtUtcMs = createdAtUtcMs,
            mode = SessionMode.FREE_SPEECH,
            topic = null,
            goalId = null,
            durationActiveMs = 180_000L,
            speechMs = 120_000L,
            status = SessionStatus.SAVED,
            inputType = InputType.MICROPHONE,
            language = "pt-BR",
            modelId = "whisper-tiny",
            metricsVersion = "1.0.0",
            qualityState = QualityState.GOOD,
            audioId = null,
            revision = 1,
            retentionUntilUtcMs = null,
            isAcousticOnly = isAcousticOnly,
        )

    private class TrackingCipher(
        private val delegate: PayloadCipher,
    ) : PayloadCipher {
        val decryptCount = AtomicInteger(0)
        val decryptThreads = CopyOnWriteArrayList<String>()

        override fun encrypt(plaintext: ByteArray): ByteArray = delegate.encrypt(plaintext)

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            decryptCount.incrementAndGet()
            decryptThreads.add(Thread.currentThread().name)
            return delegate.decrypt(ciphertext)
        }
    }

    private class FakePausaDatabase(
        private val fakeDao: PausaDao,
    ) : PausaDatabase() {
        override fun dao(): PausaDao = fakeDao

        override fun clearAllTables() = Unit

        override fun createInvalidationTracker(): InvalidationTracker = throw UnsupportedOperationException("Não utilizado em teste unitário JVM")
    }

    private class FakePausaDao(
        private val summaryRows: List<SessionSummaryRow> = emptyList(),
        private val sessionById: Map<String, SessionEntity> = emptyMap(),
        private val transcriptBySession: Map<String, TranscriptRevisionEntity> = emptyMap(),
        private val wordsByTranscript: Map<String, List<WordTokenEntity>> = emptyMap(),
    ) : PausaDao {
        val sessionsQueryThreads = CopyOnWriteArrayList<String>()
        val summaryQueryThreads = CopyOnWriteArrayList<String>()
        val observeLatestTranscriptCalls = AtomicInteger(0)
        val observeWordsCalls = AtomicInteger(0)

        override fun observeSessions(): Flow<List<SessionEntity>> =
            flow {
                sessionsQueryThreads.add(Thread.currentThread().name)
                emit(sessionById.values.toList())
            }

        override fun observeSessionSummaries(): Flow<List<SessionSummaryRow>> =
            flow {
                summaryQueryThreads.add(Thread.currentThread().name)
                emit(summaryRows)
            }

        override fun observeSession(sessionId: String): Flow<SessionEntity?> = flowOf(sessionById[sessionId])

        override fun observeAudioAsset(audioId: String): Flow<AudioAssetEntity?> = flowOf(null)

        override fun observeSegments(sessionId: String): Flow<List<CaptureSegmentEntity>> = flowOf(emptyList())

        override fun observeLatestTranscript(sessionId: String): Flow<TranscriptRevisionEntity?> {
            observeLatestTranscriptCalls.incrementAndGet()
            return flowOf(transcriptBySession[sessionId])
        }

        override fun observeWords(transcriptId: String): Flow<List<WordTokenEntity>> {
            observeWordsCalls.incrementAndGet()
            return flowOf(wordsByTranscript[transcriptId].orEmpty())
        }

        override fun observeSpeechIntervals(sessionId: String): Flow<List<SpeechIntervalEntity>> = flowOf(emptyList())

        override fun observeMetrics(
            sessionId: String,
            revision: Int,
        ): Flow<List<MetricEntity>> = flowOf(emptyList())

        override fun observeFillers(transcriptId: String): Flow<List<FillerEventEntity>> = flowOf(emptyList())

        override fun observeLatestTip(sessionId: String): Flow<CoachTipEntity?> = flowOf(null)

        override suspend fun insertSession(entity: SessionEntity) = Unit

        override suspend fun insertAudioAsset(entity: AudioAssetEntity) = Unit

        override suspend fun insertSegments(entities: List<CaptureSegmentEntity>) = Unit

        override suspend fun insertTranscriptRevision(entity: TranscriptRevisionEntity) = Unit

        override suspend fun insertWords(entities: List<WordTokenEntity>) = Unit

        override suspend fun insertSpeechIntervals(entities: List<SpeechIntervalEntity>) = Unit

        override suspend fun insertMetrics(entities: List<MetricEntity>) = Unit

        override suspend fun insertFillers(entities: List<FillerEventEntity>) = Unit

        override suspend fun insertCoachTip(entity: CoachTipEntity) = Unit

        override suspend fun insertGoal(entity: TrainingGoalEntity) = Unit

        override fun observeActiveGoal(mode: SessionMode): Flow<TrainingGoalEntity?> = flowOf(null)

        override suspend fun getGoal(id: String): TrainingGoalEntity? = null

        override suspend fun findEquivalentGoalId(
            mode: SessionMode,
            metricKey: MetricKey,
            targetMin: Double?,
            targetMax: Double?,
            label: String,
        ): String? = null

        override suspend fun deactivateGoals(mode: SessionMode) = Unit

        override suspend fun markGoalActive(id: String) = Unit

        override suspend fun deleteAllGoals() = Unit

        override suspend fun getSession(id: String): SessionEntity? = sessionById[id]

        override suspend fun getAudioAsset(id: String): AudioAssetEntity? = null

        override suspend fun getLatestTranscriptRevision(sessionId: String): TranscriptRevisionEntity? = transcriptBySession[sessionId]

        override suspend fun getPendingDeleteIds(): List<String> = emptyList()

        override suspend fun getPendingDeleteSessionAudioRows(): List<SessionAudioRefRow> = emptyList()

        override suspend fun getPendingDeleteAudioAssets(): List<AudioAssetEntity> = emptyList()

        override suspend fun getAudioAssetsByIds(audioIds: List<String>): List<AudioAssetEntity> = emptyList()

        override suspend fun getAllAudioAssets(): List<AudioAssetEntity> = emptyList()

        override suspend fun getAllSessionIds(): List<String> = sessionById.keys.toList()

        override suspend fun getPendingDeleteAudioIds(): List<String> = emptyList()

        override suspend fun getAllAudioPaths(): List<String> = emptyList()

        override suspend fun getSessionIdsWithExpiredAudio(nowUtcMs: Long): List<String> = emptyList()

        override suspend fun getExpiredSessionAudioRows(nowUtcMs: Long): List<SessionAudioRefRow> = emptyList()

        override suspend fun markPendingDelete(sessionId: String) = Unit

        override suspend fun markAllSessionsPendingDelete() = Unit

        override suspend fun markAudioPendingDeleteOfSession(sessionId: String) = Unit

        override suspend fun markAllAudioAssetsPendingDelete() = Unit

        override suspend fun markAudioPendingDelete(audioId: String) = Unit

        override suspend fun markAudioAssetsPendingDelete(audioIds: List<String>) = Unit

        override suspend fun cancelExportJobsOfSession(sessionId: String) = Unit

        override suspend fun cancelAllActiveExportJobs() = Unit

        override suspend fun updateSessionAnalysis(
            sessionId: String,
            revision: Int,
            speechMs: Long,
            metricsVersion: String,
            qualityState: QualityState,
        ) = Unit

        override suspend fun clearAudioReferenceTo(audioId: String) = Unit

        override suspend fun clearAudioReferences(audioIds: List<String>) = Unit

        override suspend fun deleteAudioAsset(audioId: String) = Unit

        override suspend fun deleteAudioAssetsByIds(audioIds: List<String>) = Unit

        override suspend fun deleteAllAudioAssets() = Unit

        override suspend fun deleteAllSessions() = Unit

        override suspend fun deleteSessionById(sessionId: String) = Unit

        override suspend fun deleteSessionsByIds(sessionIds: List<String>) = Unit
    }
}
