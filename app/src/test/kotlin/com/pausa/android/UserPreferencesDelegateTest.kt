package com.pausa.android

import com.pausa.android.core.asr.InsufficientStorageException
import com.pausa.android.core.asr.ModelImportFailureReason
import com.pausa.android.core.asr.ModelVerificationException
import com.pausa.android.core.domain.model.ModelImportPhase
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.core.domain.port.ModelRepository
import com.pausa.android.core.domain.port.PreferencesRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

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
            val statusMessage = delegate.modelManagementState.value.statusMessage!!
            assertTrue(statusMessage.contains("Voz Compacta (PT-BR)"))
            assertFalse(statusMessage.contains("whisper-tiny-pt"))

            delegate.setActiveModel(null)
            advanceUntilIdle()
            assertEquals(null, prefsRepo.observe().first().activeModelId)
            assertEquals("Modo somente acústico ativado.", delegate.modelManagementState.value.statusMessage)
        }

    @Test
    fun startLocalModelImport_locksDuplicatesUpdatesProgressAndCanBeCancelled() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val prefsRepo = InMemoryPreferencesRepository(UserPreferences())
            val gate = CompletableDeferred<Unit>()
            val modelRepo = InMemoryModelRepository(streamGate = gate)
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

            delegate.startLocalModelImport(
                manifest = manifest,
                openInputStream = { ByteArrayInputStream(ByteArray(16)) },
                expectedSizeBytes = 16L,
            )
            // Duplicate tap while active must be ignored
            delegate.startLocalModelImport(
                manifest = manifest,
                openInputStream = { ByteArrayInputStream(ByteArray(16)) },
                expectedSizeBytes = 16L,
            )
            assertEquals("whisper-tiny-pt", delegate.modelManagementState.value.importingModelId)
            assertEquals(ModelImportPhase.STAGING, delegate.modelManagementState.value.importPhase)

            delegate.cancelModelImport()
            advanceUntilIdle()
            assertNull(delegate.modelManagementState.value.importingModelId)
            assertEquals(ModelImportPhase.IDLE, delegate.modelManagementState.value.importPhase)
            assertNull(delegate.modelManagementState.value.errorMessage)
            assertTrue(modelRepo.streamVerifyCalls <= 1)
        }

    @Test
    fun mapModelImportErrorPtBr_returnsPlainPortugueseWithoutPathsBytesOrHashes() {
        val hexHash = "a".repeat(64)
        val errors =
            listOf(
                InsufficientStorageException(requiredBytes = 999_999_999L, availableBytes = 123L),
                ModelVerificationException(
                    modelId = "whisper-tiny-pt",
                    reason = "SHA-256 mismatch at /data/user/0/app/file.bin expected $hexHash",
                    failureReason = ModelImportFailureReason.CHECKSUM_MISMATCH,
                ),
                ModelVerificationException(
                    modelId = "whisper-tiny-pt",
                    reason = "Size mismatch: expected 77704715 bytes, got 12345 bytes",
                    failureReason = ModelImportFailureReason.SIZE_MISMATCH,
                ),
                ModelVerificationException(
                    modelId = "whisper-tiny-pt",
                    reason = "Cannot open /storage/emulated/0/Download/model.bin",
                    failureReason = ModelImportFailureReason.UNREADABLE_SOURCE,
                ),
                ModelVerificationException(
                    modelId = "whisper-tiny-pt",
                    reason = "IO failure /data/local/tmp/model.part",
                    failureReason = ModelImportFailureReason.IO_ERROR,
                ),
            )
        errors.forEach { err ->
            val mapped = UserPreferencesDelegate.mapModelImportErrorPtBr(err)
            assertFalse("Must not leak paths: $mapped", mapped.contains("/data/") || mapped.contains("/storage/"))
            assertFalse("Must not leak 64-char hash: $mapped", mapped.contains(hexHash))
            assertFalse("Must not leak raw byte counts: $mapped", mapped.contains("77704715") || mapped.contains("999999999"))
        }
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

    private class InMemoryModelRepository(
        private val streamGate: CompletableDeferred<Unit>? = null,
    ) : ModelRepository {
        val removedIds = mutableListOf<String>()
        var shouldThrow = false
        var streamVerifyCalls = 0

        override fun observeManifests(): Flow<List<ModelManifest>> = MutableStateFlow(emptyList())

        override suspend fun verifyAndInstall(
            manifest: ModelManifest,
            filePath: String,
        ): Result<ModelManifest> = Result.success(manifest)

        override suspend fun verifyAndInstall(
            manifest: ModelManifest,
            openInputStream: () -> InputStream,
            expectedSizeBytes: Long?,
            onProgress: (Float) -> Unit,
        ): Result<ModelManifest> {
            streamVerifyCalls++
            onProgress(0.5f)
            streamGate?.await()
            onProgress(1f)
            return Result.success(manifest)
        }

        override suspend fun removeModel(id: String) {
            if (shouldThrow) error("falha ao remover modelo")
            removedIds += id
        }
    }
}
