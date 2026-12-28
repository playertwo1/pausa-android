package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Valida que URLs de download de modelos utilizem exclusivamente HTTPS em hosts da allowlist.
 */
class HttpsAllowlistValidator(
    allowedHosts: Set<String> = DEFAULT_ALLOWED_HOSTS,
) {
    private val normalizedHosts: Set<String> =
        allowedHosts
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()

    init {
        require(normalizedHosts.isNotEmpty()) { "A allowlist HTTPS deve conter ao menos um host." }
    }

    fun isAllowed(url: String): Boolean = runCatching { validateOrThrow(url) }.isSuccess

    fun validateOrThrow(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) {
            throw InvalidModelUrlException(url, "URL vazia.")
        }

        val uri =
            try {
                URI(trimmed)
            } catch (e: URISyntaxException) {
                throw InvalidModelUrlException(url, "Sintaxe de URI inválida: ${e.reason}")
            }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "https") {
            throw InvalidModelUrlException(url, "Apenas esquema HTTPS é permitido (recebido: '${uri.scheme}').")
        }

        if (uri.userInfo != null) {
            throw InvalidModelUrlException(url, "Credenciais embutidas na URL não são permitidas.")
        }

        val host =
            uri.host?.lowercase(Locale.ROOT)
                ?: throw InvalidModelUrlException(url, "Host ausente na URL.")

        if (uri.port != -1 && uri.port != 443) {
            throw InvalidModelUrlException(url, "Porta não padrão não permitida: ${uri.port}.")
        }

        if (host !in normalizedHosts) {
            throw InvalidModelUrlException(
                url,
                "Host '$host' não está na allowlist permitida ($normalizedHosts).",
            )
        }

        val path = uri.rawPath
        if (path.isNullOrBlank() || path == "/") {
            throw InvalidModelUrlException(url, "Caminho do arquivo ausente na URL.")
        }

        return trimmed
    }

    companion object {
        val DEFAULT_ALLOWED_HOSTS: Set<String> = setOf("huggingface.co")
    }
}

/**
 * Catálogo versionado de manifestos de modelos ASR PT-BR (SPEC §§4.3, 4.4, ADR-002).
 *
 * Nota: hashes SHA-256 de produção devem ser fixados e auditados antes de release (ver ADR-002).
 */
object ModelManifestCatalog {
    const val RUNTIME_WHISPER_CPP: String = "whisper.cpp"

    const val MODEL_ID_TINY_PT_Q5_1: String = "whisper-tiny-pt-q5_1"
    const val MODEL_ID_BASE_PT_Q5_1: String = "whisper-base-pt-q5_1"

    val whisperTinyPtQ51: ModelManifest =
        ModelManifest(
            id = MODEL_ID_TINY_PT_Q5_1,
            version = "1.0.0",
            architecture = "whisper-tiny-q5_1",
            languages = listOf("pt"),
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q5_1.bin",
            sha256 = "0000000000000000000000000000000000000000000000000000000000000000",
            sizeBytes = 32_152_673L,
            license = "MIT (runtime whisper.cpp; validar checkpoint de pesos antes de release)",
            runtime = RUNTIME_WHISPER_CPP,
            installState = ModelInstallState.NOT_INSTALLED,
            localPath = null,
        )

    val whisperBasePtQ51: ModelManifest =
        ModelManifest(
            id = MODEL_ID_BASE_PT_Q5_1,
            version = "1.0.0",
            architecture = "whisper-base-q5_1",
            languages = listOf("pt"),
            url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base-q5_1.bin",
            sha256 = "0000000000000000000000000000000000000000000000000000000000000000",
            sizeBytes = 59_707_625L,
            license = "MIT (runtime whisper.cpp; validar checkpoint de pesos antes de release)",
            runtime = RUNTIME_WHISPER_CPP,
            installState = ModelInstallState.NOT_INSTALLED,
            localPath = null,
        )

    fun defaultManifests(): List<ModelManifest> =
        listOf(
            whisperTinyPtQ51,
            whisperBasePtQ51,
        )

    /**
     * Valida compatibilidade de política do manifesto: multilíngue PT-BR, nunca modelos `.en`.
     */
    fun validateManifest(
        manifest: ModelManifest,
        allowlistValidator: HttpsAllowlistValidator = HttpsAllowlistValidator(),
    ) {
        if (manifest.id.isBlank()) {
            throw ModelVerificationException(manifest.id, "ID do modelo vazio.")
        }
        if (manifest.id.lowercase(Locale.ROOT).contains(".en") ||
            manifest.architecture.lowercase(Locale.ROOT).contains(".en")
        ) {
            throw ModelVerificationException(
                manifest.id,
                "Modelos somente-inglês (.en) não são permitidos.",
            )
        }
        val supportsPt =
            manifest.languages.any {
                val lang = it.trim().lowercase(Locale.ROOT)
                lang == "pt" || lang == "pt-br" || lang.startsWith("pt-")
            }
        if (!supportsPt) {
            throw ModelVerificationException(
                manifest.id,
                "Modelo não declara suporte ao idioma 'pt' (idiomas: ${manifest.languages}).",
            )
        }
        if (manifest.sizeBytes <= 0L) {
            throw ModelVerificationException(
                manifest.id,
                "sizeBytes inválido: ${manifest.sizeBytes}.",
            )
        }
        if (!Sha256Verifier.isValidSha256Format(manifest.sha256)) {
            throw ModelVerificationException(
                manifest.id,
                "SHA-256 esperado não está em formato hexadecimal válido de 64 caracteres.",
            )
        }
        allowlistValidator.validateOrThrow(manifest.url)
    }
}
