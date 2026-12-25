package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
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
    const val CATALOG_VERSION: String = "1.0.0"
    const val RUNTIME_WHISPER_CPP: String = "whisper.cpp"

    const val MODEL_ID_TINY_PT_Q5_1: String = "whisper-tiny-pt-q5_1"
    const val MODEL_ID_BASE_PT_Q5_1: String = "whisper-base-pt-q5_1"

    private val json =
        Json {
            prettyPrint = true
            ignoreUnknownKeys = true
        }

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

    fun toJson(manifest: ModelManifest): String = manifestToJsonObject(manifest).toString()

    fun manifestFromJson(jsonString: String): ModelManifest {
        val obj = json.parseToJsonElement(jsonString).jsonObject
        return parseManifestObject(obj)
    }

    fun catalogToJson(
        manifests: List<ModelManifest>,
        catalogVersion: String = CATALOG_VERSION,
    ): String {
        val root =
            buildJsonObject {
                put("catalogVersion", catalogVersion)
                put(
                    "models",
                    buildJsonArray {
                        manifests.forEach { add(manifestToJsonObject(it)) }
                    },
                )
            }
        return json.encodeToString(
            kotlinx.serialization.json.JsonElement
                .serializer(),
            root,
        )
    }

    fun catalogFromJson(jsonString: String): List<ModelManifest> {
        val root = json.parseToJsonElement(jsonString).jsonObject
        val modelsArray =
            root["models"]?.jsonArray
                ?: throw IllegalArgumentException("Campo 'models' ausente no catálogo JSON.")
        return modelsArray.map { parseManifestObject(it.jsonObject) }
    }

    private fun manifestToJsonObject(manifest: ModelManifest) =
        buildJsonObject {
            put("id", manifest.id)
            put("version", manifest.version)
            put("architecture", manifest.architecture)
            put(
                "languages",
                buildJsonArray {
                    manifest.languages.forEach { add(it) }
                },
            )
            put("url", manifest.url)
            put("sha256", manifest.sha256.lowercase(Locale.ROOT))
            put("sizeBytes", manifest.sizeBytes)
            put("license", manifest.license)
            put("runtime", manifest.runtime)
            put("installState", manifest.installState.name)
            manifest.localPath?.let { put("localPath", it) }
        }

    private fun parseManifestObject(obj: kotlinx.serialization.json.JsonObject): ModelManifest {
        fun requireString(key: String): String =
            obj[key]?.jsonPrimitive?.content
                ?: throw IllegalArgumentException("Campo obrigatório '$key' ausente no manifesto JSON.")

        val languages =
            obj["languages"]?.jsonArray?.map { it.jsonPrimitive.content }
                ?: throw IllegalArgumentException("Campo obrigatório 'languages' ausente no manifesto JSON.")

        val installStateRaw = obj["installState"]?.jsonPrimitive?.content
        val installState =
            if (installStateRaw != null) {
                runCatching { ModelInstallState.valueOf(installStateRaw) }
                    .getOrDefault(ModelInstallState.NOT_INSTALLED)
            } else {
                ModelInstallState.NOT_INSTALLED
            }

        val localPath = obj["localPath"]?.jsonPrimitive?.takeIf { !it.content.isEmpty() }?.content

        return ModelManifest(
            id = requireString("id"),
            version = requireString("version"),
            architecture = requireString("architecture"),
            languages = languages,
            url = requireString("url"),
            sha256 = requireString("sha256").lowercase(Locale.ROOT),
            sizeBytes =
                obj["sizeBytes"]?.jsonPrimitive?.long
                    ?: throw IllegalArgumentException("Campo obrigatório 'sizeBytes' ausente no manifesto JSON."),
            license = requireString("license"),
            runtime = requireString("runtime"),
            installState = installState,
            localPath = localPath,
        )
    }
}
