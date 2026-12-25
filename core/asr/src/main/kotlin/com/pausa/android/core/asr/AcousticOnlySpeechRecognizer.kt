package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.AudioHandle
import com.pausa.android.core.domain.model.Transcript
import com.pausa.android.core.domain.port.SpeechRecognizer

/**
 * Implementação explícita de [SpeechRecognizer] para sessões sem modelo ASR instalado (modo acústico).
 *
 * Sinaliza indisponibilidade de transcrição de forma explícita sem produzir texto artificial.
 */
class AcousticOnlySpeechRecognizer : SpeechRecognizer {
    override val modelId: String = MODEL_ID
    override val isReady: Boolean = false

    override suspend fun transcribe(
        audio: AudioHandle,
        language: String,
        onProgress: (Float?) -> Unit,
    ): Transcript {
        onProgress(null)
        throw AsrUnavailableException(
            "Modo acústico ativo: transcrição indisponível sem modelo ASR local instalado.",
        )
    }

    override fun cancel() {
        // Sem trabalho de reconhecimento em andamento no modo acústico.
    }

    companion object {
        const val MODEL_ID: String = "acoustic-only"
    }
}
