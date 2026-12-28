package com.pausa.android

import com.pausa.android.core.asr.LocalModelRepository
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ModelManagementState(
    val importingModelId: String? = null,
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
                            "Modelo ativo atualizado."
                        },
                    errorMessage = null,
                )
            }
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
                    statusMessage = null,
                    errorMessage = null,
                )
            }
            val result =
                runCatching {
                    modelRepository.verifyAndInstall(manifest, filePath)
                }.getOrElse { Result.failure(it) }

            result.fold(
                onSuccess = { installed ->
                    preferencesRepository.update { it.copy(activeModelId = installed.id) }
                    syncActiveInUseModelId(installed.id)
                    _modelManagementState.update {
                        it.copy(
                            importingModelId = null,
                            statusMessage = "Modelo ${installed.id} importado e ativado.",
                            errorMessage = null,
                        )
                    }
                },
                onFailure = { error ->
                    _modelManagementState.update {
                        it.copy(
                            importingModelId = null,
                            statusMessage = null,
                            errorMessage =
                                error.message
                                    ?: "Não foi possível validar o arquivo do modelo selecionado.",
                        )
                    }
                },
            )
            result
        }

    fun reportModelError(message: String) {
        _modelManagementState.update {
            it.copy(
                importingModelId = null,
                statusMessage = null,
                errorMessage = message,
            )
        }
    }

    fun dismissModelFeedback() {
        _modelManagementState.update {
            it.copy(
                statusMessage = null,
                errorMessage = null,
            )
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
