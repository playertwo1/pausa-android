package com.pausa.android.core.storage

import com.pausa.android.core.domain.model.InputType
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.SessionDetailUiState
import com.pausa.android.core.domain.model.SessionKeyUnavailableReason
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.storage.crypto.InMemoryAesGcmCipher
import com.pausa.android.core.storage.crypto.KeyUnavailableException
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.db.AudioAssetEntity
import com.pausa.android.core.storage.db.CaptureSegmentEntity
import com.pausa.android.core.storage.db.CoachTipEntity
import com.pausa.android.core.storage.db.FillerEventEntity
import com.pausa.android.core.storage.db.MetricEntity
import com.pausa.android.core.storage.db.PausaDao
import com.pausa.android.core.storage.db.SessionEntity
import com.pausa.android.core.storage.db.SpeechIntervalEntity
import com.pausa.android.core.storage.db.TranscriptRevisionEntity
import com.pausa.android.core.storage.db.WordTokenEntity
import com.pausa.android.core.storage.repository.SensitiveTextCodec
import com.pausa.android.core.storage.repository.observeDetailStateFromDao
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class SessionDetailStateTest {
    @Test
    fun observeDetailState_emitsLoadingThenNotFoundWhenSessionMissing() =
        runTest {
            val dao = fakeDao(session = null)
            val codec = SensitiveTextCodec(InMemoryAesGcmCipher())

            val states = observeDetailStateFromDao(dao, codec, "missing-id").toList()

            assertEquals(
                listOf(
                    SessionDetailUiState.Loading,
                    SessionDetailUiState.NotFound("missing-id"),
                ),
                states,
            )
        }

    @Test
    fun observeDetailState_emitsKeyUnavailableWithReasonWhenTranscriptDecryptionFails() =
        runTest {
            val encryptingCipher = InMemoryAesGcmCipher()
            val encryptedText = SensitiveTextCodec(encryptingCipher).seal("texto confidencial")
            val failingCipher =
                object : PayloadCipher {
                    override fun encrypt(plaintext: ByteArray): ByteArray = plaintext

                    override fun decrypt(ciphertext: ByteArray): ByteArray =
                        throw KeyUnavailableException(
                            reason = KeyUnavailableException.Reason.KEY_INVALIDATED,
                            message = "chave invalidada",
                        )
                }
            val dao =
                fakeDao(
                    session = sampleSessionEntity("s-1"),
                    transcript =
                        TranscriptRevisionEntity(
                            id = "tr-1",
                            sessionId = "s-1",
                            revision = 1,
                            origin = TranscriptOrigin.ASR_AUTO,
                            rawTextEncrypted = encryptedText,
                            modelId = "m-1",
                            createdAtUtcMs = 1_000L,
                        ),
                )

            val states = observeDetailStateFromDao(dao, SensitiveTextCodec(failingCipher), "s-1").toList()

            assertEquals(SessionDetailUiState.Loading, states.first())
            val finalState = states.last()
            assertTrue(finalState is SessionDetailUiState.KeyUnavailable)
            val unavailable = finalState as SessionDetailUiState.KeyUnavailable
            assertEquals("s-1", unavailable.sessionId)
            assertEquals(SessionKeyUnavailableReason.KEY_INVALIDATED, unavailable.reason)
        }

    @Test
    fun observeDetailState_emitsKeyUnavailableWhenWordDecryptionFailsWithWrongKey() =
        runTest {
            val cipherA = InMemoryAesGcmCipher()
            val cipherB = InMemoryAesGcmCipher()
            val dao =
                fakeDao(
                    session = sampleSessionEntity("s-2"),
                    transcript =
                        TranscriptRevisionEntity(
                            id = "tr-2",
                            sessionId = "s-2",
                            revision = 1,
                            origin = TranscriptOrigin.ASR_AUTO,
                            rawTextEncrypted = SensitiveTextCodec(cipherB).seal("ok"),
                            modelId = "m-1",
                            createdAtUtcMs = 1_000L,
                        ),
                    words =
                        listOf(
                            WordTokenEntity(
                                transcriptId = "tr-2",
                                position = 0,
                                textEncrypted = SensitiveTextCodec(cipherA).seal("palavra"),
                                startMs = 0L,
                                endMs = 500L,
                                confidence = 0.9f,
                                timestampQuality = TimestampQuality.EXACT,
                            ),
                        ),
                )

            val states = observeDetailStateFromDao(dao, SensitiveTextCodec(cipherB), "s-2").toList()

            assertEquals(SessionDetailUiState.Loading, states.first())
            val finalState = states.last()
            assertTrue(finalState is SessionDetailUiState.KeyUnavailable)
            assertEquals(
                SessionKeyUnavailableReason.AUTHENTICATION_FAILED,
                (finalState as SessionDetailUiState.KeyUnavailable).reason,
            )
        }

    @Test
    fun observeDetailState_emitsReadyWhenDecryptionSucceeds() =
        runTest {
            val cipher = InMemoryAesGcmCipher()
            val codec = SensitiveTextCodec(cipher)
            val dao =
                fakeDao(
                    session = sampleSessionEntity("s-ok"),
                    transcript =
                        TranscriptRevisionEntity(
                            id = "tr-ok",
                            sessionId = "s-ok",
                            revision = 1,
                            origin = TranscriptOrigin.ASR_AUTO,
                            rawTextEncrypted = codec.seal("olá mundo"),
                            modelId = "m-1",
                            createdAtUtcMs = 1_000L,
                        ),
                )

            val states = observeDetailStateFromDao(dao, codec, "s-ok").toList()

            assertEquals(SessionDetailUiState.Loading, states.first())
            val ready = states.last() as SessionDetailUiState.Ready
            assertEquals("s-ok", ready.detail.session.id)
            assertEquals("olá mundo", ready.detail.latestTranscript?.rawText)
        }

    private fun sampleSessionEntity(id: String) =
        SessionEntity(
            id = id,
            createdAtUtcMs = 1_000L,
            mode = SessionMode.FREE_SPEECH,
            topic = null,
            goalId = null,
            durationActiveMs = 10_000L,
            speechMs = 5_000L,
            status = SessionStatus.SAVED,
            inputType = InputType.MICROPHONE,
            language = "pt-BR",
            modelId = "m-1",
            metricsVersion = "1.0.0",
            qualityState = QualityState.GOOD,
            audioId = null,
            revision = 1,
            retentionUntilUtcMs = null,
            isAcousticOnly = false,
        )

    private fun fakeDao(
        session: SessionEntity?,
        transcript: TranscriptRevisionEntity? = null,
        words: List<WordTokenEntity> = emptyList(),
    ): PausaDao =
        Proxy.newProxyInstance(
            PausaDao::class.java.classLoader,
            arrayOf(PausaDao::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "observeSession" -> flowOf(session)
                "observeLatestTranscript" -> flowOf(transcript)
                "observeAudioAsset" -> flowOf<AudioAssetEntity?>(null)
                "observeSegments" -> flowOf(emptyList<CaptureSegmentEntity>())
                "observeWords" -> flowOf(words)
                "observeSpeechIntervals" -> flowOf(emptyList<SpeechIntervalEntity>())
                "observeMetrics" -> flowOf(emptyList<MetricEntity>())
                "observeFillers" -> flowOf(emptyList<FillerEventEntity>())
                "observeLatestTip" -> flowOf<CoachTipEntity?>(null)
                else -> error("Método não esperado no fakeDao: ${method.name}")
            }
        } as PausaDao
}
