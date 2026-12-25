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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reprodutor de trechos PCM signed 16-bit via [AudioTrack] a partir de bytes descriptografados
 * fornecidos pela camada de armazenamento (SPEC §3.3, §4.1).
 */
class PcmAudioPlayer(
    private val pcmProvider: suspend (AudioHandle) -> PcmLoadResult,
    private val playbackDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val marginMs: Long = DEFAULT_MARGIN_MS,
) : AudioPlayer {

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    override val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _playbackError = MutableStateFlow<AudioPlaybackError?>(null)
    override val playbackError: StateFlow<AudioPlaybackError?> = _playbackError.asStateFlow()

    private val stopRequested = AtomicBoolean(false)

    @Volatile
    private var activeTrack: AudioTrack? = null

    override fun clearError() {
        _playbackError.value = null
    }

    override suspend fun playRange(audio: AudioHandle, startMs: Long, endMs: Long) {
        stop()
        stopRequested.set(false)
        _playbackError.value = null

        withContext(playbackDispatcher) {
            val pcmBytes = when (val loaded = pcmProvider(audio)) {
                is PcmLoadResult.Success -> loaded.pcmBytes
                is PcmLoadResult.Failure -> {
                    _playbackError.value = loaded.error
                    return@withContext
                }
            }
            if (pcmBytes.isEmpty()) {
                _playbackError.value = AudioPlaybackError(
                    reason = AudioPlaybackErrorReason.CORRUPT_OR_EMPTY,
                    message = "O arquivo de áudio local está vazio ou corrompido.",
                )
                return@withContext
            }

            val bytesPerFrame = audio.channels.coerceAtLeast(1) * BYTES_PER_SAMPLE
            val totalFrames = pcmBytes.size / bytesPerFrame
            val totalDurationMs = (totalFrames.toLong() * 1_000L) / audio.sampleRate.coerceAtLeast(1)

            val clampedStartMs = (startMs - marginMs).coerceIn(0L, totalDurationMs)
            val clampedEndMs = (endMs + marginMs).coerceIn(clampedStartMs, totalDurationMs)

            val startByte = msToAlignedByteOffset(clampedStartMs, audio.sampleRate, bytesPerFrame)
                .coerceIn(0, pcmBytes.size)
            val endByte = msToAlignedByteOffset(clampedEndMs, audio.sampleRate, bytesPerFrame)
                .coerceIn(startByte, pcmBytes.size)
            if (endByte <= startByte) {
                _playbackError.value = AudioPlaybackError(
                    reason = AudioPlaybackErrorReason.CORRUPT_OR_EMPTY,
                    message = "Não foi possível localizar áudio válido para este trecho.",
                )
                return@withContext
            }

            var track: AudioTrack? = null
            try {
                val channelMask = if (audio.channels <= 1) {
                    AudioFormat.CHANNEL_OUT_MONO
                } else {
                    AudioFormat.CHANNEL_OUT_STEREO
                }
                val minBufferSize = AudioTrack.getMinBufferSize(
                    audio.sampleRate,
                    channelMask,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(bytesPerFrame * CHUNK_FRAMES)

                val createdTrack = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(audio.sampleRate)
                            .setChannelMask(channelMask)
                            .build(),
                    )
                    .setBufferSizeInBytes(minBufferSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                track = createdTrack
                activeTrack = createdTrack
                _isPlaying.value = true
                _currentPositionMs.value = clampedStartMs

                createdTrack.play()
                var offset = startByte
                val chunkBytes = bytesPerFrame * CHUNK_FRAMES

                while (offset < endByte && !stopRequested.get()) {
                    val toWrite = minOf(chunkBytes, endByte - offset)
                    val written = createdTrack.write(pcmBytes, offset, toWrite)
                    if (written <= 0) break

                    offset += written
                    val framesPlayed = offset / bytesPerFrame
                    _currentPositionMs.value = (framesPlayed.toLong() * 1_000L) / audio.sampleRate
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                _playbackError.value = AudioPlaybackError(
                    reason = AudioPlaybackErrorReason.OUTPUT_ERROR,
                    message = "Não foi possível reproduzir o trecho de áudio neste aparelho.",
                )
            } finally {
                _isPlaying.value = false
                if (track != null) {
                    releaseTrack(track)
                }
                activeTrack = null
            }
        }
    }

    override suspend fun pause() {
        stopRequested.set(true)
        val track = activeTrack
        if (track != null) {
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                }
            } catch (_: IllegalStateException) {
                // Ignora se já liberado.
            }
        }
        _isPlaying.value = false
    }

    override suspend fun stop() {
        stopRequested.set(true)
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            releaseTrack(track)
        }
        _isPlaying.value = false
        _playbackError.value = null
    }

    private fun releaseTrack(track: AudioTrack) {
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

    private fun msToAlignedByteOffset(timeMs: Long, sampleRate: Int, bytesPerFrame: Int): Int {
        val frameIndex = (timeMs * sampleRate.toLong()) / 1_000L
        return (frameIndex * bytesPerFrame.toLong()).toInt()
    }

    companion object {
        const val DEFAULT_MARGIN_MS = 2_000L
        const val BYTES_PER_SAMPLE = 2
        const val CHUNK_FRAMES = 512
    }
}
