package com.pausa.android.core.storage.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.SessionMode
import kotlinx.coroutines.flow.Flow

/**
 * Acesso ao esquema v1. As operações compostas (commit, atualização de revisão e exclusão)
 * são coordenadas por [RoomSessionRepository] dentro de `withTransaction`.
 */
@Dao
interface PausaDao {
    // ----- Inserções -----

    /** ABORT por padrão: nunca sobrescreve sessão existente, pois REPLACE apagaria filhos por cascata. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSession(entity: SessionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAudioAsset(entity: AudioAssetEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSegments(entities: List<CaptureSegmentEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTranscriptRevision(entity: TranscriptRevisionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWords(entities: List<WordTokenEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSpeechIntervals(entities: List<SpeechIntervalEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMetrics(entities: List<MetricEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFillers(entities: List<FillerEventEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCoachTip(entity: CoachTipEntity)

    // ----- Metas de treino -----

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGoal(entity: TrainingGoalEntity)

    @Query("SELECT * FROM training_goals WHERE mode = :mode AND active = 1 ORDER BY createdAtUtcMs DESC LIMIT 1")
    fun observeActiveGoal(mode: SessionMode): Flow<TrainingGoalEntity?>

    @Query("SELECT * FROM training_goals WHERE id = :id LIMIT 1")
    suspend fun getGoal(id: String): TrainingGoalEntity?

    /** `IS` compara também alvos nulos, ao contrário de `=`. */
    @Query(
        "SELECT id FROM training_goals WHERE mode = :mode AND metricKey = :metricKey " +
            "AND targetMin IS :targetMin AND targetMax IS :targetMax AND label = :label LIMIT 1",
    )
    suspend fun findEquivalentGoalId(
        mode: SessionMode,
        metricKey: MetricKey,
        targetMin: Double?,
        targetMax: Double?,
        label: String,
    ): String?

    @Query("UPDATE training_goals SET active = 0 WHERE mode = :mode AND active = 1")
    suspend fun deactivateGoals(mode: SessionMode)

    @Query("UPDATE training_goals SET active = 1 WHERE id = :id")
    suspend fun markGoalActive(id: String)

    @Query("DELETE FROM training_goals")
    suspend fun deleteAllGoals()

    // ----- Leituras pontuais (dentro de transações) -----

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun getSession(id: String): SessionEntity?

    @Query("SELECT * FROM audio_assets WHERE id = :id LIMIT 1")
    suspend fun getAudioAsset(id: String): AudioAssetEntity?

    @Query("SELECT * FROM transcript_revisions WHERE sessionId = :sessionId ORDER BY revision DESC LIMIT 1")
    suspend fun getLatestTranscriptRevision(sessionId: String): TranscriptRevisionEntity?

    @Query("SELECT id FROM sessions WHERE status = 'PENDING_DELETE'")
    suspend fun getPendingDeleteIds(): List<String>

    @Query("SELECT id, audioId FROM sessions WHERE status = 'PENDING_DELETE'")
    suspend fun getPendingDeleteSessionAudioRows(): List<SessionAudioRefRow>

    @Query("SELECT id FROM sessions")
    suspend fun getAllSessionIds(): List<String>

    @Query("SELECT id FROM audio_assets WHERE status = 'PENDING_DELETE'")
    suspend fun getPendingDeleteAudioIds(): List<String>

    @Query("SELECT * FROM audio_assets WHERE status = 'PENDING_DELETE'")
    suspend fun getPendingDeleteAudioAssets(): List<AudioAssetEntity>

    @Query("SELECT * FROM audio_assets WHERE id IN (:audioIds)")
    suspend fun getAudioAssetsByIds(audioIds: List<String>): List<AudioAssetEntity>

    @Query("SELECT * FROM audio_assets")
    suspend fun getAllAudioAssets(): List<AudioAssetEntity>

    @Query("SELECT privateRelativePath FROM audio_assets")
    suspend fun getAllAudioPaths(): List<String>

    @Query(
        "SELECT id FROM sessions " +
            "WHERE retentionUntilUtcMs IS NOT NULL AND retentionUntilUtcMs <= :nowUtcMs AND audioId IS NOT NULL",
    )
    suspend fun getSessionIdsWithExpiredAudio(nowUtcMs: Long): List<String>

    @Query(
        "SELECT id, audioId FROM sessions " +
            "WHERE retentionUntilUtcMs IS NOT NULL AND retentionUntilUtcMs <= :nowUtcMs AND audioId IS NOT NULL",
    )
    suspend fun getExpiredSessionAudioRows(nowUtcMs: Long): List<SessionAudioRefRow>

    // ----- Atualizações de ciclo de vida -----

    @Query("UPDATE sessions SET status = 'PENDING_DELETE' WHERE id = :sessionId")
    suspend fun markPendingDelete(sessionId: String)

    @Query("UPDATE sessions SET status = 'PENDING_DELETE'")
    suspend fun markAllSessionsPendingDelete()

    @Query(
        "UPDATE audio_assets SET status = 'PENDING_DELETE' " +
            "WHERE id IN (SELECT audioId FROM sessions WHERE id = :sessionId)",
    )
    suspend fun markAudioPendingDeleteOfSession(sessionId: String)

    @Query("UPDATE audio_assets SET status = 'PENDING_DELETE' WHERE id = :audioId")
    suspend fun markAudioPendingDelete(audioId: String)

    @Query("UPDATE audio_assets SET status = 'PENDING_DELETE'")
    suspend fun markAllAudioAssetsPendingDelete()

    @Query("UPDATE audio_assets SET status = 'PENDING_DELETE' WHERE id IN (:audioIds)")
    suspend fun markAudioAssetsPendingDelete(audioIds: List<String>)

    @Query(
        "UPDATE export_jobs SET status = 'CANCELLED' " +
            "WHERE sessionId = :sessionId AND status NOT IN ('DONE', 'CANCELLED')",
    )
    suspend fun cancelExportJobsOfSession(sessionId: String)

    @Query("UPDATE export_jobs SET status = 'CANCELLED' WHERE status NOT IN ('DONE', 'CANCELLED')")
    suspend fun cancelAllActiveExportJobs()

    @Query(
        "UPDATE sessions SET revision = :revision, speechMs = :speechMs, " +
            "metricsVersion = :metricsVersion, qualityState = :qualityState WHERE id = :sessionId",
    )
    suspend fun updateSessionAnalysis(
        sessionId: String,
        revision: Int,
        speechMs: Long,
        metricsVersion: String,
        qualityState: QualityState,
    )

    @Query("UPDATE sessions SET audioId = NULL WHERE audioId = :audioId")
    suspend fun clearAudioReferenceTo(audioId: String)

    @Query("UPDATE sessions SET audioId = NULL WHERE audioId IN (:audioIds)")
    suspend fun clearAudioReferences(audioIds: List<String>)

    // ----- Remoções -----

    @Query("DELETE FROM audio_assets WHERE id = :audioId")
    suspend fun deleteAudioAsset(audioId: String)

    @Query("DELETE FROM audio_assets WHERE id IN (:audioIds)")
    suspend fun deleteAudioAssetsByIds(audioIds: List<String>)

    /** Varredura final de "excluir tudo": remove o que restou após a finalização por sessão. */
    @Query("DELETE FROM audio_assets")
    suspend fun deleteAllAudioAssets()

    @Query("DELETE FROM sessions")
    suspend fun deleteAllSessions()

    /** Filhos (segmentos, transcrições, palavras, métricas, fillers, dicas, jobs) saem por CASCADE. */
    @Query("DELETE FROM sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: String)

    @Query("DELETE FROM sessions WHERE id IN (:sessionIds)")
    suspend fun deleteSessionsByIds(sessionIds: List<String>)

    // ----- Observação reativa -----

    @Query("SELECT * FROM sessions WHERE status != 'PENDING_DELETE' ORDER BY createdAtUtcMs DESC")
    fun observeSessions(): Flow<List<SessionEntity>>

    @Query(
        """
        SELECT
            s.*,
            wpm.value AS wpmGlobal,
            pause.value AS pauseMedianMs
        FROM sessions AS s
        LEFT JOIN metrics AS wpm
            ON wpm.sessionId = s.id
            AND wpm.revision = s.revision
            AND wpm.`key` = 'WPM_GLOBAL'
            AND wpm.state != 'UNAVAILABLE'
        LEFT JOIN metrics AS pause
            ON pause.sessionId = s.id
            AND pause.revision = s.revision
            AND pause.`key` = 'PAUSE_MEDIAN_MS'
            AND pause.state != 'UNAVAILABLE'
        WHERE s.status != 'PENDING_DELETE'
        ORDER BY s.createdAtUtcMs DESC
        """,
    )
    fun observeSessionSummaries(): Flow<List<SessionSummaryRow>>

    @Query("SELECT * FROM sessions WHERE id = :sessionId")
    fun observeSession(sessionId: String): Flow<SessionEntity?>

    @Query("SELECT * FROM audio_assets WHERE id = :audioId")
    fun observeAudioAsset(audioId: String): Flow<AudioAssetEntity?>

    @Query("SELECT * FROM capture_segments WHERE sessionId = :sessionId ORDER BY mediaStartMs")
    fun observeSegments(sessionId: String): Flow<List<CaptureSegmentEntity>>

    @Query("SELECT * FROM transcript_revisions WHERE sessionId = :sessionId ORDER BY revision DESC LIMIT 1")
    fun observeLatestTranscript(sessionId: String): Flow<TranscriptRevisionEntity?>

    @Query("SELECT * FROM word_tokens WHERE transcriptId = :transcriptId ORDER BY position")
    fun observeWords(transcriptId: String): Flow<List<WordTokenEntity>>

    @Query("SELECT * FROM speech_intervals WHERE sessionId = :sessionId ORDER BY startMs")
    fun observeSpeechIntervals(sessionId: String): Flow<List<SpeechIntervalEntity>>

    @Query("SELECT * FROM metrics WHERE sessionId = :sessionId AND revision = :revision ORDER BY id")
    fun observeMetrics(
        sessionId: String,
        revision: Int,
    ): Flow<List<MetricEntity>>

    @Query("SELECT * FROM filler_events WHERE transcriptId = :transcriptId ORDER BY tokenStart")
    fun observeFillers(transcriptId: String): Flow<List<FillerEventEntity>>

    @Query("SELECT * FROM coach_tips WHERE sessionId = :sessionId ORDER BY createdAtUtcMs DESC LIMIT 1")
    fun observeLatestTip(sessionId: String): Flow<CoachTipEntity?>
}

data class SessionSummaryRow(
    @Embedded val session: SessionEntity,
    val wpmGlobal: Double?,
    val pauseMedianMs: Double?,
)

data class SessionAudioRefRow(
    val id: String,
    val audioId: String?,
)
