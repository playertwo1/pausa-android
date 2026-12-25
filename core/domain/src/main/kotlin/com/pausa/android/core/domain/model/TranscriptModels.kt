package com.pausa.android.core.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class TranscriptOrigin {
    ASR_AUTO,
    USER_EDITED,
}

@Serializable
enum class TimestampQuality {
    EXACT,
    APPROXIMATE,
    SEGMENT_ONLY,
    NONE,
}

@Serializable
data class Word(
    val text: String,
    val startMs: Long?,
    val endMs: Long?,
    val confidence: Float?,
    val timestampQuality: TimestampQuality = TimestampQuality.APPROXIMATE,
)

@Serializable
data class Transcript(
    val rawText: String,
    val words: List<Word>,
    val language: String,
    val modelId: String,
    val origin: TranscriptOrigin = TranscriptOrigin.ASR_AUTO,
)

@Serializable
data class TranscriptRevision(
    val id: String,
    val sessionId: String,
    val revision: Int,
    val origin: TranscriptOrigin,
    val rawText: String,
    val modelId: String?,
    val createdAtUtcMs: Long,
    val words: List<Word> = emptyList(),
)
