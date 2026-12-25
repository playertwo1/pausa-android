package com.pausa.android.core.storage

import androidx.room.InvalidationTracker
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.pausa.android.core.domain.model.InputType
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.db.AudioAssetEntity
import com.pausa.android.core.storage.db.CaptureSegmentEntity
import com.pausa.android.core.storage.db.CoachTipEntity
import com.pausa.android.core.storage.db.FillerEventEntity
import com.pausa.android.core.storage.db.MetricEntity
import com.pausa.android.core.storage.db.PausaDao
import com.pausa.android.core.storage.db.PausaDatabase
import com.pausa.android.core.storage.db.SessionEntity
import com.pausa.android.core.storage.db.SessionSummaryRow
import com.pausa.android.core.storage.db.SpeechIntervalEntity
import com.pausa.android.core.storage.db.TrainingGoalEntity
import com.pausa.android.core.storage.db.TranscriptRevisionEntity
import com.pausa.android.core.storage.db.WordTokenEntity
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.repository.RoomSessionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RoomSessionRepositorySummaryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `observeSummaries projeta sessoes acustica e transcrita sem descriptografar texto`() = runTest {
        val transcribedRow = SessionSummaryRow(
            session = sampleSessionEntity(
                id = "session-transcribed",
                createdAtUtcMs = 2_000L,
                modelId = "whisper-tiny-pt-q8",
                isAcousticOnly = false,
            ),
            wpmGlobal = 136.5,
            pauseMedianMs = 420.0,
        )
        val acousticRow = SessionSummaryRow(
            session = sampleSessionEntity(
                id = "session-acoustic",
                createdAtUtcMs = 1_000L,
                modelId = null,
                isAcousticOnly = true,
            ),
            wpmGlobal = null,
            pauseMedianMs = 510.0,
        )

        val fakeDao = FakeSummaryDao(listOf(transcribedRow, acousticRow))
        val noDecryptCipher = object : PayloadCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
            override fun decrypt(payload: ByteArray): ByteArray {
                throw AssertionError("observeSummaries nao deve invocar descriptografia")
            }
        }
        val audioStore = EncryptedPcmFileStore(File(tmp.root, "audio"), noDecryptCipher)
        val repository = RoomSessionRepository(
            database = FakePausaDatabase(fakeDao),
            audioStore = audioStore,
            cipher = noDecryptCipher,
        )

        val summaries = repository.observeSummaries().first()

        assertEquals(2, summaries.size)
        assertEquals(1, fakeDao.summaryQueryCount)

        val first = summaries[0]
        assertEquals("session-transcribed", first.session.id)
        assertFalse(first.session.isAcousticOnly)
        assertEquals(136.5, first.wpmGlobal)
        assertEquals(420.0, first.pauseMedianMs)

        val second = summaries[1]
        assertEquals("session-acoustic", second.session.id)
        assertTrue(second.session.isAcousticOnly)
        assertNull(second.wpmGlobal)
        assertEquals(510.0, second.pauseMedianMs)
    }

    @Test
    fun `observeSummaries reage a novas sessoes e revisoes sem invocar descriptografia`() = runTest {
        val fakeDao = FakeSummaryDao(emptyList())
        val noDecryptCipher = object : PayloadCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
            override fun decrypt(payload: ByteArray): ByteArray {
                throw AssertionError("observeSummaries nao deve invocar descriptografia")
            }
        }
        val audioStore = EncryptedPcmFileStore(File(tmp.root, "audio"), noDecryptCipher)
        val repository = RoomSessionRepository(
            database = FakePausaDatabase(fakeDao),
            audioStore = audioStore,
            cipher = noDecryptCipher,
        )

        assertTrue(repository.observeSummaries().first().isEmpty())

        val updatedRow = SessionSummaryRow(
            session = sampleSessionEntity(
                id = "session-rev2",
                createdAtUtcMs = 3_000L,
                modelId = "whisper-tiny-pt-q8",
                isAcousticOnly = false,
            ).copy(revision = 2),
            wpmGlobal = 148.0,
            pauseMedianMs = 380.0,
        )
        fakeDao.emit(listOf(updatedRow))

        val summaries = repository.observeSummaries().first()
        assertEquals(1, summaries.size)
        assertEquals("session-rev2", summaries.first().session.id)
        assertEquals(2, summaries.first().session.revision)
        assertEquals(148.0, summaries.first().wpmGlobal)
        assertEquals(380.0, summaries.first().pauseMedianMs)
    }

    private fun sampleSessionEntity(
        id: String,
        createdAtUtcMs: Long,
        modelId: String?,
        isAcousticOnly: Boolean,
    ): SessionEntity = SessionEntity(
        id = id,
        createdAtUtcMs = createdAtUtcMs,
        mode = SessionMode.FREE_SPEECH,
        topic = null,
        goalId = null,
        durationActiveMs = 180_000L,
        speechMs = 110_000L,
        status = SessionStatus.SAVED,
        inputType = InputType.MICROPHONE,
        language = "pt-BR",
        modelId = modelId,
        metricsVersion = "1.0.0",
        qualityState = QualityState.GOOD,
        audioId = null,
        revision = 1,
        retentionUntilUtcMs = null,
        isAcousticOnly = isAcousticOnly,
    )

    private class FakePausaDatabase(private val fakeDao: PausaDao) : PausaDatabase() {
        override fun dao(): PausaDao = fakeDao
        override fun clearAllTables() = Unit
        override fun createInvalidationTracker(): InvalidationTracker =
            throw UnsupportedOperationException("not used in summary unit test")
        @Suppress("OVERRIDE_DEPRECATION")
        override fun createOpenHelper(config: androidx.room.DatabaseConfiguration): SupportSQLiteOpenHelper =
            throw UnsupportedOperationException("not used in summary unit test")
    }

    private class FakeSummaryDao(initialRows: List<SessionSummaryRow>) : PausaDao {
        private val rows = MutableStateFlow(initialRows)
        var summaryQueryCount: Int = 0
            private set

        fun emit(updated: List<SessionSummaryRow>) {
            rows.value = updated
        }

        override fun observeSessionSummaries(): Flow<List<SessionSummaryRow>> {
            summaryQueryCount++
            return rows
        }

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
        override fun observeActiveGoal(mode: SessionMode): Flow<TrainingGoalEntity?> = emptyFlow()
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
        override suspend fun getSession(id: String): SessionEntity? = null
        override suspend fun getAudioAsset(id: String): AudioAssetEntity? = null
        override suspend fun getLatestTranscriptRevision(sessionId: String): TranscriptRevisionEntity? = null
        override suspend fun getPendingDeleteIds(): List<String> = emptyList()
        override suspend fun getAllSessionIds(): List<String> = emptyList()
        override suspend fun getPendingDeleteAudioIds(): List<String> = emptyList()
        override suspend fun getAllAudioPaths(): List<String> = emptyList()
        override suspend fun getSessionIdsWithExpiredAudio(nowUtcMs: Long): List<String> = emptyList()
        override suspend fun markPendingDelete(sessionId: String) = Unit
        override suspend fun markAudioPendingDeleteOfSession(sessionId: String) = Unit
        override suspend fun markAudioPendingDelete(audioId: String) = Unit
        override suspend fun cancelExportJobsOfSession(sessionId: String) = Unit
        override suspend fun updateSessionAnalysis(
            sessionId: String,
            revision: Int,
            speechMs: Long,
            metricsVersion: String,
            qualityState: QualityState,
        ) = Unit
        override suspend fun clearAudioReferenceTo(audioId: String) = Unit
        override suspend fun deleteAudioAsset(audioId: String) = Unit
        override suspend fun deleteAllAudioAssets() = Unit
        override suspend fun deleteAllSessions() = Unit
        override suspend fun deleteSessionById(sessionId: String) = Unit
        override fun observeSessions(): Flow<List<SessionEntity>> = emptyFlow()
        override fun observeSession(sessionId: String): Flow<SessionEntity?> = emptyFlow()
        override fun observeAudioAsset(audioId: String): Flow<AudioAssetEntity?> = emptyFlow()
        override fun observeSegments(sessionId: String): Flow<List<CaptureSegmentEntity>> = emptyFlow()
        override fun observeLatestTranscript(sessionId: String): Flow<TranscriptRevisionEntity?> = emptyFlow()
        override fun observeWords(transcriptId: String): Flow<List<WordTokenEntity>> = emptyFlow()
        override fun observeSpeechIntervals(sessionId: String): Flow<List<SpeechIntervalEntity>> = emptyFlow()
        override fun observeMetrics(sessionId: String, revision: Int): Flow<List<MetricEntity>> = emptyFlow()
        override fun observeFillers(transcriptId: String): Flow<List<FillerEventEntity>> = emptyFlow()
        override fun observeLatestTip(sessionId: String): Flow<CoachTipEntity?> = emptyFlow()
    }
}
