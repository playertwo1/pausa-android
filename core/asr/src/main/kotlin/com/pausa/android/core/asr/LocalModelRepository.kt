package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.port.ModelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Repositório local de modelos ASR com validação de URL allowlist, espaço livre,
 * tamanho, SHA-256 em arquivo temporário `.part` e promoção por rename atômico (SPEC §4.4, AC05).
 */
class LocalModelRepository(
    private val modelsDir: File,
    initialManifests: List<ModelManifest> = ModelManifestCatalog.defaultManifests(),
    private val allowlistValidator: HttpsAllowlistValidator = HttpsAllowlistValidator(),
    private val freeSpaceProvider: (File) -> Long = { dir -> dir.usableSpace },
    private val minFreeMarginBytes: Long = DEFAULT_FREE_MARGIN_BYTES,
) : ModelRepository {
    private val mutex = Mutex()
    private val manifestsState = MutableStateFlow(initialManifests)

    @Volatile
    private var activeInUseModelId: String? = null

    override fun observeManifests(): Flow<List<ModelManifest>> = manifestsState.asStateFlow()

    fun setActiveInUseModelId(modelId: String?) {
        activeInUseModelId = modelId
    }

    fun getActiveInUseModelId(): String? = activeInUseModelId

    fun getInstalledModelFile(modelId: String): File? {
        val manifest = manifestsState.value.firstOrNull { it.id == modelId } ?: return null
        if (manifest.installState != ModelInstallState.INSTALLED) return null
        val path = manifest.localPath ?: return null
        val file = File(path)
        return file.takeIf { it.isFile && it.length() == manifest.sizeBytes }
    }

    fun isModelInstalledAndVerified(modelId: String): Boolean = getInstalledModelFile(modelId) != null

    override suspend fun verifyAndInstall(
        manifest: ModelManifest,
        filePath: String,
    ): Result<ModelManifest> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    ModelManifestCatalog.validateManifest(manifest, allowlistValidator)
                } catch (e: Exception) {
                    return@withLock Result.failure(e)
                }

                val sourceFile = File(filePath)
                if (!sourceFile.isFile || !sourceFile.canRead()) {
                    val failure =
                        ModelVerificationException(
                            manifest.id,
                            "Arquivo de origem inexistente ou ilegível: '$filePath'.",
                        )
                    return@withLock Result.failure(failure)
                }

                if (!modelsDir.exists() && !modelsDir.mkdirs()) {
                    return@withLock Result.failure(
                        ModelVerificationException(
                            manifest.id,
                            "Não foi possível criar o diretório de modelos: '${modelsDir.absolutePath}'.",
                        ),
                    )
                }

                val requiredBytes = manifest.sizeBytes + minFreeMarginBytes
                val availableBytes = freeSpaceProvider(modelsDir)
                if (availableBytes < requiredBytes) {
                    return@withLock Result.failure(
                        InsufficientStorageException(
                            requiredBytes = requiredBytes,
                            availableBytes = availableBytes,
                        ),
                    )
                }

                updateManifest(manifest.copy(installState = ModelInstallState.VERIFYING, localPath = null))

                val targetFile = targetFileFor(manifest)
                val partFile = File(modelsDir, "${targetFile.name}.part")

                try {
                    if (partFile.exists()) {
                        partFile.delete()
                    }
                    copyStreaming(sourceFile, partFile)

                    val actualSize = partFile.length()
                    if (actualSize != manifest.sizeBytes) {
                        partFile.delete()
                        updateManifest(
                            manifest.copy(
                                installState = ModelInstallState.CORRUPT,
                                localPath = null,
                            ),
                        )
                        return@withLock Result.failure(
                            ModelVerificationException(
                                manifest.id,
                                "Tamanho divergente: esperado=${manifest.sizeBytes} bytes, obtido=$actualSize bytes.",
                            ),
                        )
                    }

                    val actualSha256 = Sha256Verifier.computeSha256(partFile)
                    if (!Sha256Verifier.constantTimeEquals(manifest.sha256, actualSha256)) {
                        partFile.delete()
                        updateManifest(
                            manifest.copy(
                                installState = ModelInstallState.CORRUPT,
                                localPath = null,
                            ),
                        )
                        return@withLock Result.failure(
                            ModelVerificationException(
                                manifest.id,
                                "SHA-256 divergente: esperado=${manifest.sha256.lowercase(
                                    Locale.ROOT,
                                )}, obtido=$actualSha256.",
                            ),
                        )
                    }

                    moveAtomically(partFile, targetFile)

                    val installed =
                        manifest.copy(
                            installState = ModelInstallState.INSTALLED,
                            localPath = targetFile.absolutePath,
                        )
                    updateManifest(installed)
                    Result.success(installed)
                } catch (e: Exception) {
                    if (partFile.exists()) {
                        partFile.delete()
                    }
                    updateManifest(
                        manifest.copy(
                            installState = ModelInstallState.FAILED,
                            localPath = null,
                        ),
                    )
                    Result.failure(e)
                }
            }
        }

    override suspend fun removeModel(id: String): Unit =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (activeInUseModelId == id) {
                    throw ModelInUseException(id)
                }

                val existing = manifestsState.value.firstOrNull { it.id == id }
                if (existing != null) {
                    existing.localPath?.let { path ->
                        val installedFile = File(path)
                        if (installedFile.exists()) {
                            installedFile.delete()
                        }
                        val partFile = File("${installedFile.absolutePath}.part")
                        if (partFile.exists()) {
                            partFile.delete()
                        }
                    }
                    val defaultTarget = targetFileFor(existing)
                    if (defaultTarget.exists()) defaultTarget.delete()
                    val defaultPart = File(modelsDir, "${defaultTarget.name}.part")
                    if (defaultPart.exists()) defaultPart.delete()

                    updateManifest(
                        existing.copy(
                            installState = ModelInstallState.NOT_INSTALLED,
                            localPath = null,
                        ),
                    )
                }
            }
        }

    private fun targetFileFor(manifest: ModelManifest): File {
        val safeId = manifest.id.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val safeVersion = manifest.version.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(modelsDir, "$safeId-$safeVersion.bin")
    }

    private fun updateManifest(updated: ModelManifest) {
        val current = manifestsState.value.toMutableList()
        val index = current.indexOfFirst { it.id == updated.id }
        if (index >= 0) {
            current[index] = updated
        } else {
            current.add(updated)
        }
        manifestsState.value = current
    }

    private fun copyStreaming(
        source: File,
        destination: File,
    ) {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        FileInputStream(source).use { input ->
            FileOutputStream(destination).use { output ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
    }

    private fun moveAtomically(
        source: File,
        destination: File,
    ) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    companion object {
        const val DEFAULT_FREE_MARGIN_BYTES: Long = 16L * 1024L * 1024L
        private const val COPY_BUFFER_BYTES = 64 * 1024
    }
}
