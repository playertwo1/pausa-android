package com.pausa.android.core.audio

import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.AudioPlaybackError
import com.pausa.android.core.domain.model.AudioPlaybackErrorReason
import com.pausa.android.core.domain.model.PcmLoadResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PcmAudioPlayerTest {
    private fun handle(
        sampleRate: Int = 16_000,
        channels: Int = 1,
        numSamples: Long = 16_000L * 60L,
        path: String = "test.pcme",
    ) = AudioHandle(
        assetId = "asset-1",
        path = path,
        sampleRate = sampleRate,
        channels = channels,
        numSamples = numSamples,
        encrypted = true,
    )

    @Test
    fun playRange_emitsTypedErrorWhenPcmProviderFails() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val expectedError =
                AudioPlaybackError(
                    reason = AudioPlaybackErrorReason.FILE_MISSING,
                    message = "O arquivo de áudio local não foi encontrado neste aparelho.",
                )
            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ -> PcmLoadResult.Failure(expectedError) },
                    playbackDispatcher = dispatcher,
                    marginMs = 0L,
                    sinkFactory = { _, _, _ -> RecordingPlaybackSink() },
                )

            player.playRange(handle(numSamples = 16_000L, path = "missing.pcme"), 0L, 1_000L)

            assertFalse(player.isPlaying.value)
            assertEquals(expectedError, player.playbackError.value)
        }

    @Test
    fun playRange_emitsCorruptOrEmptyErrorWhenPcmBytesAreEmpty() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ -> PcmLoadResult.Success(ByteArray(0)) },
                    playbackDispatcher = dispatcher,
                    marginMs = 0L,
                    sinkFactory = { _, _, _ -> RecordingPlaybackSink() },
                )

            player.playRange(handle(numSamples = 16_000L), 0L, 1_000L)

            val error = player.playbackError.value
            assertNotNull(error)
            assertEquals(AudioPlaybackErrorReason.CORRUPT_OR_EMPTY, error!!.reason)
        }

    @Test
    fun playRange_emitsOutputErrorWhenSinkThrows() =
        runTest {
            val dispatcher = UnconfinedTestDispatcher(testScheduler)
            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ -> PcmLoadResult.Success(ByteArray(32)) },
                    playbackDispatcher = dispatcher,
                    marginMs = 0L,
                    sinkFactory = { _, _, _ -> error("AudioTrack init failed") },
                )

            player.playRange(handle(numSamples = 16_000L), 0L, 1_000L)

            assertFalse(player.isPlaying.value)
            val error = player.playbackError.value
            assertNotNull(error)
            assertEquals(AudioPlaybackErrorReason.OUTPUT_ERROR, error!!.reason)
        }

    @Test
    fun clearErrorAndStop_clearPlaybackError() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ ->
                        PcmLoadResult.Failure(
                            AudioPlaybackError(
                                reason = AudioPlaybackErrorReason.DECRYPTION_FAILED,
                                message = "Não foi possível descriptografar o áudio local.",
                            ),
                        )
                    },
                    playbackDispatcher = dispatcher,
                    marginMs = 0L,
                    sinkFactory = { _, _, _ -> RecordingPlaybackSink() },
                )

            val sampleHandle = handle(numSamples = 16_000L, path = "missing.pcme")
            player.playRange(sampleHandle, 0L, 1_000L)
            assertNotNull(player.playbackError.value)

            player.clearError()
            assertNull(player.playbackError.value)

            player.playRange(sampleHandle, 0L, 1_000L)
            assertNotNull(player.playbackError.value)

            player.stop()
            assertNull(player.playbackError.value)
        }

    @Test
    fun `computeSampleRange calculates exact mono sample bounds without margin`() {
        val range =
            PcmAudioPlayer.computeSampleRange(
                audio = handle(sampleRate = 16_000, channels = 1, numSamples = 960_000L),
                startMs = 10_000L,
                endMs = 14_000L,
                marginMs = 0L,
            )

        assertNotNull(range)
        assertEquals(10_000L, range!!.clampedStartMs)
        assertEquals(160_000L, range.startFrame)
        assertEquals(160_000L, range.startSample)
        assertEquals(64_000, range.sampleCount)
    }

    @Test
    fun `computeSampleRange multiplies startSample and sampleCount by channel count for stereo`() {
        val range =
            PcmAudioPlayer.computeSampleRange(
                audio = handle(sampleRate = 48_000, channels = 2, numSamples = 48_000L * 2L * 10L),
                startMs = 1_000L,
                endMs = 2_500L,
                marginMs = 0L,
            )

        assertNotNull(range)
        assertEquals(1_000L, range!!.clampedStartMs)
        assertEquals(48_000L, range.startFrame)
        assertEquals(96_000L, range.startSample)
        assertEquals(144_000, range.sampleCount)
    }

    @Test
    fun `computeSampleRange clamps startSample to 0 when startMs minus marginMs is negative`() {
        val range =
            PcmAudioPlayer.computeSampleRange(
                audio = handle(sampleRate = 16_000, channels = 1, numSamples = 960_000L),
                startMs = 500L,
                endMs = 2_000L,
                marginMs = 2_000L,
            )

        assertNotNull(range)
        assertEquals(0L, range!!.clampedStartMs)
        assertEquals(0L, range.startFrame)
        assertEquals(0L, range.startSample)
        // endMs + marginMs = 4_000ms -> 64_000 samples
        assertEquals(64_000, range.sampleCount)
    }

    @Test
    fun `computeSampleRange clamps end to audio numSamples when numSamples is positive`() {
        val range =
            PcmAudioPlayer.computeSampleRange(
                audio = handle(sampleRate = 16_000, channels = 1, numSamples = 48_000L), // 3 seconds
                startMs = 2_000L,
                endMs = 10_000L,
                marginMs = 0L,
            )

        assertNotNull(range)
        assertEquals(32_000L, range!!.startSample)
        assertEquals(16_000, range.sampleCount)
    }

    @Test
    fun `computeSampleRange allows unbounded request when numSamples is zero`() {
        val range =
            PcmAudioPlayer.computeSampleRange(
                audio = handle(sampleRate = 16_000, channels = 1, numSamples = 0L),
                startMs = 5_000L,
                endMs = 9_000L,
                marginMs = 0L,
            )

        assertNotNull(range)
        assertEquals(80_000L, range!!.startSample)
        assertEquals(64_000, range.sampleCount)
    }

    @Test
    fun `computeSampleRange returns null for zero-length or past-EOF ranges`() {
        assertNull(
            PcmAudioPlayer.computeSampleRange(
                audio = handle(numSamples = 160_000L),
                startMs = 5_000L,
                endMs = 5_000L,
                marginMs = 0L,
            ),
        )
        assertNull(
            PcmAudioPlayer.computeSampleRange(
                audio = handle(numSamples = 160_000L),
                startMs = 6_000L,
                endMs = 4_000L,
                marginMs = 0L,
            ),
        )
        assertNull(
            PcmAudioPlayer.computeSampleRange(
                audio = handle(numSamples = 32_000L), // 2s
                startMs = 5_000L,
                endMs = 7_000L,
                marginMs = 0L,
            ),
        )
    }

    @Test
    fun `playRange returns early without calling pcmProvider when sampleCount is zero`() =
        runTest {
            var providerCalls = 0
            var sinkCreated = false
            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ ->
                        providerCalls++
                        PcmLoadResult.Success(ByteArray(1024))
                    },
                    playbackDispatcher = UnconfinedTestDispatcher(testScheduler),
                    marginMs = 0L,
                    sinkFactory = { _, _, _ ->
                        sinkCreated = true
                        RecordingPlaybackSink()
                    },
                )

            player.playRange(handle(numSamples = 160_000L), startMs = 3_000L, endMs = 3_000L)

            assertEquals(0, providerCalls)
            assertFalse(sinkCreated)
            assertFalse(player.isPlaying.value)
        }

    @Test
    fun `playRange passes bounded range to provider and tracks absolute currentPositionMs`() =
        runTest {
            val observedRequests = mutableListOf<Pair<Long, Int>>()
            val observedPositions = mutableListOf<Long>()
            lateinit var player: PcmAudioPlayer
            val sink =
                RecordingPlaybackSink(
                    onWrite = { observedPositions.add(player.currentPositionMs.value) },
                )

            // 16 kHz mono, 4-second snippet from 10_000ms to 14_000ms -> 64_000 samples -> 128_000 bytes
            val expectedBytes = ByteArray(64_000 * 2) { (it % 127).toByte() }

            player =
                PcmAudioPlayer(
                    pcmProvider = { _, startSample, sampleCount ->
                        observedRequests.add(startSample to sampleCount)
                        PcmLoadResult.Success(expectedBytes)
                    },
                    playbackDispatcher = UnconfinedTestDispatcher(testScheduler),
                    marginMs = 0L,
                    sinkFactory = { _, _, _ -> sink },
                )

            player.playRange(
                audio = handle(sampleRate = 16_000, channels = 1, numSamples = 960_000L),
                startMs = 10_000L,
                endMs = 14_000L,
            )

            assertEquals(listOf(160_000L to 64_000), observedRequests)
            assertArrayEquals(expectedBytes, sink.writtenBytes())
            assertTrue(sink.played)
            assertTrue(sink.released)
            assertFalse(player.isPlaying.value)
            assertNull(player.playbackError.value)
            // Before the first write completes, position starts at clampedStartMs (10_000ms).
            assertEquals(10_000L, observedPositions.first())
            // After all 64_000 frames are written, absolute session position reaches 14_000ms.
            assertEquals(14_000L, player.currentPositionMs.value)
        }

    @Test
    fun `playRange clamps negative startMs minus marginMs to 0 and tracks absolute ms`() =
        runTest {
            val observedRequests = mutableListOf<Pair<Long, Int>>()
            val sink = RecordingPlaybackSink()

            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, startSample, sampleCount ->
                        observedRequests.add(startSample to sampleCount)
                        PcmLoadResult.Success(ByteArray(sampleCount * PcmAudioPlayer.BYTES_PER_SAMPLE))
                    },
                    playbackDispatcher = UnconfinedTestDispatcher(testScheduler),
                    marginMs = 2_000L,
                    sinkFactory = { _, _, _ -> sink },
                )

            player.playRange(
                audio = handle(sampleRate = 16_000, channels = 1, numSamples = 960_000L),
                startMs = 500L,
                endMs = 1_500L,
            )

            // clampedStartMs = 0, clampedEndMs = 3_500 -> startSample = 0, sampleCount = 56_000
            assertEquals(listOf(0L to 56_000), observedRequests)
            assertEquals(56_000 * 2, sink.writtenBytes().size)
            assertEquals(3_500L, player.currentPositionMs.value)
        }

    @Test
    fun `playRange aligns write limit to whole frames when provider returns trailing partial bytes`() =
        runTest {
            val sink = RecordingPlaybackSink()
            // Stereo 16-bit -> bytesPerFrame = 4. Return 11 bytes (2 whole frames = 8 bytes + 3 trailing).
            val unalignedBytes = ByteArray(11) { (it + 1).toByte() }

            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ -> PcmLoadResult.Success(unalignedBytes) },
                    playbackDispatcher = UnconfinedTestDispatcher(testScheduler),
                    marginMs = 0L,
                    sinkFactory = { _, _, _ -> sink },
                )

            player.playRange(
                audio = handle(sampleRate = 16_000, channels = 2, numSamples = 64_000L),
                startMs = 0L,
                endMs = 100L,
            )

            assertArrayEquals(unalignedBytes.copyOf(8), sink.writtenBytes())
        }

    @Test
    fun `playRange returns early when provider returns fewer bytes than one frame`() =
        runTest {
            var sinkCreated = false
            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ -> PcmLoadResult.Success(ByteArray(3)) }, // Stereo requires 4 bytes per frame
                    playbackDispatcher = UnconfinedTestDispatcher(testScheduler),
                    marginMs = 0L,
                    sinkFactory = { _, _, _ ->
                        sinkCreated = true
                        RecordingPlaybackSink()
                    },
                )

            player.playRange(
                audio = handle(sampleRate = 16_000, channels = 2, numSamples = 64_000L),
                startMs = 0L,
                endMs = 100L,
            )

            assertFalse(sinkCreated)
            assertEquals(AudioPlaybackErrorReason.CORRUPT_OR_EMPTY, player.playbackError.value?.reason)
        }

    @Test
    fun `stop during pcmProvider suspension prevents sink creation and playback`() =
        runTest {
            val pcmDeferred = CompletableDeferred<PcmLoadResult>()
            var sinkCreated = false
            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ -> pcmDeferred.await() },
                    playbackDispatcher = StandardTestDispatcher(testScheduler),
                    marginMs = 0L,
                    sinkFactory = { _, _, _ ->
                        sinkCreated = true
                        RecordingPlaybackSink()
                    },
                )

            val playJob =
                launch {
                    player.playRange(handle(), startMs = 0L, endMs = 100L)
                }
            runCurrent()

            player.stop()
            pcmDeferred.complete(PcmLoadResult.Success(ByteArray(1_024) { 1 }))
            advanceUntilIdle()
            playJob.join()

            assertFalse(sinkCreated)
            assertFalse(player.isPlaying.value)
        }

    @Test
    fun `pause during pcmProvider suspension prevents sink creation and playback`() =
        runTest {
            val pcmDeferred = CompletableDeferred<PcmLoadResult>()
            var sinkCreated = false
            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ -> pcmDeferred.await() },
                    playbackDispatcher = StandardTestDispatcher(testScheduler),
                    marginMs = 0L,
                    sinkFactory = { _, _, _ ->
                        sinkCreated = true
                        RecordingPlaybackSink()
                    },
                )

            val playJob =
                launch {
                    player.playRange(handle(), startMs = 0L, endMs = 100L)
                }
            runCurrent()

            player.pause()
            pcmDeferred.complete(PcmLoadResult.Success(ByteArray(1_024) { 1 }))
            advanceUntilIdle()
            playJob.join()

            assertFalse(sinkCreated)
            assertFalse(player.isPlaying.value)
        }

    @Test
    fun `overlapping playRange calls ignore stale provider result and keep newer playback`() =
        runTest {
            val firstDeferred = CompletableDeferred<PcmLoadResult>()
            val secondDeferred = CompletableDeferred<PcmLoadResult>()
            var providerCalls = 0
            val createdSinks = mutableListOf<RecordingPlaybackSink>()
            val firstBytes = ByteArray(PcmAudioPlayer.CHUNK_FRAMES * 2) { 1 }
            val secondBytes = ByteArray(PcmAudioPlayer.CHUNK_FRAMES * 2) { 2 }

            val player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ ->
                        when (++providerCalls) {
                            1 -> firstDeferred.await()
                            else -> secondDeferred.await()
                        }
                    },
                    playbackDispatcher = StandardTestDispatcher(testScheduler),
                    marginMs = 0L,
                    sinkFactory = { _, _, _ ->
                        RecordingPlaybackSink().also { createdSinks.add(it) }
                    },
                )

            val firstJob =
                launch {
                    player.playRange(handle(), startMs = 0L, endMs = 100L)
                }
            runCurrent()

            val secondJob =
                launch {
                    player.playRange(handle(), startMs = 1_000L, endMs = 1_100L)
                }
            runCurrent()

            secondDeferred.complete(PcmLoadResult.Success(secondBytes))
            runCurrent()

            // Resolving the stale first provider after the second call must not create a sink.
            firstDeferred.complete(PcmLoadResult.Success(firstBytes))
            advanceUntilIdle()
            firstJob.join()
            secondJob.join()

            assertEquals(1, createdSinks.size)
            assertArrayEquals(secondBytes, createdSinks.single().writtenBytes())
            assertTrue(createdSinks.single().played)
            assertTrue(createdSinks.single().released)
            assertFalse(player.isPlaying.value)
        }

    @Test
    fun `overlapping playRange interrupts active sink and guarded finally preserves newer sink`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val firstBytes = ByteArray(PcmAudioPlayer.CHUNK_FRAMES * 2 * 2) { 1 }
            val secondBytes = ByteArray(PcmAudioPlayer.CHUNK_FRAMES * 2) { 2 }
            var providerCalls = 0
            var activeCount = 0
            var maxConcurrentSinks = 0
            var secondObservedPlaying = false
            var secondJob: Job? = null
            val createdSinks = mutableListOf<RecordingPlaybackSink>()
            lateinit var player: PcmAudioPlayer

            player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ ->
                        PcmLoadResult.Success(if (++providerCalls == 1) firstBytes else secondBytes)
                    },
                    playbackDispatcher = dispatcher,
                    marginMs = 0L,
                    sinkFactory = { _, _, _ ->
                        val index = createdSinks.size
                        RecordingPlaybackSink(
                            onPlay = {
                                activeCount++
                                if (activeCount > maxConcurrentSinks) {
                                    maxConcurrentSinks = activeCount
                                }
                            },
                            onWrite = {
                                if (index == 0 && secondJob == null) {
                                    // Start second playRange immediately while first sink is mid-write.
                                    secondJob =
                                        launch(start = CoroutineStart.UNDISPATCHED) {
                                            player.playRange(handle(), startMs = 2_000L, endMs = 2_100L)
                                        }
                                } else if (index == 1) {
                                    secondObservedPlaying = player.isPlaying.value
                                }
                            },
                            onRelease = {
                                activeCount = (activeCount - 1).coerceAtLeast(0)
                            },
                        ).also { createdSinks.add(it) }
                    },
                )

            val firstJob =
                launch {
                    player.playRange(handle(), startMs = 0L, endMs = 100L)
                }
            advanceUntilIdle()
            firstJob.join()
            secondJob?.join()

            assertEquals(2, createdSinks.size)
            assertEquals(1, maxConcurrentSinks)
            // First sink should be interrupted after writing only its first chunk.
            assertEquals(PcmAudioPlayer.CHUNK_FRAMES * 2, createdSinks[0].writtenBytes().size)
            assertTrue(createdSinks[0].released)
            // Second sink should play completely with isPlaying == true and clean up after.
            assertTrue(secondObservedPlaying)
            assertArrayEquals(secondBytes, createdSinks[1].writtenBytes())
            assertTrue(createdSinks[1].played)
            assertTrue(createdSinks[1].released)
            assertFalse(player.isPlaying.value)
        }

    @Test
    fun `stale playRange returning failure from pcmProvider does not clear newer generation state`() =
        runTest {
            val firstDeferred = CompletableDeferred<PcmLoadResult>()
            val secondBytes = ByteArray(PcmAudioPlayer.CHUNK_FRAMES * 2) { 3 }
            var providerCalls = 0
            var isPlayingAfterStaleFailure = false
            lateinit var player: PcmAudioPlayer

            player =
                PcmAudioPlayer(
                    pcmProvider = { _, _, _ ->
                        if (++providerCalls == 1) {
                            firstDeferred.await()
                        } else {
                            PcmLoadResult.Success(secondBytes)
                        }
                    },
                    playbackDispatcher = StandardTestDispatcher(testScheduler),
                    marginMs = 0L,
                    sinkFactory = { _, _, _ ->
                        RecordingPlaybackSink(
                            onWrite = {
                                firstDeferred.complete(
                                    PcmLoadResult.Failure(
                                        AudioPlaybackError(
                                            reason = AudioPlaybackErrorReason.DECRYPTION_FAILED,
                                            message = "Falha simulada",
                                        ),
                                    ),
                                )
                                isPlayingAfterStaleFailure = player.isPlaying.value
                            },
                        )
                    },
                )

            val firstJob =
                launch {
                    player.playRange(handle(), startMs = 0L, endMs = 100L)
                }
            runCurrent()

            val secondJob =
                launch {
                    player.playRange(handle(), startMs = 1_000L, endMs = 1_100L)
                }
            advanceUntilIdle()
            firstJob.join()
            secondJob.join()

            assertTrue(isPlayingAfterStaleFailure)
            assertFalse(player.isPlaying.value)
            assertNull(player.playbackError.value)
        }

    private class RecordingPlaybackSink(
        private val onPlay: () -> Unit = {},
        private val onWrite: () -> Unit = {},
        private val onRelease: () -> Unit = {},
    ) : PcmAudioPlayer.PlaybackSink {
        var played = false
            private set
        var released = false
            private set
        private val chunks = mutableListOf<ByteArray>()

        override fun play() {
            played = true
            onPlay()
        }

        override fun write(
            data: ByteArray,
            offset: Int,
            size: Int,
        ): Int {
            onWrite()
            chunks.add(data.copyOfRange(offset, offset + size))
            return size
        }

        override fun pause() = Unit

        override fun stopAndRelease() {
            if (!released) {
                released = true
                onRelease()
            }
        }

        fun writtenBytes(): ByteArray {
            val total = chunks.sumOf { it.size }
            val out = ByteArray(total)
            var pos = 0
            for (chunk in chunks) {
                System.arraycopy(chunk, 0, out, pos, chunk.size)
                pos += chunk.size
            }
            return out
        }
    }
}
