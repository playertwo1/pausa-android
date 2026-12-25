package com.pausa.android.feature.onboarding

import androidx.lifecycle.ViewModel
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.UserPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * State holder leve para S03 (Hoje), sem acoplamento com Navigation ou Room.
 * Permite composição simples pelo módulo :app.
 */
class TodayViewModel(
    initialState: TodayUiState = TodayUiState(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<TodayUiState> = _uiState.asStateFlow()

    fun updatePreferences(preferences: UserPreferences) {
        _uiState.update { current ->
            current.copy(
                defaultDurationSec = preferences.defaultDurationSec,
                targetWpmRangeLabel = "Faixa de referência: ${preferences.targetWpmMin}–${preferences.targetWpmMax} palavras/min",
                isAcousticOnlyMode = preferences.activeModelId == null,
                reduceMotion = preferences.reduceMotion,
            )
        }
    }

    fun updateLastSession(detail: SessionDetail?) {
        _uiState.update { current ->
            current.copy(
                lastSession = detail?.let(LastSessionSummary::fromSessionDetail),
            )
        }
    }

    fun updateLastSessionSummary(summary: LastSessionSummary?) {
        _uiState.update { current ->
            current.copy(lastSession = summary)
        }
    }

    fun updateGoalLabel(label: String) {
        _uiState.update { current ->
            current.copy(currentGoalLabel = label)
        }
    }

    fun updateAcousticOnlyMode(enabled: Boolean) {
        _uiState.update { current ->
            current.copy(isAcousticOnlyMode = enabled)
        }
    }
}
