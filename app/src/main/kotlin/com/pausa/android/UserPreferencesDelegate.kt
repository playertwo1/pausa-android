package com.pausa.android

import com.pausa.android.core.asr.InsufficientStorageException
import com.pausa.android.core.asr.LocalModelRepository
import com.pausa.android.core.asr.ModelImportFailureReason
import com.pausa.android.core.asr.ModelVerificationException
import com.pausa.android.core.domain.format.formatModelDisplayName
import com.pausa.android.core.domain.model.ModelImportPhase
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream

data class ModelManagementState(
    val importingModelId: String? = null,
    val importPhase: ModelImportPhase = ModelImportPhase.IDLE,
    val stageProgress: Float? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

internal class UserPreferencesDelegate(
    private val scope: CoroutineScope,
    private val preferencesRepository: PreferencesRepository,
    private val modelRepository: ModelRepository,
    private val ioDispatcher: CoroutineDispatcher,
) {
    private val _modelManagementState = MutableStateFlow(ModelManagementState())
    val modelManagementState: StateFlow<ModelManagementState> = _modelManagementState.asStateFlow()

    @Volatile
    private var activeImportJob: Job? = null

    fun completeOnboarding() {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(onboardingCompleted = true) }
        }
    }

    fun updateDuration(durationSec: Int) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(defaultDurationSec = durationSec) }
        }
    }

    fun updateMetronome(
        bpm: Int,
        enabled: Boolean,
        reduceMotion: Boolean,
    ) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update {
                it.copy(
                    metronomeBpm = bpm,
                    metronomeEnabled = enabled,
                    reduceMotion = reduceMotion,
                )
            }
        }
    }

    fun toggleReduceMotion(enabled: Boolean) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(reduceMotion = enabled) }
        }
    }

    fun updateRetentionPolicy(policy: RetentionPolicy) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(retentionPolicy = policy) }
        }
    }

    fun toggleSaveTranscriptByDefault(enabled: Boolean) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(saveTranscriptByDefault = enabled) }
        }
    }

    fun setActiveModel(modelId: String?) {
        scope.launch(ioDispatcher) {
            preferencesRepository.update { it.copy(activeModelId = modelId) }
            syncActiveInUseModelId(modelId)
            _modelManagementState.update {
                it.copy(
                    statusMessage =
                        if (modelId == null) {
                            "Modo somente acústico ativado."
                        } else {
                            "${formatModelDisplayName(modelId)} ativado."
                        },
                    errorMessage = null,
                )
            }
        }
    }

    fun startLocalModelImport(
        manifest: ModelManifest,
        openInputStream: () -> InputStream,
        expectedSizeBytes: Long? = null,
    ) {
        if (activeImportJob?.isActive == true) return
        _modelManagementState.update {
            it.copy(
                importingModelId = manifest.id,
                importPhase = ModelImportPhase.STAGING,
                stageProgress = 0f,
                statusMessage = null,
                errorMessage = null,
            )
        }
        lateinit var importJob: Job
        importJob =
            scope.launch(context = ioDispatcher, start = CoroutineStart.LAZY) {
                try {
                    val result =
                        try {
                            modelRepository.verifyAndInstall(
                                manifest = manifest,
                                openInputStream = openInputStream,
                                expectedSizeBytes = expectedSizeBytes,
                                onProgress = { progress ->
                                    val clamped = progress.coerceIn(0f, 1f)
                                    _modelManagementState.update { current ->
                                        if (current.importingModelId != manifest.id) {
                                            current
                                        } else {
                                            current.copy(
                                                importPhase =
                                                    if (clamped >= 1f) {
                                                        ModelImportPhase.VERIFYING
                                                    } else {
                                                        ModelImportPhase.STAGING
                                                    },
                                                stageProgress = clamped,
                                            )
                                        }
                                    }
                                },
                            )
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (error: Throwable) {
                            Result.failure(error)
                        }

                    val failure = result.exceptionOrNull()
                    if (failure is CancellationException) {
                        throw failure
                    }

                    applyImportResult(result)
                } catch (ce: CancellationException) {
                    _modelManagementState.update {
                        it.copy(
                            importingModelId = null,
                            importPhase = ModelImportPhase.IDLE,
                            stageProgress = null,
                            statusMessage = null,
                            errorMessage = null,
                        )
                    }
                    throw ce
                } finally {
                    if (activeImportJob === importJob) {
                        activeImportJob = null
                    }
                }
            }
        activeImportJob = importJob
        importJob.start()
    }

    fun cancelModelImport() {
        val jobToCancel = activeImportJob
        activeImportJob = null
        jobToCancel?.cancel()
        _modelManagementState.update {
            it.copy(
                importingModelId = null,
                importPhase = ModelImportPhase.IDLE,
                stageProgress = null,
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    suspend fun importLocalModel(
        manifest: ModelManifest,
        filePath: String,
    ): Result<ModelManifest> =
        withContext(ioDispatcher) {
            _modelManagementState.update {
                it.copy(
                    importingModelId = manifest.id,
                    importPhase = ModelImportPhase.STAGING,
                    stageProgress = null,
                    statusMessage = null,
                    errorMessage = null,
                )
            }
            val result =
                try {
                    modelRepository.verifyAndInstall(manifest, filePath)
                } catch (ce: CancellationException) {
                    _modelManagementState.update {
                        it.copy(
                            importingModelId = null,
                            importPhase = ModelImportPhase.IDLE,
                            stageProgress = null,
                            statusMessage = null,
                            errorMessage = null,
                        )
                    }
                    throw ce
                } catch (error: Throwable) {
                    Result.failure(error)
                }

            applyImportResult(result)
            result
        }

    private suspend fun applyImportResult(result: Result<ModelManifest>) {
        result.fold(
            onSuccess = { installed ->
                preferencesRepository.update { it.copy(activeModelId = installed.id) }
                syncActiveInUseModelId(installed.id)
                _modelManagementState.update {
                    it.copy(
                        importingModelId = null,
                        importPhase = ModelImportPhase.IDLE,
                        stageProgress = null,
                        statusMessage = "${formatModelDisplayName(installed.id)} pronto para uso.",
                        errorMessage = null,
                    )
                }
            },
            onFailure = { error ->
                _modelManagementState.update {
                    it.copy(
                        importingModelId = null,
                        importPhase = ModelImportPhase.FAILED,
                        stageProgress = null,
                        statusMessage = null,
                        errorMessage = mapModelImportErrorPtBr(error),
                    )
                }
            },
        )
    }

    fun reportModelError(message: String) {
        _modelManagementState.update {
            it.copy(
                importingModelId = null,
                importPhase = ModelImportPhase.FAILED,
                stageProgress = null,
                statusMessage = null,
                errorMessage = message,
            )
        }
    }

    fun dismissModelFeedback() {
        _modelManagementState.update {
            it.copy(
                importPhase =
                    if (it.importPhase == ModelImportPhase.FAILED) {
                        ModelImportPhase.IDLE
                    } else {
                        it.importPhase
                    },
                statusMessage = null,
                errorMessage = null,
            )
        }
    }

    internal companion object {
        fun mapModelImportErrorPtBr(error: Throwable): String =
            when (error) {
                is InsufficientStorageException ->
                    "Espaço livre insuficiente no aparelho para instalar este modelo."
                is ModelVerificationException ->
                    when (error.failureReason) {
                        ModelImportFailureReason.UNREADABLE_SOURCE ->
                            "Não foi possível abrir o arquivo selecionado. Escolha novamente o arquivo do modelo."
                        ModelImportFailureReason.INSUFFICIENT_STORAGE ->
                            "Espaço livre insuficiente no aparelho para instalar este modelo."
                        ModelImportFailureReason.SIZE_MISMATCH ->
                            "O arquivo selecionado não tem o tamanho esperado para este modelo."
                        ModelImportFailureReason.CHECKSUM_MISMATCH ->
                            "O arquivo selecionado não passou na verificação de integridade. Baixe novamente o modelo oficial e tente outra vez."
                        ModelImportFailureReason.IO_ERROR ->
                            "Não foi possível copiar o arquivo do modelo. Tente novamente."
                    }
                is IOException ->
                    "Não foi possível ler o arquivo selecionado. Verifique o arquivo e tente novamente."
                else ->
                    "Não foi possível validar o arquivo do modelo selecionado."
            }
    }

    fun removeModel(modelId: String) {
        scope.launch(ioDispatcher) {
            val currentPrefs = preferencesRepository.observe().first()
            val wasActive = currentPrefs.activeModelId == modelId
            if (wasActive) {
                syncActiveInUseModelId(null)
            }
            val result = runCatching { modelRepository.removeModel(modelId) }
            result.fold(
                onSuccess = {
                    if (wasActive) {
                        preferencesRepository.update { it.copy(activeModelId = null) }
                    }
                    _modelManagementState.update {
                        it.copy(
                            statusMessage = "Modelo removido do aparelho.",
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    if (wasActive) {
                        syncActiveInUseModelId(modelId)
                    }
                    _modelManagementState.update {
                        it.copy(
                            statusMessage = null,
                            errorMessage =
                                error.message
                                    ?: "Não foi possível remover o modelo agora.",
                        )
                    }
                },
            )
        }
    }

    fun syncActiveInUseModelId(modelId: String?) {
        (modelRepository as? LocalModelRepository)?.setActiveInUseModelId(modelId)
    }
}
