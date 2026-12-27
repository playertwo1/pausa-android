package com.pausa.android.core.storage.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.InputType
import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.TranscriptOrigin

// Esquema Room v2 (SPEC §6.1). Campos de texto sensível são Base64 do payload AES-GCM
// (`rawTextEncrypted`, `wordsEncrypted`, `textEncrypted`). Enums são gravados pelo nome.

@Entity(
    tableName = "sessions",
    indices = [
        Index(value = ["createdAtUtcMs"]),
        Index(value = ["mode", "createdAtUtcMs"]),
        Index(value = ["audioId"]),
        Index(value = ["status"]),
        Index(value = ["retentionUntilUtcMs"]),
    ],
)
data class SessionEntity(
    @PrimaryKey val id: String,
    val createdAtUtcMs: Long,
    val mode: SessionMode,
    val topic: String?,
    val goalId: String?,
    val durationActiveMs: Long,
    val speechMs: Long?,
    val status: SessionStatus,
    val inputType: InputType,
    val language: String,
    val modelId: String?,
    val metricsVersion: String,
    val qualityState: QualityState,
    /** Referência lógica ao [AudioAssetEntity]; sem FK porque o áudio é removido por caminho controlado. */
    val audioId: String?,
    val revision: Int,
    val retentionUntilUtcMs: Long?,
    val isAcousticOnly: Boolean,
)

@Entity(
    tableName = "audio_assets",
    indices = [
        Index(value = ["privateRelativePath"], unique = true),
        Index(value = ["status"]),
    ],
)
data class AudioAssetEntity(
    @PrimaryKey val id: String,
    val privateRelativePath: String,
    val codec: String,
    val sampleRate: Int,
    val channels: Int,
    val numSamples: Long,
    val encrypted: Boolean,
    val sizeBytes: Long,
    val sha256: String?,
    val status: String,
)

@Entity(
    tableName = "capture_segments",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "mediaStartMs"])],
)
data class CaptureSegmentEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val mediaStartMs: Long,
    val mediaEndMs: Long,
    val elapsedStartMs: Long,
    val route: String,
    val interruptionReason: String?,
)

@Entity(
    tableName = "transcript_revisions",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "revision"], unique = true)],
)
data class TranscriptRevisionEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val revision: Int,
    val origin: TranscriptOrigin,
    val rawTextEncrypted: String,
    val modelId: String?,
    val createdAtUtcMs: Long,
    val wordsEncrypted: String? = null,
)

@Entity(
    tableName = "word_tokens",
    foreignKeys = [
        ForeignKey(
            entity = TranscriptRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transcriptId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["transcriptId", "position"], unique = true)],
)
data class WordTokenEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transcriptId: String,
    val position: Int,
    val textEncrypted: String,
    val startMs: Long?,
    val endMs: Long?,
    val confidence: Float?,
    val timestampQuality: TimestampQuality,
)

@Entity(
    tableName = "speech_intervals",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "startMs"])],
)
data class SpeechIntervalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val startMs: Long,
    val endMs: Long,
    val detectorVersion: String,
)

@Entity(
    tableName = "metrics",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "revision", "key"], unique = true)],
)
data class MetricEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val revision: Int,
    val key: MetricKey,
    /** Nulo quando [state] é UNAVAILABLE (invariante de `MetricResult`). */
    val value: Double?,
    val unit: String,
    val coverage: Double?,
    val state: MetricState,
    val reason: String?,
    val algorithmVersion: String,
    val paramsJson: String,
)

@Entity(
    tableName = "filler_events",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TranscriptRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transcriptId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["sessionId"]),
        Index(value = ["transcriptId", "tokenStart"]),
    ],
)
data class FillerEventEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val transcriptId: String,
    val tokenStart: Int,
    val tokenEnd: Int,
    val startMs: Long?,
    val endMs: Long?,
    val label: String,
    val state: FillerState,
    val source: FillerSource,
)

@Entity(
    tableName = "training_goals",
    indices = [Index(value = ["mode", "active"])],
)
data class TrainingGoalEntity(
    @PrimaryKey val id: String,
    val mode: SessionMode,
    val metricKey: MetricKey,
    val targetMin: Double?,
    val targetMax: Double?,
    val label: String,
    val createdAtUtcMs: Long,
    val active: Boolean,
)

@Entity(
    tableName = "coach_tips",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId", "createdAtUtcMs"])],
)
data class CoachTipEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val ruleVersion: String,
    val text: String,
    val exercise: String,
    val evidenceRefsJson: String,
    val createdAtUtcMs: Long,
)

@Entity(
    tableName = "model_manifests",
    primaryKeys = ["id", "version"],
)
data class ModelManifestEntity(
    val id: String,
    val version: String,
    val architecture: String,
    /** Idiomas separados por vírgula. */
    val languages: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    val license: String,
    val runtime: String,
    val installState: ModelInstallState,
    val localPath: String?,
)

@Entity(tableName = "consent_grants")
data class ConsentGrantEntity(
    @PrimaryKey val id: String,
    val integration: String,
    val scope: String,
    val grantedAtUtcMs: Long,
    val revokedAtUtcMs: Long?,
    val version: Int,
)

@Entity(
    tableName = "export_jobs",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["sessionId"])],
)
data class ExportJobEntity(
    @PrimaryKey val id: String,
    val sessionId: String?,
    val format: String,
    val status: String,
    val createdAtUtcMs: Long,
    val expiresAtUtcMs: Long?,
)
