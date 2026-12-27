package com.pausa.android

import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.port.AudioPlayer
import com.pausa.android.feature.report.PlaybackWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionPlaybackDelegateTest {
    @Test
    fun togglePlayRange_playsWhenIdleAndPausesWhenPlaying() =
        runTest {
            val player = FakeAudioPlayer()
            val delegate = SessionPlaybackDelegate(scope = this, audioPlayer = player)
            val detail = sampleDetail(withAudio = true)
            val window =
                PlaybackWindow(
                    startMs = 1_000L,
                    endMs = 5_000L,
                    focusStartMs = 2_000L,
                    focusEndMs = 3_000L,
                )

            delegate.togglePlayRange(detail, window)
            advanceUntilIdle()

            assertEquals(1, player.playRangeCalls.size)
            assertEquals(
                "audio-1",
                player.playRangeCalls
                    .single()
                    .first.assetId,
            )
            assertEquals(1_000L, player.playRangeCalls.single().second)
            assertEquals(5_000L, player.playRangeCalls.single().third)

            // While playing, toggling pauses instead of calling playRange again.
            delegate.togglePlayRange(detail, window)
            advanceUntilIdle()

            assertEquals(1, player.pauseCalls)
            assertEquals(1, player.playRangeCalls.size)
        }

    @Test
    fun togglePlayRange_switchesToNewWindowWhenPlayingDifferentWindow() =
        runTest {
            val player = FakeAudioPlayer()
            val delegate = SessionPlaybackDelegate(scope = this, audioPlayer = player)
            val detail = sampleDetail(withAudio = true)
            val firstWindow =
                PlaybackWindow(
                    startMs = 1_000L,
                    endMs = 4_000L,
                    focusStartMs = 2_000L,
                    focusEndMs = 3_000L,
                )
            val secondWindow =
                PlaybackWindow(
                    startMs = 5_000L,
                    endMs = 8_000L,
                    focusStartMs = 6_000L,
                    focusEndMs = 7_000L,
                )

            delegate.togglePlayRange(detail, firstWindow)
            advanceUntilIdle()
            assertEquals(1, player.playRangeCalls.size)

            delegate.togglePlayRange(detail, secondWindow)
            advanceUntilIdle()

            assertEquals(1, player.stopCalls)
            assertEquals(0, player.pauseCalls)
            assertEquals(2, player.playRangeCalls.size)
            assertEquals(5_000L, player.playRangeCalls.last().second)
            assertEquals(8_000L, player.playRangeCalls.last().third)
        }

    @Test
    fun togglePlayRange_isNoOpWhenAudioAssetMissing() =
        runTest {
            val player = FakeAudioPlayer()
            val delegate = SessionPlaybackDelegate(scope = this, audioPlayer = player)

            delegate.togglePlayRange(
                sampleDetail(withAudio = false),
                PlaybackWindow(0L, 2_000L, 500L, 1_500L),
            )
            advanceUntilIdle()

            assertEquals(0, player.playRangeCalls.size)
            assertEquals(0, player.pauseCalls)
        }

    @Test
    fun stopPlayback_delegatesToAudioPlayer() =
        runTest {
            val player = FakeAudioPlayer()
            val delegate = SessionPlaybackDelegate(scope = this, audioPlayer = player)

            delegate.stopPlayback()
            advanceUntilIdle()

            assertEquals(1, player.stopCalls)
        }

    @Test
    fun nullPlayer_doesNotThrow() =
        runTest {
            val delegate = SessionPlaybackDelegate(scope = this, audioPlayer = null)

            delegate.togglePlayRange(
                sampleDetail(withAudio = true),
                PlaybackWindow(0L, 1_000L, 200L, 800L),
            )
            delegate.stopPlayback()
            advanceUntilIdle()
            assertNull(null)
        }

    @Test
    fun togglePlayRange_cancelsPreviousInFlightJobOnRapidToggle() =
        runTest {
            val firstGate = CompletableDeferred<Unit>()
            val secondGate = CompletableDeferred<Unit>()
            var callIndex = 0
            val player =
                FakeAudioPlayer(
                    onPlayRange = {
                        if (++callIndex == 1) firstGate.await() else secondGate.await()
                    },
                )
            val delegate = SessionPlaybackDelegate(scope = this, audioPlayer = player)
            val detail = sampleDetail(withAudio = true)
            val firstWindow = PlaybackWindow(0L, 2_000L, 500L, 1_500L)
            val secondWindow = PlaybackWindow(3_000L, 5_000L, 3_500L, 4_500L)

            delegate.togglePlayRange(detail, firstWindow)
            runCurrent()
            assertEquals(1, player.playRangeCalls.size)
            assertEquals(0, player.cancelledPlayRangeCalls)

            // Rapid second toggle while the first playRange is still suspended cancels the first job.
            delegate.togglePlayRange(detail, secondWindow)
            runCurrent()

            assertEquals(1, player.cancelledPlayRangeCalls)
            assertEquals(2, player.playRangeCalls.size)
            assertEquals(3_000L, player.playRangeCalls.last().second)
            assertEquals(5_000L, player.playRangeCalls.last().third)

            secondGate.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, player.cancelledPlayRangeCalls)
        }

    @Test
    fun stopPlayback_cancelsInFlightPlayRangeJobAndStopsPlayer() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val player = FakeAudioPlayer(onPlayRange = { gate.await() })
            val delegate = SessionPlaybackDelegate(scope = this, audioPlayer = player)

            delegate.togglePlayRange(
                sampleDetail(withAudio = true),
                PlaybackWindow(0L, 2_000L, 500L, 1_500L),
            )
            runCurrent()

            delegate.stopPlayback()
            advanceUntilIdle()

            assertEquals(1, player.cancelledPlayRangeCalls)
            assertEquals(1, player.stopCalls)
            assertFalse(player.isPlaying.value)
        }

    @Test
    fun togglePlayRange_whilePlayingCancelsActiveJobAndPauses() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val player =
                FakeAudioPlayer(
                    markPlayingBeforeSuspend = true,
                    onPlayRange = { gate.await() },
                )
            val delegate = SessionPlaybackDelegate(scope = this, audioPlayer = player)
            val detail = sampleDetail(withAudio = true)
            val window = PlaybackWindow(0L, 2_000L, 500L, 1_500L)

            delegate.togglePlayRange(detail, window)
            runCurrent()

            delegate.togglePlayRange(detail, window)
            advanceUntilIdle()

            assertEquals(1, player.cancelledPlayRangeCalls)
            assertEquals(1, player.pauseCalls)
            assertFalse(player.isPlaying.value)
        }

    @Test
    fun togglePlayRange_whilePlayingDifferentWindowCancelsActiveJobStopsAndPlaysNewWindow() =
        runTest {
            val firstGate = CompletableDeferred<Unit>()
            val secondGate = CompletableDeferred<Unit>()
            var callIndex = 0
            val player =
                FakeAudioPlayer(
                    markPlayingBeforeSuspend = true,
                    onPlayRange = {
                        if (++callIndex == 1) firstGate.await() else secondGate.await()
                    },
                )
            val delegate = SessionPlaybackDelegate(scope = this, audioPlayer = player)
            val detail = sampleDetail(withAudio = true)
            val firstWindow = PlaybackWindow(0L, 2_000L, 500L, 1_500L)
            val secondWindow = PlaybackWindow(3_000L, 5_000L, 3_500L, 4_500L)

            delegate.togglePlayRange(detail, firstWindow)
            runCurrent()

            delegate.togglePlayRange(detail, secondWindow)
            runCurrent()

            assertEquals(1, player.cancelledPlayRangeCalls)
            assertEquals(1, player.stopCalls)
            assertEquals(0, player.pauseCalls)
            assertEquals(2, player.playRangeCalls.size)
            assertEquals(3_000L, player.playRangeCalls.last().second)
            assertEquals(5_000L, player.playRangeCalls.last().third)

            secondGate.complete(Unit)
            advanceUntilIdle()
        }

    private fun sampleDetail(withAudio: Boolean): SessionDetail {
        val asset =
            if (withAudio) {
                AudioAsset(
                    id = "audio-1",
                    privateRelativePath = "audio/1.pcm.enc",
                    codec = "PCM_S16LE",
                    sampleRate = 16_000,
                    channels = 1,
                    numSamples = 32_000L,
                    encrypted = true,
                    sizeBytes = 64_000L,
                    sha256 = null,
                    status = "READY",
                )
            } else {
                null
            }
        return SessionDetail(
            session =
                Session(
                    id = "s-1",
                    createdAtUtcMs = 1_000L,
                    mode = SessionMode.FREE_SPEECH,
                    durationActiveMs = 10_000L,
                    speechMs = 8_000L,
                    status = SessionStatus.SAVED,
                    metricsVersion = "1.0.0",
                    qualityState = QualityState.GOOD,
                    audioId = asset?.id,
                    isAcousticOnly = true,
                ),
            audioAsset = asset,
            segments = emptyList(),
            latestTranscript = null,
            speechIntervals = emptyList(),
            metrics = emptyList(),
            fillers = emptyList(),
            tip = null,
        )
    }

    private class FakeAudioPlayer(
        private val markPlayingBeforeSuspend: Boolean = false,
        private val onPlayRange: suspend () -> Unit = {},
    ) : AudioPlayer {
        private val _isPlaying = MutableStateFlow(false)
        override val isPlaying: StateFlow<Boolean> = _isPlaying
        override val currentPositionMs: StateFlow<Long> = MutableStateFlow(0L)

        val playRangeCalls = mutableListOf<Triple<AudioHandle, Long, Long>>()
        var cancelledPlayRangeCalls = 0
        var pauseCalls = 0
        var stopCalls = 0

        override suspend fun playRange(
            audio: AudioHandle,
            startMs: Long,
            endMs: Long,
        ) {
            playRangeCalls += Triple(audio, startMs, endMs)
            if (markPlayingBeforeSuspend) {
                _isPlaying.value = true
            }
            try {
                onPlayRange()
                _isPlaying.value = true
            } catch (ce: CancellationException) {
                cancelledPlayRangeCalls++
                _isPlaying.value = false
                throw ce
            }
        }

        override suspend fun pause() {
            pauseCalls++
            _isPlaying.value = false
        }

        override suspend fun stop() {
            stopCalls++
            _isPlaying.value = false
        }
    }
}
