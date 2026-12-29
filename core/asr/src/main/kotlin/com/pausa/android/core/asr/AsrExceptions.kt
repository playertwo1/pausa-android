package com.pausa.android.core.asr

/**
 * Exceção lançada quando o runtime ASR local não está disponível neste build ou sessão.
 */
class AsrUnavailableException(
    message: String,
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

enum class ModelImportFailureReason {
    UNREADABLE_SOURCE,
    INSUFFICIENT_STORAGE,
    SIZE_MISMATCH,
    CHECKSUM_MISMATCH,
    IO_ERROR,
}

/**
 * Exceção lançada quando a validação de integridade, tamanho ou compatibilidade de um modelo falha.
 */
class ModelVerificationException(
    val modelId: String,
    val reason: String,
    cause: Throwable? = null,
    val failureReason: ModelImportFailureReason = ModelImportFailureReason.IO_ERROR,
) : IllegalStateException("Falha na verificação do modelo '$modelId': $reason", cause)

/**
 * Exceção lançada ao tentar remover um modelo que está atualmente em uso.
 */
class ModelInUseException(
    val modelId: String,
) : IllegalStateException("Modelo '$modelId' está em uso e não pode ser removido.")

/**
 * Exceção lançada quando uma URL de modelo não satisfaz a política HTTPS allowlist.
 */
class InvalidModelUrlException(
    val url: String,
    val reason: String,
) : IllegalArgumentException("URL de modelo inválida '$url': $reason")

/**
 * Exceção lançada quando não há espaço em disco suficiente para instalar um modelo.
 */
class InsufficientStorageException(
    val requiredBytes: Long,
    val availableBytes: Long,
) : IllegalStateException(
        "Espaço insuficiente para instalar o modelo: necessário=$requiredBytes bytes, disponível=$availableBytes bytes.",
    )
