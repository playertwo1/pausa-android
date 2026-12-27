package com.pausa.android.core.storage.repository

import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.CaptureSegment
import com.pausa.android.core.domain.model.CoachTip
import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.Interval
import com.pausa.android.core.domain.model.MetricResult
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionSummary
import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.Word
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.db.AudioAssetEntity
import com.pausa.android.core.storage.db.CaptureSegmentEntity
import com.pausa.android.core.storage.db.CoachTipEntity
import com.pausa.android.core.storage.db.FillerEventEntity
import com.pausa.android.core.storage.db.MetricEntity
import com.pausa.android.core.storage.db.SessionEntity
import com.pausa.android.core.storage.db.SessionSummaryRow
import com.pausa.android.core.storage.db.SpeechIntervalEntity
import com.pausa.android.core.storage.db.TrainingGoalEntity
import com.pausa.android.core.storage.db.TranscriptRevisionEntity
import com.pausa.android.core.storage.db.WordTokenEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64

@Serializable
private data class StoredWordDto(
    val t: String,
    val s: Long? = null,
    val e: Long? = null,
    val c: Float? = null,
    val q: TimestampQuality,
)

/** Criptografa e descriptografa campos de texto sensível como Base64 do payload AES-GCM. */
internal class SensitiveTextCodec(
    private val cipher: PayloadCipher,
) {
    private val json =
        Json {
            encodeDefaults = false
            ignoreUnknownKeys = true
        }

    fun seal(text: String): String = Base64.getEncoder().encodeToString(cipher.encrypt(text.toByteArray(Charsets.UTF_8)))

    fun open(sealed: String): String = String(cipher.decrypt(Base64.getDecoder().decode(sealed)), Charsets.UTF_8)

    fun sealWords(words: List<Word>): String {
        val dtos =
            words.map { w ->
                StoredWordDto(
                    t = w.text,
                    s = w.startMs,
                    e = w.endMs,
                    c = w.confidence,
                    q = w.timestampQuality,
                )
            }
        return seal(json.encodeToString(dtos))
    }

    fun openWords(sealed: String): List<Word> {
        val raw = open(sealed)
        val dtos = json.decodeFromString<List<StoredWordDto>>(raw)
        return dtos.map { dto ->
            Word(
                text = dto.t,
                startMs = dto.s,
                endMs = dto.e,
                confidence = dto.c,
                timestampQuality = dto.q,
            )
        }
    }
}

internal fun SessionSummaryRow.toDomain(): SessionSummary =
    SessionSummary(
        session = session.toDomain(),
        wpmGlobal = wpmGlobal,
        pauseMedianMs = pauseMedianMs,
    )

internal fun SessionEntity.toDomain(): Session =
    Session(
        id = id,
        createdAtUtcMs = createdAtUtcMs,
        mode = mode,
        topic = topic,
        goalId = goalId,
        durationActiveMs = durationActiveMs,
        speechMs = speechMs,
        status = status,
        inputType = inputType,
        language = language,
        modelId = modelId,
        metricsVersion = metricsVersion,
        qualityState = qualityState,
        audioId = audioId,
        revision = revision,
        retentionUntilUtcMs = retentionUntilUtcMs,
        isAcousticOnly = isAcousticOnly,
    )

internal fun Session.toEntity(): SessionEntity =
    SessionEntity(
        id = id,
        createdAtUtcMs = createdAtUtcMs,
        mode = mode,
        topic = topic,
        goalId = goalId,
        durationActiveMs = durationActiveMs,
        speechMs = speechMs,
        status = status,
        inputType = inputType,
        language = language,
        modelId = modelId,
        metricsVersion = metricsVersion,
        qualityState = qualityState,
        audioId = audioId,
        revision = revision,
        retentionUntilUtcMs = retentionUntilUtcMs,
        isAcousticOnly = isAcousticOnly,
    )

internal fun AudioAssetEntity.toDomain(): AudioAsset =
    AudioAsset(
        id = id,
        privateRelativePath = privateRelativePath,
        codec = codec,
        sampleRate = sampleRate,
        channels = channels,
        numSamples = numSamples,
        encrypted = encrypted,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        status = status,
    )

internal fun AudioAsset.toEntity(): AudioAssetEntity =
    AudioAssetEntity(
        id = id,
        privateRelativePath = privateRelativePath,
        codec = codec,
        sampleRate = sampleRate,
        channels = channels,
        numSamples = numSamples,
        encrypted = encrypted,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        status = status,
    )

internal fun CaptureSegment.toEntity(): CaptureSegmentEntity =
    CaptureSegmentEntity(
        id = id,
        sessionId = sessionId,
        mediaStartMs = mediaStartMs,
        mediaEndMs = mediaEndMs,
        elapsedStartMs = elapsedStartMs,
        route = route,
        interruptionReason = interruptionReason,
    )

internal fun CaptureSegmentEntity.toDomain(): CaptureSegment =
    CaptureSegment(
        id = id,
        sessionId = sessionId,
        mediaStartMs = mediaStartMs,
        mediaEndMs = mediaEndMs,
        elapsedStartMs = elapsedStartMs,
        route = route,
        interruptionReason = interruptionReason,
    )

internal fun TranscriptRevision.toRevisionEntity(codec: SensitiveTextCodec): TranscriptRevisionEntity =
    TranscriptRevisionEntity(
        id = id,
        sessionId = sessionId,
        revision = revision,
        origin = origin,
        rawTextEncrypted = codec.seal(rawText),
        modelId = modelId,
        createdAtUtcMs = createdAtUtcMs,
        wordsEncrypted = codec.sealWords(words),
    )

internal fun TranscriptRevisionEntity.toDomain(
    rawText: String,
    words: List<Word>,
): TranscriptRevision =
    TranscriptRevision(
        id = id,
        sessionId = sessionId,
        revision = revision,
        origin = origin,
        rawText = rawText,
        modelId = modelId,
        createdAtUtcMs = createdAtUtcMs,
        words = words,
    )

internal fun WordTokenEntity.toDomain(codec: SensitiveTextCodec): Word =
    Word(
        text = codec.open(textEncrypted),
        startMs = startMs,
        endMs = endMs,
        confidence = confidence,
        timestampQuality = timestampQuality,
    )

internal fun SpeechIntervalEntity.toDomain(): Interval = Interval(startMs = startMs, endMs = endMs)

internal fun Interval.toSpeechEntity(
    sessionId: String,
    detectorVersion: String,
): SpeechIntervalEntity =
    SpeechIntervalEntity(
        sessionId = sessionId,
        startMs = startMs,
        endMs = endMs,
        detectorVersion = detectorVersion,
    )

internal fun MetricResult.toEntity(
    sessionId: String,
    revision: Int,
): MetricEntity =
    MetricEntity(
        sessionId = sessionId,
        revision = revision,
        key = key,
        value = value,
        unit = unit,
        coverage = coverage,
        state = state,
        reason = reason,
        algorithmVersion = algorithmVersion,
        paramsJson = paramsJson,
    )

internal fun MetricEntity.toDomain(): MetricResult =
    MetricResult(
        key = key,
        value = value,
        unit = unit,
        coverage = coverage,
        state = state,
        reason = reason,
        algorithmVersion = algorithmVersion,
        paramsJson = paramsJson,
    )

internal fun FillerEvent.toEntity(): FillerEventEntity =
    FillerEventEntity(
        id = id,
        sessionId = sessionId,
        transcriptId = transcriptId,
        tokenStart = tokenStart,
        tokenEnd = tokenEnd,
        startMs = startMs,
        endMs = endMs,
        label = label,
        state = state,
        source = source,
    )

internal fun FillerEventEntity.toDomain(): FillerEvent =
    FillerEvent(
        id = id,
        sessionId = sessionId,
        transcriptId = transcriptId,
        tokenStart = tokenStart,
        tokenEnd = tokenEnd,
        startMs = startMs,
        endMs = endMs,
        label = label,
        state = state,
        source = source,
    )

internal fun CoachTip.toEntity(): CoachTipEntity =
    CoachTipEntity(
        id = id,
        sessionId = sessionId,
        ruleVersion = ruleVersion,
        text = text,
        exercise = exercise,
        evidenceRefsJson = evidenceRefsJson,
        createdAtUtcMs = createdAtUtcMs,
    )

internal fun CoachTipEntity.toDomain(): CoachTip =
    CoachTip(
        id = id,
        sessionId = sessionId,
        ruleVersion = ruleVersion,
        text = text,
        exercise = exercise,
        evidenceRefsJson = evidenceRefsJson,
        createdAtUtcMs = createdAtUtcMs,
    )

internal fun TrainingGoal.toEntity(): TrainingGoalEntity =
    TrainingGoalEntity(
        id = id,
        mode = mode,
        metricKey = metricKey,
        targetMin = targetMin,
        targetMax = targetMax,
        label = label,
        createdAtUtcMs = createdAtUtcMs,
        active = active,
    )

internal fun TrainingGoalEntity.toDomain(): TrainingGoal =
    TrainingGoal(
        id = id,
        mode = mode,
        metricKey = metricKey,
        targetMin = targetMin,
        targetMax = targetMax,
        label = label,
        createdAtUtcMs = createdAtUtcMs,
        active = active,
    )
