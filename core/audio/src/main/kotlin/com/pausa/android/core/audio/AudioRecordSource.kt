package com.pausa.android.core.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.pausa.android.core.domain.model.PcmFrame
import com.pausa.android.core.domain.port.AudioSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fonte de captura de áudio via [AudioRecord] (SPEC §4.1, ADR-003).
 *
 * - PCM signed 16-bit mono.
 * - Prefere 16 kHz; fallback automático para 48 kHz com [PcmResampler].
 * - Prefere [MediaRecorder.AudioSource.UNPROCESSED]; fallback para [MediaRecorder.AudioSource.MIC].
 * - Buffer interno >= `AudioRecord.getMinBufferSize(...)` e múltiplo de 320 amostras (20 ms @ 16 kHz).
 * - Fila limitada (`Channel(capacity = 64)`): sob backpressure, contabiliza [droppedFrames]
 *   em vez de bloquear infinitamente.
 * - Libera e fecha [AudioRecord] em `finally` mesmo em exceção ou cancelamento (G1 / AC04).
 */
class AudioRecordSource(
    private val resampler: PcmResampler = PcmResampler(),
    private val captureDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val channelCapacity: Int = DEFAULT_CHANNEL_CAPACITY,
) : AudioSource {
    private val running = AtomicBoolean(false)
    private val droppedCounter = AtomicInteger(0)

    private val _droppedFrames = MutableStateFlow(0)
    val droppedFramesFlow: StateFlow<Int> = _droppedFrames.asStateFlow()

    val droppedFrames: Int
        get() = droppedCounter.get()

    @Volatile
    var actualSampleRate: Int = TARGET_SAMPLE_RATE
        private set

    @Volatile
    var actualAudioSourceName: String = "UNPROCESSED"
        private set

    @Volatile
    private var activeRecord: AudioRecord? = null

    @SuppressLint("MissingPermission")
    override fun frames(): Flow<PcmFrame> =
        flow {
            check(running.compareAndSet(false, true)) { "AudioRecordSource já está em execução" }
            droppedCounter.set(0)
            _droppedFrames.value = 0

            val recordConfig = openBestAudioRecord()
            val record = recordConfig.record
            activeRecord = record
            actualSampleRate = recordConfig.sampleRate
            actualAudioSourceName = recordConfig.sourceName

            val channel = Channel<PcmFrame>(capacity = channelCapacity)
            val inputFrameSamples =
                when (recordConfig.sampleRate) {
                    TARGET_SAMPLE_RATE -> FRAME_SAMPLES_16K_20MS
                    FALLBACK_SAMPLE_RATE -> FRAME_SAMPLES_48K_20MS
                    else -> ((recordConfig.sampleRate * 20L) / 1000L).toInt().coerceAtLeast(1)
                }
            val readBuffer = ShortArray(inputFrameSamples)
            var startSample = 0L

            val readerThread =
                Thread({
                    try {
                        record.startRecording()
                        while (running.get() && !Thread.currentThread().isInterrupted) {
                            val readCount = record.read(readBuffer, 0, readBuffer.size)
                            when {
                                readCount > 0 -> {
                                    val raw =
                                        if (readCount == readBuffer.size) {
                                            readBuffer.copyOf()
                                        } else {
                                            readBuffer.copyOf(readCount)
                                        }
                                    val outputSamples =
                                        if (recordConfig.sampleRate != TARGET_SAMPLE_RATE) {
                                            resampler.resample(raw, recordConfig.sampleRate, TARGET_SAMPLE_RATE)
                                        } else {
                                            raw
                                        }
                                    val frame =
                                        PcmFrame(
                                            startSample = startSample,
                                            samples = outputSamples,
                                            rate = TARGET_SAMPLE_RATE,
                                        )
                                    startSample += outputSamples.size.toLong()

                                    val sendResult = channel.trySend(frame)
                                    if (sendResult.isFailure) {
                                        val dropped = droppedCounter.incrementAndGet()
                                        _droppedFrames.value = dropped
                                    }
                                }
                                readCount == AudioRecord.ERROR_INVALID_OPERATION ||
                                    readCount == AudioRecord.ERROR_BAD_VALUE ||
                                    readCount == AudioRecord.ERROR_DEAD_OBJECT -> {
                                    channel.close(IllegalStateException("Erro de leitura no AudioRecord: $readCount"))
                                    break
                                }
                            }
                        }
                        channel.close()
                    } catch (t: Throwable) {
                        channel.close(t)
                    } finally {
                        releaseRecord(record)
                    }
                }, "PausaAudioRecordReader")

            try {
                readerThread.start()
                for (frame in channel) {
                    emit(frame)
                }
            } catch (ce: CancellationException) {
                throw ce
            } finally {
                running.set(false)
                readerThread.interrupt()
                channel.close()
                releaseRecord(record)
                try {
                    readerThread.join(STOP_JOIN_TIMEOUT_MS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
                activeRecord = null
            }
        }.flowOn(captureDispatcher)

    override suspend fun stop() {
        running.set(false)
        val record = activeRecord
        if (record != null) {
            try {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
            } catch (_: IllegalStateException) {
                // Ignora caso já esteja parado/liberado.
            }
        }
    }

    private fun releaseRecord(record: AudioRecord) {
        synchronized(this) {
            try {
                if (record.state == AudioRecord.STATE_INITIALIZED &&
                    record.recordingState == AudioRecord.RECORDSTATE_RECORDING
                ) {
                    record.stop()
                }
            } catch (_: IllegalStateException) {
                // Ignora se já parado.
            } finally {
                try {
                    record.release()
                } catch (_: IllegalStateException) {
                    // Ignora se já liberado.
                }
            }
        }
    }

    private data class RecordConfig(
        val record: AudioRecord,
        val sampleRate: Int,
        val sourceName: String,
    )

    @SuppressLint("MissingPermission")
    private fun openBestAudioRecord(): RecordConfig {
        val candidateRates = listOf(TARGET_SAMPLE_RATE, FALLBACK_SAMPLE_RATE)
        val candidateSources =
            listOf(
                MediaRecorder.AudioSource.UNPROCESSED to "UNPROCESSED",
                MediaRecorder.AudioSource.MIC to "MIC",
            )

        var lastError: Throwable? = null
        for (rate in candidateRates) {
            val minBytes =
                AudioRecord.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
            if (minBytes <= 0) continue

            val minSamples = minBytes / BYTES_PER_SAMPLE
            val frameUnit = if (rate == TARGET_SAMPLE_RATE) FRAME_SAMPLES_16K_20MS else FRAME_SAMPLES_48K_20MS
            val multiplier = ((minSamples + frameUnit - 1) / frameUnit).coerceAtLeast(MIN_BUFFER_FRAMES)
            val bufferSizeBytes = multiplier * frameUnit * BYTES_PER_SAMPLE

            for ((source, name) in candidateSources) {
                try {
                    val record =
                        AudioRecord(
                            source,
                            rate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            bufferSizeBytes,
                        )
                    if (record.state == AudioRecord.STATE_INITIALIZED) {
                        return RecordConfig(record = record, sampleRate = rate, sourceName = name)
                    } else {
                        record.release()
                    }
                } catch (t: Throwable) {
                    lastError = t
                }
            }
        }

        throw IllegalStateException("Não foi possível inicializar AudioRecord em 16 kHz ou 48 kHz", lastError)
    }

    companion object {
        const val TARGET_SAMPLE_RATE = 16_000
        const val FALLBACK_SAMPLE_RATE = 48_000
        const val FRAME_SAMPLES_16K_20MS = 320
        const val FRAME_SAMPLES_48K_20MS = 960
        const val BYTES_PER_SAMPLE = 2
        const val MIN_BUFFER_FRAMES = 4
        const val DEFAULT_CHANNEL_CAPACITY = 64
        const val STOP_JOIN_TIMEOUT_MS = 800L
    }
}
