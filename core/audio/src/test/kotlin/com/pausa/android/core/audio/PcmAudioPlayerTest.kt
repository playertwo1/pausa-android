package com.pausa.android.core.audio

import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.AudioPlaybackError
import com.pausa.android.core.domain.model.AudioPlaybackErrorReason
import com.pausa.android.core.domain.model.PcmLoadResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PcmAudioPlayerTest {

    private val sampleHandle = AudioHandle(
        assetId = "asset-1",
        path = "missing.pcme",
        sampleRate = 16_000,
        channels = 1,
        numSamples = 16_000L,
        encrypted = true,
    )

    @Test
    fun playRange_emitsTypedErrorWhenPcmProviderFails() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val expectedError = AudioPlaybackError(
            reason = AudioPlaybackErrorReason.FILE_MISSING,
            message = "O arquivo de áudio local não foi encontrado neste aparelho.",
        )
        val player = PcmAudioPlayer(
            pcmProvider = { PcmLoadResult.Failure(expectedError) },
            playbackDispatcher = dispatcher,
            marginMs = 0L,
        )

        player.playRange(sampleHandle, 0L, 1_000L)

        assertFalse(player.isPlaying.value)
        assertEquals(expectedError, player.playbackError.value)
    }

    @Test
    fun playRange_emitsCorruptOrEmptyErrorWhenPcmBytesAreEmpty() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val player = PcmAudioPlayer(
            pcmProvider = { PcmLoadResult.Success(ByteArray(0)) },
            playbackDispatcher = dispatcher,
            marginMs = 0L,
        )

        player.playRange(sampleHandle, 0L, 1_000L)

        val error = player.playbackError.value
        assertNotNull(error)
        assertEquals(AudioPlaybackErrorReason.CORRUPT_OR_EMPTY, error!!.reason)
    }

    @Test
    fun clearErrorAndStop_clearPlaybackError() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val player = PcmAudioPlayer(
            pcmProvider = {
                PcmLoadResult.Failure(
                    AudioPlaybackError(
                        reason = AudioPlaybackErrorReason.DECRYPTION_FAILED,
                        message = "Não foi possível descriptografar o áudio local.",
                    ),
                )
            },
            playbackDispatcher = dispatcher,
            marginMs = 0L,
        )

        player.playRange(sampleHandle, 0L, 1_000L)
        assertNotNull(player.playbackError.value)

        player.clearError()
        assertNull(player.playbackError.value)

        player.playRange(sampleHandle, 0L, 1_000L)
        assertNotNull(player.playbackError.value)

        player.stop()
        assertNull(player.playbackError.value)
    }
}
