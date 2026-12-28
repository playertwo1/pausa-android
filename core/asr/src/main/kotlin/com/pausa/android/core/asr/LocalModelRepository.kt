package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.port.ModelRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale

/**
 * Repositório local de modelos ASR com validação de URL allowlist, espaço livre,
 * tamanho, SHA-256 em passagem única no arquivo temporário `.part` e promoção por rename atômico (SPEC §4.4, AC05).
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
            val sourceFile = File(filePath)
            if (!sourceFile.isFile || !sourceFile.canRead()) {
                return@withContext Result.failure(
                    ModelVerificationException(
                        modelId = manifest.id,
                        reason = "Arquivo de origem inexistente ou ilegível: '$filePath'.",
                        failureReason = ModelImportFailureReason.UNREADABLE_SOURCE,
                    ),
                )
            }
            verifyAndInstall(
                manifest = manifest,
                openInputStream = { FileInputStream(sourceFile) },
                expectedSizeBytes = sourceFile.length(),
            )
        }

    override suspend fun verifyAndInstall(
        manifest: ModelManifest,
        openInputStream: () -> InputStream,
        expectedSizeBytes: Long?,
        onProgress: (Float) -> Unit,
    ): Result<ModelManifest> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    ModelManifestCatalog.validateManifest(manifest, allowlistValidator)
                } catch (e: Exception) {
                    return@withLock Result.failure(e)
                }

                if (!modelsDir.exists() && !modelsDir.mkdirs()) {
                    return@withLock Result.failure(
                        ModelVerificationException(
                            modelId = manifest.id,
                            reason = "Não foi possível criar o diretório de modelos: '${modelsDir.absolutePath}'.",
                            failureReason = ModelImportFailureReason.IO_ERROR,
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

                if (expectedSizeBytes != null && expectedSizeBytes >= 0L && expectedSizeBytes != manifest.sizeBytes) {
                    updateManifest(
                        manifest.copy(
                            installState = ModelInstallState.CORRUPT,
                            localPath = null,
                        ),
                    )
                    return@withLock Result.failure(
                        ModelVerificationException(
                            modelId = manifest.id,
                            reason = "Tamanho divergente: esperado=${manifest.sizeBytes} bytes, obtido=$expectedSizeBytes bytes.",
                            failureReason = ModelImportFailureReason.SIZE_MISMATCH,
                        ),
                    )
                }

                val previousManifest =
                    manifestsState.value.firstOrNull { it.id == manifest.id }
                        ?: manifest.copy(installState = ModelInstallState.NOT_INSTALLED, localPath = null)
                updateManifest(manifest.copy(installState = ModelInstallState.VERIFYING, localPath = null))

                val targetFile = targetFileFor(manifest)
                val partFile = File(modelsDir, "${targetFile.name}.part")

                try {
                    if (partFile.exists()) {
                        partFile.delete()
                    }
                    val input =
                        try {
                            openInputStream()
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            updateManifest(
                                manifest.copy(
                                    installState = ModelInstallState.FAILED,
                                    localPath = null,
                                ),
                            )
                            return@withLock Result.failure(
                                ModelVerificationException(
                                    modelId = manifest.id,
                                    reason = "Não foi possível abrir o arquivo de origem.",
                                    cause = e,
                                    failureReason = ModelImportFailureReason.UNREADABLE_SOURCE,
                                ),
                            )
                        }

                    val copyResult =
                        input.use { source ->
                            FileOutputStream(partFile).use { output ->
                                Sha256Verifier.copyAndComputeSha256(
                                    input = source,
                                    output = output,
                                    maxBytes = manifest.sizeBytes,
                                    onBytesCopied = { copied ->
                                        val progress =
                                            (copied.toDouble() / manifest.sizeBytes.toDouble())
                                                .toFloat()
                                                .coerceIn(0f, 1f)
                                        onProgress(progress)
                                    },
                                    isCancelled = { !isActive },
                                )
                            }
                        }

                    if (copyResult.exceededMaxBytes || copyResult.bytesCopied != manifest.sizeBytes) {
                        partFile.delete()
                        updateManifest(
                            manifest.copy(
                                installState = ModelInstallState.CORRUPT,
                                localPath = null,
                            ),
                        )
                        val observedSize =
                            if (copyResult.exceededMaxBytes) {
                                ">${manifest.sizeBytes}"
                            } else {
                                copyResult.bytesCopied.toString()
                            }
                        return@withLock Result.failure(
                            ModelVerificationException(
                                modelId = manifest.id,
                                reason = "Tamanho divergente: esperado=${manifest.sizeBytes} bytes, obtido=$observedSize bytes.",
                                failureReason = ModelImportFailureReason.SIZE_MISMATCH,
                            ),
                        )
                    }

                    if (!Sha256Verifier.constantTimeEquals(manifest.sha256, copyResult.sha256)) {
                        partFile.delete()
                        updateManifest(
                            manifest.copy(
                                installState = ModelInstallState.CORRUPT,
                                localPath = null,
                            ),
                        )
                        return@withLock Result.failure(
                            ModelVerificationException(
                                modelId = manifest.id,
                                reason =
                                    "SHA-256 divergente: esperado=${manifest.sha256.lowercase(
                                        Locale.ROOT,
                                    )}, obtido=${copyResult.sha256}.",
                                failureReason = ModelImportFailureReason.CHECKSUM_MISMATCH,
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
                } catch (ce: CancellationException) {
                    if (partFile.exists()) {
                        partFile.delete()
                    }
                    updateManifest(previousManifest)
                    throw ce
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
                    val wrapped =
                        if (e is ModelVerificationException || e is InsufficientStorageException) {
                            e
                        } else {
                            ModelVerificationException(
                                modelId = manifest.id,
                                reason = e.message ?: "Erro de entrada/saída ao instalar o modelo.",
                                cause = e,
                                failureReason = ModelImportFailureReason.IO_ERROR,
                            )
                        }
                    Result.failure(wrapped)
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
    }
}
