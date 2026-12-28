package com.pausa.android.core.storage.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.core.domain.port.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** DataStore de preferências do app (arquivo privado `pausa_preferences.preferences_pb`). */
val Context.pausaPreferencesStore: DataStore<Preferences> by preferencesDataStore(name = "pausa_preferences")

/**
 * Persiste [UserPreferences] em `DataStore<Preferences>` (SPEC §6.1).
 * Valores ausentes ou desconhecidos (por exemplo, uma política de retenção removida) voltam ao padrão.
 */
class DataStorePreferencesRepository(
    private val dataStore: DataStore<Preferences>,
) : PreferencesRepository {
    override fun observe(): Flow<UserPreferences> = dataStore.data.map { it.toUserPreferences() }

    override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
        dataStore.edit { prefs ->
            prefs.writeFrom(transform(prefs.toUserPreferences()))
        }
    }

    private fun Preferences.toUserPreferences(): UserPreferences {
        val defaults = UserPreferences()
        return UserPreferences(
            onboardingCompleted = this[Keys.ONBOARDING_COMPLETED] ?: defaults.onboardingCompleted,
            defaultDurationSec = this[Keys.DEFAULT_DURATION_SEC] ?: defaults.defaultDurationSec,
            metronomeBpm = this[Keys.METRONOME_BPM] ?: defaults.metronomeBpm,
            metronomeEnabled = this[Keys.METRONOME_ENABLED] ?: defaults.metronomeEnabled,
            reduceMotion = this[Keys.REDUCE_MOTION] ?: defaults.reduceMotion,
            retentionPolicy =
                this[Keys.RETENTION_POLICY]
                    ?.let { name -> RetentionPolicy.entries.firstOrNull { it.name == name } }
                    ?: defaults.retentionPolicy,
            saveTranscriptByDefault = this[Keys.SAVE_TRANSCRIPT_BY_DEFAULT] ?: defaults.saveTranscriptByDefault,
            activeModelId = this[Keys.ACTIVE_MODEL_ID],
            targetWpmMin = this[Keys.TARGET_WPM_MIN] ?: defaults.targetWpmMin,
            targetWpmMax = this[Keys.TARGET_WPM_MAX] ?: defaults.targetWpmMax,
            micPermissionRequestedOnce =
                this[Keys.MIC_PERMISSION_REQUESTED_ONCE]
                    ?: defaults.micPermissionRequestedOnce,
        )
    }

    private fun MutablePreferences.writeFrom(value: UserPreferences) {
        this[Keys.ONBOARDING_COMPLETED] = value.onboardingCompleted
        this[Keys.DEFAULT_DURATION_SEC] = value.defaultDurationSec
        this[Keys.METRONOME_BPM] = value.metronomeBpm
        this[Keys.METRONOME_ENABLED] = value.metronomeEnabled
        this[Keys.REDUCE_MOTION] = value.reduceMotion
        this[Keys.RETENTION_POLICY] = value.retentionPolicy.name
        this[Keys.SAVE_TRANSCRIPT_BY_DEFAULT] = value.saveTranscriptByDefault
        val modelId = value.activeModelId
        if (modelId != null) this[Keys.ACTIVE_MODEL_ID] = modelId else remove(Keys.ACTIVE_MODEL_ID)
        this[Keys.TARGET_WPM_MIN] = value.targetWpmMin
        this[Keys.TARGET_WPM_MAX] = value.targetWpmMax
        this[Keys.MIC_PERMISSION_REQUESTED_ONCE] = value.micPermissionRequestedOnce
    }

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val DEFAULT_DURATION_SEC = intPreferencesKey("default_duration_sec")
        val METRONOME_BPM = intPreferencesKey("metronome_bpm")
        val METRONOME_ENABLED = booleanPreferencesKey("metronome_enabled")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val RETENTION_POLICY = stringPreferencesKey("retention_policy")
        val SAVE_TRANSCRIPT_BY_DEFAULT = booleanPreferencesKey("save_transcript_by_default")
        val ACTIVE_MODEL_ID = stringPreferencesKey("active_model_id")
        val TARGET_WPM_MIN = intPreferencesKey("target_wpm_min")
        val TARGET_WPM_MAX = intPreferencesKey("target_wpm_max")
        val MIC_PERMISSION_REQUESTED_ONCE = booleanPreferencesKey("mic_permission_requested_once")
    }
}
