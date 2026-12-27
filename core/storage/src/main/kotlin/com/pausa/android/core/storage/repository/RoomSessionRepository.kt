package com.pausa.android.core.storage.repository

import androidx.room.withTransaction
import com.pausa.android.core.domain.model.AnalysisReport
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionDetailUiState
import com.pausa.android.core.domain.model.SessionKeyUnavailableReason
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.SessionSummary
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.Word
import com.pausa.android.core.domain.port.SessionRepository
import com.pausa.android.core.storage.crypto.KeyUnavailableException
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.db.AudioAssetEntity
import com.pausa.android.core.storage.db.CoachTipEntity
import com.pausa.android.core.storage.db.FillerEventEntity
import com.pausa.android.core.storage.db.MetricEntity
import com.pausa.android.core.storage.db.PausaDao
import com.pausa.android.core.storage.db.PausaDatabase
import com.pausa.android.core.storage.db.SessionEntity
import com.pausa.android.core.storage.db.SpeechIntervalEntity
import com.pausa.android.core.storage.db.TranscriptRevisionEntity
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import java.time.Clock
import java.util.UUID

/**
 * Implementação Room de [SessionRepository] (SPEC §6.1, ADR-004).
 *
 * - [commit] grava sessão, áudio, segmentos, transcrição, intervalos, métricas, fillers e dica
 *   numa única transação Room.
 * - [updateTranscriptRevision] cria uma revisão nova (`revision + 1`, `USER_EDITED`) e nunca
 *   sobrescreve a original.
 * - Exclusões marcam `PENDING_DELETE` antes de remover arquivo e registros. Uma falha no meio
 *   deixa o estado pendente, que [cleanupPendingDeletes] conclui na inicialização (AC08).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoomSessionRepository(
    private val database: PausaDatabase,
    private val audioStore: EncryptedPcmFileStore,
    cipher: PayloadCipher,
    private val clock: Clock = Clock.systemUTC(),
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SessionRepository {
    private val dao: PausaDao = database.dao()
    private val codec = SensitiveTextCodec(cipher)

    override fun observeAll(): Flow<List<Session>> =
        dao
            .observeSessions()
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(ioDispatcher)

    override fun observeSummaries(): Flow<List<SessionSummary>> =
        dao
            .observeSessionSummaries()
            .map { rows -> rows.map { it.toDomain() } }
            .flowOn(ioDispatcher)

    override fun observe(id: String): Flow<SessionDetail?> =
        dao
            .observeSession(id)
            .flatMapLatest { row ->
                if (row == null || row.status == SessionStatus.PENDING_DELETE) flowOf(null) else observeDetail(row)
            }.flowOn(ioDispatcher)

    override fun observeDetailState(id: String): Flow<SessionDetailUiState> =
        observeDetailStateFromDao(dao = dao, codec = codec, id = id)
            .flowOn(ioDispatcher)

    override suspend fun commit(
        session: Session,
        report: AnalysisReport?,
        transcript: TranscriptRevision?,
        segments: List<CaptureSegment>,
        audioAsset: AudioAsset?,
    ) {
        require(report == null || report.sessionId == session.id) { "relatório pertence a outra sessão" }
        require(transcript == null || transcript.sessionId == session.id) { "transcrição pertence a outra sessão" }
        require(segments.all { it.sessionId == session.id }) { "segmento pertence a outra sessão" }
        require(session.audioId == audioAsset?.id) { "audioId da sessão deve referenciar o áudio informado" }
        require(report == null || report.fillers.all { transcript != null && it.transcriptId == transcript.id }) {
            "fillers devem referenciar a transcrição desta sessão"
        }
        audioAsset?.let {
            require(audioStore.exists(it.privateRelativePath)) { "arquivo de áudio ausente no armazenamento privado" }
        }

        val sealedTranscript = transcript?.toRevisionEntity(codec)

        database.withTransaction {
            check(dao.getSession(session.id) == null) { "sessão já existe; commit cria apenas sessões novas" }
            dao.insertSession(session.toEntity())
            audioAsset?.let { dao.insertAudioAsset(it.toEntity()) }
            if (segments.isNotEmpty()) dao.insertSegments(segments.map { it.toEntity() })
            sealedTranscript?.let { dao.insertTranscriptRevision(it) }
            report?.let { insertAnalysis(session.id, session.revision, it) }
        }
    }

    override suspend fun updateTranscriptRevision(
        sessionId: String,
        editedText: String,
        fillers: List<FillerEvent>,
        recalculatedReport: AnalysisReport,
    ) {
        require(recalculatedReport.sessionId == sessionId) { "relatório pertence a outra sessão" }

        val sealedEditedText = codec.seal(editedText)
        val sealedEmptyWords = codec.sealWords(emptyList())

        database.withTransaction {
            val session = checkNotNull(dao.getSession(sessionId)) { "sessão inexistente" }
            check(session.status != SessionStatus.PENDING_DELETE) { "sessão em exclusão" }

            val latest = dao.getLatestTranscriptRevision(sessionId)
            val revision = maxOf(session.revision, latest?.revision ?: 0) + 1
            val transcriptId = idFactory()

            dao.insertTranscriptRevision(
                TranscriptRevisionEntity(
                    id = transcriptId,
                    sessionId = sessionId,
                    revision = revision,
                    origin = TranscriptOrigin.USER_EDITED,
                    rawTextEncrypted = sealedEditedText,
                    modelId = latest?.modelId,
                    createdAtUtcMs = clock.millis(),
                    wordsEncrypted = sealedEmptyWords,
                ),
            )
            // Fillers recebem ids novos e apontam para a revisão criada aqui; o chamador não conhece o id.
            if (fillers.isNotEmpty()) {
                dao.insertFillers(
                    fillers.map {
                        it.copy(id = idFactory(), sessionId = sessionId, transcriptId = transcriptId).toEntity()
                    },
                )
            }
            if (recalculatedReport.metrics.isNotEmpty()) {
                dao.insertMetrics(recalculatedReport.metrics.map { it.toEntity(sessionId, revision) })
            }
            recalculatedReport.tip?.let {
                dao.insertCoachTip(it.copy(id = idFactory(), sessionId = sessionId).toEntity())
            }
            dao.updateSessionAnalysis(
                sessionId = sessionId,
                revision = revision,
                speechMs = recalculatedReport.speechMs,
                metricsVersion = recalculatedReport.metricsVersion,
                qualityState = recalculatedReport.qualityState,
            )
        }
    }

    override suspend fun delete(id: String) {
        database.withTransaction { markPendingDelete(id) }
        finalizeSession(id)
    }

    /** Exclui todas as sessões e áudios em duas fases em lote (AC08). */
    override suspend fun deleteAll() {
        val audioAssets =
            database.withTransaction {
                dao.markAllSessionsPendingDelete()
                dao.markAllAudioAssetsPendingDelete()
                dao.cancelAllActiveExportJobs()
                dao.getAllAudioAssets()
            }

        val deletedAudioIds = mutableListOf<String>()
        val failedAudioIds = mutableSetOf<String>()
        for (asset in audioAssets) {
            if (audioStore.deleteFile(asset.privateRelativePath)) {
                deletedAudioIds += asset.id
            } else {
                failedAudioIds += asset.id
            }
        }

        database.withTransaction {
            deletedAudioIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                dao.clearAudioReferences(chunk)
                dao.deleteAudioAssetsByIds(chunk)
            }
            if (failedAudioIds.isEmpty()) {
                dao.deleteAllAudioAssets()
                dao.deleteAllSessions()
            } else {
                val pendingRows = dao.getPendingDeleteSessionAudioRows()
                val deletableSessionIds =
                    pendingRows
                        .filter { it.audioId == null || it.audioId !in failedAudioIds }
                        .map { it.id }
                deletableSessionIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    dao.deleteSessionsByIds(chunk)
                }
            }
        }

        check(failedAudioIds.isEmpty()) {
            "${failedAudioIds.size} arquivos de áudio não removidos; exclusão permanece pendente"
        }
    }

    /**
     * Conclui exclusões interrompidas por crash ou reinício (AC08) e remove áudios órfãos.
     * Deve rodar na inicialização, antes de qualquer captura nova.
     */
    override suspend fun cleanupPendingDeletes() {
        val pendingSessions = dao.getPendingDeleteSessionAudioRows()
        val pendingAudiosById = LinkedHashMap<String, AudioAssetEntity>()
        dao.getPendingDeleteAudioAssets().forEach { pendingAudiosById[it.id] = it }

        val sessionAudioIds =
            pendingSessions
                .mapNotNull { it.audioId }
                .filter { it !in pendingAudiosById }
                .distinct()
        if (sessionAudioIds.isNotEmpty()) {
            sessionAudioIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                dao.getAudioAssetsByIds(chunk).forEach { pendingAudiosById[it.id] = it }
            }
        }

        val deletedAudioIds = mutableListOf<String>()
        val failedAudioIds = mutableSetOf<String>()
        for (asset in pendingAudiosById.values) {
            if (audioStore.deleteFile(asset.privateRelativePath)) {
                deletedAudioIds += asset.id
            } else {
                failedAudioIds += asset.id
            }
        }

        val deletableSessionIds =
            pendingSessions
                .filter { it.audioId == null || it.audioId !in failedAudioIds }
                .map { it.id }

        if (deletedAudioIds.isNotEmpty() || deletableSessionIds.isNotEmpty()) {
            database.withTransaction {
                deletedAudioIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    dao.clearAudioReferences(chunk)
                    dao.deleteAudioAssetsByIds(chunk)
                }
                deletableSessionIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    dao.deleteSessionsByIds(chunk)
                }
            }
        }

        audioStore.sweepOrphans(dao.getAllAudioPaths().toSet())
        check(failedAudioIds.isEmpty()) {
            "${failedAudioIds.size} exclusões permanecem pendentes; nova tentativa na próxima inicialização"
        }
    }

    /** Remove apenas o áudio de uma sessão (revisão concluída ou "apagar agora"); o histórico permanece. */
    override suspend fun deleteAudio(sessionId: String) {
        val audioId =
            database.withTransaction {
                val session = dao.getSession(sessionId) ?: return@withTransaction null
                val id = session.audioId ?: return@withTransaction null
                dao.markAudioPendingDelete(id)
                id
            }
        if (audioId != null) finalizeAudio(audioId)
    }

    /** Remove o áudio de sessões cuja retenção venceu em lote. Retorna a quantidade processada. */
    suspend fun purgeExpiredAudio(nowUtcMs: Long): Int {
        val expiredRows = dao.getExpiredSessionAudioRows(nowUtcMs)
        if (expiredRows.isEmpty()) return 0

        val audioIds = expiredRows.mapNotNull { it.audioId }.distinct()
        val assets =
            database.withTransaction {
                audioIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    dao.markAudioAssetsPendingDelete(chunk)
                }
                audioIds.chunked(SQLITE_BIND_CHUNK_SIZE).flatMap { chunk ->
                    dao.getAudioAssetsByIds(chunk)
                }
            }

        val deletedAudioIds = mutableListOf<String>()
        var failedCount = 0
        for (asset in assets) {
            if (audioStore.deleteFile(asset.privateRelativePath)) {
                deletedAudioIds += asset.id
            } else {
                failedCount++
            }
        }

        if (deletedAudioIds.isNotEmpty()) {
            database.withTransaction {
                deletedAudioIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                    dao.clearAudioReferences(chunk)
                    dao.deleteAudioAssetsByIds(chunk)
                }
            }
        }

        check(failedCount == 0) {
            "arquivo de áudio não removido; exclusão permanece pendente"
        }
        return expiredRows.size
    }

    // ----- Internos -----

    private fun observeDetail(session: SessionEntity): Flow<SessionDetail> =
        dao.observeLatestTranscript(session.id).flatMapLatest { transcript ->
            val transcriptId = transcript?.id
            val decryptedRawText = transcript?.let { codec.open(it.rawTextEncrypted) }
            val wordsFlow: Flow<List<Word>> =
                when {
                    transcript == null -> flowOf(emptyList())
                    transcript.wordsEncrypted != null -> flowOf(codec.openWords(transcript.wordsEncrypted))
                    else -> dao.observeWords(transcript.id).map { rows -> rows.map { it.toDomain(codec) } }
                }

            val head =
                combine(
                    observeAudio(session.audioId),
                    dao.observeSegments(session.id),
                    wordsFlow,
                ) { audio, segments, words -> Triple(audio, segments, words) }

            val analysis =
                combine(
                    dao.observeSpeechIntervals(session.id),
                    dao.observeMetrics(session.id, session.revision),
                    observeFillers(transcriptId),
                    dao.observeLatestTip(session.id),
                ) { intervals, metrics, fillers, tip -> Analysis(intervals, metrics, fillers, tip) }

            combine(head, analysis) { (audio, segments, words), a ->
                SessionDetail(
                    session = session.toDomain(),
                    audioAsset = audio?.toDomain(),
                    segments = segments.map { it.toDomain() },
                    latestTranscript = transcript?.toDomain(decryptedRawText!!, words),
                    speechIntervals = a.intervals.map { it.toDomain() },
                    metrics = a.metrics.map { it.toDomain() },
                    fillers = a.fillers.map { it.toDomain() },
                    tip = a.tip?.toDomain(),
                )
            }
        }

    private fun observeAudio(audioId: String?): Flow<AudioAssetEntity?> = if (audioId == null) flowOf(null) else dao.observeAudioAsset(audioId)

    private fun observeFillers(transcriptId: String?): Flow<List<FillerEventEntity>> = if (transcriptId == null) flowOf(emptyList()) else dao.observeFillers(transcriptId)

    private suspend fun insertAnalysis(
        sessionId: String,
        revision: Int,
        report: AnalysisReport,
    ) {
        val intervals: List<SpeechIntervalEntity> =
            report.speechIntervals.map { it.toSpeechEntity(sessionId, report.metricsVersion) }
        if (intervals.isNotEmpty()) dao.insertSpeechIntervals(intervals)
        val metrics: List<MetricEntity> = report.metrics.map { it.toEntity(sessionId, revision) }
        if (metrics.isNotEmpty()) dao.insertMetrics(metrics)
        if (report.fillers.isNotEmpty()) dao.insertFillers(report.fillers.map { it.toEntity() })
        report.tip?.let { dao.insertCoachTip(it.toEntity()) }
    }

    private suspend fun markPendingDelete(sessionId: String) {
        if (dao.getSession(sessionId) == null) return
        dao.markPendingDelete(sessionId)
        dao.markAudioPendingDeleteOfSession(sessionId)
        dao.cancelExportJobsOfSession(sessionId)
    }

    /** Remove áudio e registros de uma sessão já marcada como pendente. Idempotente. */
    private suspend fun finalizeSession(sessionId: String) {
        val session = dao.getSession(sessionId) ?: return
        session.audioId?.let { finalizeAudio(it) }
        database.withTransaction { dao.deleteSessionById(sessionId) }
    }

    /**
     * Apaga o arquivo antes do registro. Se o arquivo não puder ser removido, o registro fica
     * `PENDING_DELETE` para nova tentativa; só a remoção confirmada apaga a linha.
     */
    private suspend fun finalizeAudio(audioId: String) {
        val audio = dao.getAudioAsset(audioId) ?: return
        check(audioStore.deleteFile(audio.privateRelativePath)) {
            "arquivo de áudio não removido; exclusão permanece pendente"
        }
        database.withTransaction {
            dao.clearAudioReferenceTo(audioId)
            dao.deleteAudioAsset(audioId)
        }
    }

    private data class Analysis(
        val intervals: List<SpeechIntervalEntity>,
        val metrics: List<MetricEntity>,
        val fillers: List<FillerEventEntity>,
        val tip: CoachTipEntity?,
    )

    companion object {
        private const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun observeDetailStateFromDao(
    dao: PausaDao,
    codec: SensitiveTextCodec,
    id: String,
): Flow<SessionDetailUiState> =
    dao
        .observeSession(id)
        .flatMapLatest { row ->
            if (row == null || row.status == SessionStatus.PENDING_DELETE) {
                flowOf<SessionDetailUiState>(SessionDetailUiState.NotFound(id))
            } else {
                observeDetailFromDao(dao = dao, codec = codec, session = row)
                    .map<SessionDetail, SessionDetailUiState> { SessionDetailUiState.Ready(it) }
                    .catch { throwable ->
                        val keyError = throwable as? KeyUnavailableException
                        if (keyError != null) {
                            emit(
                                SessionDetailUiState.KeyUnavailable(
                                    sessionId = id,
                                    reason = keyError.reason.toDomainReason(),
                                ),
                            )
                        } else {
                            throw throwable
                        }
                    }
            }
        }.onStart { emit(SessionDetailUiState.Loading) }

@OptIn(ExperimentalCoroutinesApi::class)
private fun observeDetailFromDao(
    dao: PausaDao,
    codec: SensitiveTextCodec,
    session: SessionEntity,
): Flow<SessionDetail> =
    dao.observeLatestTranscript(session.id).flatMapLatest { transcript ->
        val transcriptId = transcript?.id
        val audioFlow = if (session.audioId == null) flowOf(null) else dao.observeAudioAsset(session.audioId)
        val wordsFlow =
            if (transcriptId == null) {
                flowOf(emptyList())
            } else {
                dao.observeWords(transcriptId).map { rows -> rows.map { it.toDomain(codec) } }
            }
        val fillersFlow = if (transcriptId == null) flowOf(emptyList()) else dao.observeFillers(transcriptId)

        val head =
            combine(
                audioFlow,
                dao.observeSegments(session.id),
                wordsFlow,
            ) { audio, segments, words -> Triple(audio, segments, words) }

        val analysis =
            combine(
                dao.observeSpeechIntervals(session.id),
                dao.observeMetrics(session.id, session.revision),
                fillersFlow,
                dao.observeLatestTip(session.id),
            ) { intervals, metrics, fillers, tip ->
                DetailAnalysisParts(intervals, metrics, fillers, tip)
            }

        combine(head, analysis) { (audio, segments, words), a ->
            SessionDetail(
                session = session.toDomain(),
                audioAsset = audio?.toDomain(),
                segments = segments.map { it.toDomain() },
                latestTranscript = transcript?.toDomain(codec, words),
                speechIntervals = a.intervals.map { it.toDomain() },
                metrics = a.metrics.map { it.toDomain() },
                fillers = a.fillers.map { it.toDomain() },
                tip = a.tip?.toDomain(),
            )
        }
    }

private fun KeyUnavailableException.Reason.toDomainReason(): SessionKeyUnavailableReason =
    when (this) {
        KeyUnavailableException.Reason.KEY_INVALIDATED -> SessionKeyUnavailableReason.KEY_INVALIDATED
        KeyUnavailableException.Reason.KEY_UNAVAILABLE -> SessionKeyUnavailableReason.KEY_UNAVAILABLE
        KeyUnavailableException.Reason.AUTHENTICATION_FAILED -> SessionKeyUnavailableReason.AUTHENTICATION_FAILED
    }

private data class DetailAnalysisParts(
    val intervals: List<SpeechIntervalEntity>,
    val metrics: List<MetricEntity>,
    val fillers: List<FillerEventEntity>,
    val tip: CoachTipEntity?,
)
