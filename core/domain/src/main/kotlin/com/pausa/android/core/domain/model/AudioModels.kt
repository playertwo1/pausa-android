package com.pausa.android.core.domain.model

import kotlinx.serialization.Serializable

/**
 * Quadro PCM signed 16-bit mono capturado ou reamostrado.
 * Use [snapshot] ao reter o buffer fora do ciclo de produção para evitar mutação compartilhada.
 */
data class PcmFrame(
    val startSample: Long,
    val samples: ShortArray,
    val rate: Int,
) {
    init {
        require(startSample >= 0) { "startSample deve ser >= 0 (recebido: $startSample)" }
        require(rate > 0) { "rate deve ser > 0 (recebido: $rate)" }
    }

    fun snapshot(): PcmFrame =
        PcmFrame(
            startSample = startSample,
            samples = samples.copyOf(),
            rate = rate,
        )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PcmFrame) return false
        return startSample == other.startSample &&
            rate == other.rate &&
            samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var result = startSample.hashCode()
        result = 31 * result + samples.contentHashCode()
        result = 31 * result + rate
        return result
    }
}

/**
 * Intervalo temporal em milissegundos no relógio de mídia/ativo (startMs >= 0 e endMs >= startMs).
 */
@Serializable
data class Interval(
    val startMs: Long,
    val endMs: Long,
) {
    init {
        require(startMs >= 0 && endMs >= startMs) {
            "Interval inválido: startMs=$startMs, endMs=$endMs"
        }
    }

    val durationMs: Long
        get() = endMs - startMs
}

/**
 * Handle lógico para um arquivo de áudio privado gerenciado pela camada de armazenamento.
 */
@Serializable
data class AudioHandle(
    val assetId: String,
    val path: String,
    val sampleRate: Int,
    val channels: Int,
    val numSamples: Long,
    val encrypted: Boolean,
)

/**
 * Indicadores acústicos e de integridade da captura (SPEC §5 M06 e §4.1).
 */
@Serializable
data class AudioQualityMetrics(
    val rmsDbfs: Double?,
    val clippingRatio: Double,
    val droppedFrames: Int,
    val isSilent: Boolean,
    val isNoisy: Boolean,
    val qualityState: QualityState,
    val sampleCount: Long = 0L,
)

/**
 * Motivo tipado de falha na leitura ou reprodução de áudio local.
 * Nunca deve transportar conteúdo da gravação ou transcrição.
 */
@Serializable
enum class AudioPlaybackErrorReason {
    FILE_MISSING,
    DECRYPTION_FAILED,
    CORRUPT_OR_EMPTY,
    OUTPUT_ERROR,
}

/**
 * Erro tipado de reprodução de trecho local para exibição na camada de UI.
 */
@Serializable
data class AudioPlaybackError(
    val reason: AudioPlaybackErrorReason,
    val message: String,
)

/**
 * Resultado tipado do carregamento de bytes PCM descriptografados para reprodução.
 */
sealed interface PcmLoadResult {
    data class Success(
        val pcmBytes: ByteArray,
    ) : PcmLoadResult {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Success) return false
            return pcmBytes.contentEquals(other.pcmBytes)
        }

        override fun hashCode(): Int = pcmBytes.contentHashCode()
    }

    data class Failure(
        val error: AudioPlaybackError,
    ) : PcmLoadResult
}
