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
            assertEquals("falha ao remover modelo", delegate.modelManagementState.value.errorMessage)

            delegate.dismissModelFeedback()
            assertEquals(null, delegate.modelManagementState.value.errorMessage)
        }

    @Test
    fun setActiveModelAndImportLocalModel_updatePreferencesAndStatusState() =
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
            val manifest =
                ModelManifest(
                    id = "whisper-tiny-pt",
                    version = "1.0",
                    architecture = "ggml",
                    languages = listOf("pt"),
                    url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny.bin",
                    sha256 = "a".repeat(64),
                    sizeBytes = 1024L,
                    license = "MIT",
                    runtime = "whisper.cpp",
                )

            val importResult = delegate.importLocalModel(manifest, "/tmp/fake.bin")
            assertTrue(importResult.isSuccess)
            assertEquals("whisper-tiny-pt", prefsRepo.observe().first().activeModelId)
            assertTrue(
                delegate.modelManagementState.value.statusMessage!!
                    .contains("whisper-tiny-pt"),
            )

            delegate.setActiveModel(null)
            advanceUntilIdle()
            assertEquals(null, prefsRepo.observe().first().activeModelId)
            assertEquals("Modo somente acústico ativado.", delegate.modelManagementState.value.statusMessage)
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
