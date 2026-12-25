package com.pausa.android

import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class UserPreferencesDelegate(
    private val scope: CoroutineScope,
    private val preferencesRepository: PreferencesRepository,
    private val modelRepository: ModelRepository,
    private val ioDispatcher: CoroutineDispatcher,
) {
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

    fun removeModel(modelId: String) {
        scope.launch(ioDispatcher) {
            runCatching { modelRepository.removeModel(modelId) }
        }
    }
}
