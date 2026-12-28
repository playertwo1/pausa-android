package com.pausa.android.core.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.AudioPlaybackError
import com.pausa.android.core.domain.model.AudioPlaybackErrorReason
import com.pausa.android.core.domain.model.PcmLoadResult
import com.pausa.android.core.domain.port.AudioPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Reprodutor de trechos PCM signed 16-bit via [AudioTrack] a partir de bytes descriptografados
 * fornecidos pela camada de armazenamento (SPEC §3.3, §4.1).
 */
class PcmAudioPlayer internal constructor(
    private val pcmProvider: suspend (AudioHandle, startSample: Long, sampleCount: Int) -> PcmLoadResult,
    private val playbackDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val marginMs: Long = DEFAULT_MARGIN_MS,
    private val sinkFactory: (sampleRate: Int, channels: Int, bytesPerFrame: Int) -> PlaybackSink,
) : AudioPlayer {
    constructor(
        pcmProvider: suspend (AudioHandle, startSample: Long, sampleCount: Int) -> PcmLoadResult,
        playbackDispatcher: CoroutineDispatcher = Dispatchers.IO,
        marginMs: Long = DEFAULT_MARGIN_MS,
    ) : this(
        pcmProvider = pcmProvider,
        playbackDispatcher = playbackDispatcher,
        marginMs = marginMs,
        sinkFactory = ::createAudioTrackSink,
    )

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    override val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _playbackError = MutableStateFlow<AudioPlaybackError?>(null)
    override val playbackError: StateFlow<AudioPlaybackError?> = _playbackError.asStateFlow()

    private val playbackGeneration = AtomicLong(0L)
    private val playbackMutex = Mutex()
    private val sinkLock = Any()
    private var activeSink: PlaybackSink? = null

    override fun clearError() {
        _playbackError.value = null
    }

    override suspend fun playRange(
        audio: AudioHandle,
        startMs: Long,
        endMs: Long,
    ) {
        val generation = playbackGeneration.incrementAndGet()
        detachActiveSink(generation, clearError = true)?.stopAndRelease()

        withContext(playbackDispatcher) {
            val sampleRate = audio.sampleRate.coerceAtLeast(1)
            val channels = audio.channels.coerceAtLeast(1)
            val bytesPerFrame = channels * BYTES_PER_SAMPLE

            val range =
                computeSampleRange(
                    audio = audio,
                    startMs = startMs,
                    endMs = endMs,
                    marginMs = marginMs,
                ) ?: return@withContext

            if (!isCurrentGeneration(generation)) return@withContext

            val loaded = pcmProvider(audio, range.startSample, range.sampleCount)
            if (!isCurrentGeneration(generation)) return@withContext

            val pcmBytes =
                when (loaded) {
                    is PcmLoadResult.Success -> loaded.pcmBytes
                    is PcmLoadResult.Failure -> {
                        synchronized(sinkLock) {
                            if (playbackGeneration.get() == generation) {
                                _playbackError.value = loaded.error
                            }
                        }
                        return@withContext
                    }
                }
            val alignedEndByte = (pcmBytes.size / bytesPerFrame) * bytesPerFrame
            if (alignedEndByte <= 0) {
                synchronized(sinkLock) {
                    if (playbackGeneration.get() == generation) {
                        _playbackError.value =
                            AudioPlaybackError(
                                reason = AudioPlaybackErrorReason.CORRUPT_OR_EMPTY,
                                message = "O arquivo de áudio local está vazio ou corrompido.",
                            )
                    }
                }
                return@withContext
            }

            playbackMutex.withLock {
                if (!isCurrentGeneration(generation)) return@withLock

                var sink: PlaybackSink? = null
                try {
                    val createdSink = sinkFactory(sampleRate, channels, bytesPerFrame)
                    val registered =
                        synchronized(sinkLock) {
                            if (playbackGeneration.get() == generation) {
                                activeSink = createdSink
                                _isPlaying.value = true
                                _currentPositionMs.value = range.clampedStartMs
                                true
                            } else {
                                false
                            }
                        }
                    if (!registered) {
                        createdSink.stopAndRelease()
                        return@withLock
                    }
                    sink = createdSink

                    createdSink.play()
                    var offset = 0
                    val chunkBytes = bytesPerFrame * CHUNK_FRAMES

                    while (offset < alignedEndByte && isCurrentGeneration(generation)) {
                        val toWrite = minOf(chunkBytes, alignedEndByte - offset)
                        val written = createdSink.write(pcmBytes, offset, toWrite)
                        if (written <= 0) break

                        offset += written
                        val absoluteFrame = range.startFrame + (offset / bytesPerFrame)
                        if (playbackGeneration.get() == generation) {
                            _currentPositionMs.value = (absoluteFrame * 1_000L) / sampleRate
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    synchronized(sinkLock) {
                        if (playbackGeneration.get() == generation) {
                            _playbackError.value =
                                AudioPlaybackError(
                                    reason = AudioPlaybackErrorReason.OUTPUT_ERROR,
                                    message = "Não foi possível reproduzir o trecho de áudio neste aparelho.",
                                )
                        }
                    }
                } finally {
                    sink?.stopAndRelease()
                    synchronized(sinkLock) {
                        if (sink != null && activeSink === sink) {
                            activeSink = null
                        }
                        if (playbackGeneration.get() == generation) {
                            _isPlaying.value = false
                        }
                    }
                }
            }
        }
    }

    override suspend fun pause() {
        val generation = playbackGeneration.incrementAndGet()
        val sink = detachActiveSink(generation)
        sink?.pause()
        sink?.stopAndRelease()
    }

    override suspend fun stop() {
        val generation = playbackGeneration.incrementAndGet()
        detachActiveSink(generation, clearError = true)?.stopAndRelease()
    }

    private fun detachActiveSink(
        generation: Long,
        clearError: Boolean = false,
    ): PlaybackSink? =
        synchronized(sinkLock) {
            val current = activeSink
            activeSink = null
            if (playbackGeneration.get() == generation) {
                _isPlaying.value = false
                if (clearError) {
                    _playbackError.value = null
                }
            }
            current
        }

    private suspend fun isCurrentGeneration(generation: Long): Boolean = playbackGeneration.get() == generation && currentCoroutineContext().isActive

    internal data class SampleRange(
        val clampedStartMs: Long,
        val startFrame: Long,
        val startSample: Long,
        val sampleCount: Int,
    )

    internal interface PlaybackSink {
        fun play()

        fun write(
            data: ByteArray,
            offset: Int,
            size: Int,
        ): Int

        fun pause()

        fun stopAndRelease()
    }

    private class AudioTrackSink(
        private val track: AudioTrack,
    ) : PlaybackSink {
        private val released = AtomicBoolean(false)

        override fun play() {
            if (released.get()) return
            try {
                track.play()
            } catch (_: IllegalStateException) {
                // Ignora se já liberado.
            }
        }

        override fun write(
            data: ByteArray,
            offset: Int,
            size: Int,
        ): Int {
            if (released.get()) return 0
            return try {
                track.write(data, offset, size)
            } catch (_: IllegalStateException) {
                0
            }
        }

        override fun pause() {
            if (released.get()) return
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                }
            } catch (_: IllegalStateException) {
                // Ignora se já liberado.
            }
        }

        override fun stopAndRelease() {
            if (!released.compareAndSet(false, true)) return
            try {
                if (track.state == AudioTrack.STATE_INITIALIZED &&
                    track.playState != AudioTrack.PLAYSTATE_STOPPED
                ) {
                    track.stop()
                }
            } catch (_: IllegalStateException) {
                // Ignora se já parado.
            } finally {
                try {
                    track.release()
                } catch (_: IllegalStateException) {
                    // Ignora se já liberado.
                }
            }
        }
    }

    companion object {
        const val DEFAULT_MARGIN_MS = 2_000L
        const val BYTES_PER_SAMPLE = 2
        const val CHUNK_FRAMES = 512

        internal fun computeSampleRange(
            audio: AudioHandle,
            startMs: Long,
            endMs: Long,
            marginMs: Long,
        ): SampleRange? {
            val sampleRate = audio.sampleRate.coerceAtLeast(1)
            val channels = audio.channels.coerceAtLeast(1)

            val clampedStartMs = (startMs - marginMs).coerceAtLeast(0L)
            val clampedEndMs = (endMs + marginMs).coerceAtLeast(clampedStartMs)

            val rawStartFrame = (clampedStartMs * sampleRate.toLong()) / 1_000L
            val rawEndFrame = (clampedEndMs * sampleRate.toLong()) / 1_000L

            val startFrame: Long
            val endFrame: Long
            if (audio.numSamples > 0L) {
                val maxFrames = audio.numSamples / channels.toLong()
                startFrame = rawStartFrame.coerceIn(0L, maxFrames)
                endFrame = rawEndFrame.coerceIn(startFrame, maxFrames)
            } else {
                startFrame = rawStartFrame.coerceAtLeast(0L)
                endFrame = rawEndFrame.coerceAtLeast(startFrame)
            }

            val startSample = startFrame * channels.toLong()
            val rawSampleCount = (endFrame - startFrame) * channels.toLong()
            if (rawSampleCount <= 0L) return null

            val maxFrameAlignedSamples = ((Int.MAX_VALUE / channels) * channels).toLong()
            val sampleCount = rawSampleCount.coerceAtMost(maxFrameAlignedSamples).toInt()
            if (sampleCount <= 0) return null

            return SampleRange(
                clampedStartMs = clampedStartMs,
                startFrame = startFrame,
                startSample = startSample,
                sampleCount = sampleCount,
            )
        }

        private fun createAudioTrackSink(
            sampleRate: Int,
            channels: Int,
            bytesPerFrame: Int,
        ): PlaybackSink {
            val channelMask =
                if (channels <= 1) {
                    AudioFormat.CHANNEL_OUT_MONO
                } else {
                    AudioFormat.CHANNEL_OUT_STEREO
                }
            val minBufferSize =
                AudioTrack
                    .getMinBufferSize(
                        sampleRate,
                        channelMask,
                        AudioFormat.ENCODING_PCM_16BIT,
                    ).coerceAtLeast(bytesPerFrame * CHUNK_FRAMES)

            val track =
                AudioTrack
                    .Builder()
                    .setAudioAttributes(
                        AudioAttributes
                            .Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    ).setAudioFormat(
                        AudioFormat
                            .Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(channelMask)
                            .build(),
                    ).setBufferSizeInBytes(minBufferSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

            return AudioTrackSink(track)
        }
    }
}
