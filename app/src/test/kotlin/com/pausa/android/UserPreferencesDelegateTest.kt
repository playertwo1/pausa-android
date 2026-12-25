package com.pausa.android

import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UserPreferencesDelegateTest {
    @Test
    fun preferenceUpdates_persistAllFields() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val prefsRepo = InMemoryPreferencesRepository(UserPreferences())
            val modelRepo = InMemoryModelRepository()
            val delegate =
                UserPreferencesDelegate(
                    scope = this,
                    preferencesRepository = prefsRepo,
                    modelRepository = modelRepo,
                    ioDispatcher = dispatcher,
                )

            delegate.completeOnboarding()
            delegate.updateDuration(180)
            delegate.updateMetronome(bpm = 72, enabled = true, reduceMotion = true)
            delegate.updateRetentionPolicy(RetentionPolicy.DAYS_7)
            delegate.toggleSaveTranscriptByDefault(true)
            advanceUntilIdle()

            val updated = prefsRepo.observe().first()
            assertTrue(updated.onboardingCompleted)
            assertEquals(180, updated.defaultDurationSec)
            assertEquals(72, updated.metronomeBpm)
            assertTrue(updated.metronomeEnabled)
            assertTrue(updated.reduceMotion)
            assertEquals(RetentionPolicy.DAYS_7, updated.retentionPolicy)
            assertTrue(updated.saveTranscriptByDefault)

            delegate.toggleReduceMotion(false)
            advanceUntilIdle()
            assertFalse(prefsRepo.observe().first().reduceMotion)
        }

    @Test
    fun removeModel_delegatesToModelRepositoryAndSwallowsFailures() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val modelRepo = InMemoryModelRepository()
            val delegate =
                UserPreferencesDelegate(
                    scope = this,
                    preferencesRepository = InMemoryPreferencesRepository(UserPreferences()),
                    modelRepository = modelRepo,
                    ioDispatcher = dispatcher,
                )

            delegate.removeModel("whisper-tiny-pt")
            advanceUntilIdle()
            assertEquals(listOf("whisper-tiny-pt"), modelRepo.removedIds)

            modelRepo.shouldThrow = true
            delegate.removeModel("failing-model")
            advanceUntilIdle()
            assertEquals(listOf("whisper-tiny-pt"), modelRepo.removedIds)
        }

    private class InMemoryPreferencesRepository(
        initial: UserPreferences,
    ) : PreferencesRepository {
        private val state = MutableStateFlow(initial)

        override fun observe(): Flow<UserPreferences> = state

        override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
            state.value = transform(state.value)
        }
    }

    private class InMemoryModelRepository : ModelRepository {
        val removedIds = mutableListOf<String>()
        var shouldThrow = false

        override fun observeManifests(): Flow<List<ModelManifest>> = MutableStateFlow(emptyList())

        override suspend fun verifyAndInstall(
            manifest: ModelManifest,
            filePath: String,
        ): Result<ModelManifest> = Result.success(manifest)

        override suspend fun removeModel(id: String) {
            if (shouldThrow) error("falha ao remover modelo")
            removedIds += id
        }
    }
}
