package com.pausa.android.feature.settings

import com.pausa.android.core.domain.format.formatModelSize
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsModelsTest {
    @Test
    fun `retention policy labels match PT-BR spec`() {
        assertEquals("Excluir após revisão", RetentionPolicy.DELETE_AFTER_REVIEW.labelPtBr())
        assertEquals("24 horas", RetentionPolicy.HOURS_24.labelPtBr())
        assertEquals("7 dias", RetentionPolicy.DAYS_7.labelPtBr())
        assertEquals("30 dias", RetentionPolicy.DAYS_30.labelPtBr())
        assertEquals("90 dias", RetentionPolicy.DAYS_90.labelPtBr())
    }

    @Test
    fun `defaults are privacy safe`() {
        val prefs = UserPreferences()
        val settingsState = SettingsUiState()
        val privacyState = PrivacyUiState()

        assertFalse(prefs.saveTranscriptByDefault)
        assertFalse(settingsState.preferences.saveTranscriptByDefault)
        assertFalse(privacyState.preferences.saveTranscriptByDefault)
        assertFalse(privacyState.includeTranscript)
    }

    @Test
    fun `activeModelLabel shows acoustic mode when no installed active model`() {
        val stateNoModel =
            SettingsUiState(
                preferences = UserPreferences(activeModelId = null),
                availableModels = emptyList(),
            )
        assertEquals(ACOUSTIC_MODE_LABEL, stateNoModel.activeModelLabel)

        val stateNotInstalled =
            SettingsUiState(
                preferences = UserPreferences(activeModelId = "whisper-tiny-pt"),
                availableModels = listOf(sampleModel(state = ModelInstallState.NOT_INSTALLED)),
            )
        assertEquals(ACOUSTIC_MODE_LABEL, stateNotInstalled.activeModelLabel)

        val stateInstalled =
            SettingsUiState(
                preferences = UserPreferences(activeModelId = "whisper-tiny-pt"),
                availableModels = listOf(sampleModel(state = ModelInstallState.INSTALLED)),
            )
        assertEquals("Voz Compacta (PT-BR)", stateInstalled.activeModelLabel)
    }

    @Test
    fun `canRemoveModel blocks active model and non-removable states`() {
        val installed = sampleModel(id = "model-a", state = ModelInstallState.INSTALLED)
        val corrupt = sampleModel(id = "model-b", state = ModelInstallState.CORRUPT)
        val failed = sampleModel(id = "model-c", state = ModelInstallState.FAILED)
        val notInstalled = sampleModel(id = "model-d", state = ModelInstallState.NOT_INSTALLED)
        val downloading = sampleModel(id = "model-e", state = ModelInstallState.DOWNLOADING)
        val verifying = sampleModel(id = "model-f", state = ModelInstallState.VERIFYING)

        assertFalse(canRemoveModel(installed, activeModelId = "model-a"))
        assertTrue(canRemoveModel(installed, activeModelId = "other-model"))
        assertTrue(canRemoveModel(installed, activeModelId = null))

        assertFalse(canRemoveModel(corrupt, activeModelId = "model-b"))
        assertTrue(canRemoveModel(corrupt, activeModelId = null))

        assertFalse(canRemoveModel(failed, activeModelId = "model-c"))
        assertTrue(canRemoveModel(failed, activeModelId = null))

        assertFalse(canRemoveModel(notInstalled, activeModelId = null))
        assertFalse(canRemoveModel(downloading, activeModelId = null))
        assertFalse(canRemoveModel(verifying, activeModelId = null))
    }

    @Test
    fun `formatModelSize handles empty kb mb and gb`() {
        assertEquals("Tamanho indisponível", formatModelSize(0L))
        assertEquals("500 KB", formatModelSize(500_000L))
        assertEquals("75 MB", formatModelSize(75_000_000L))
        assertEquals("1,5 GB", formatModelSize(1_500_000_000L))
    }

    @Test
    fun `formatFlavorLabel distinguishes offline and standard`() {
        assertEquals("Offline (sem permissão de internet)", formatFlavorLabel("offline"))
        assertEquals(
            "Padrão (importação local de modelo)",
            formatFlavorLabel("standard", allowModelDownload = false),
        )
        assertEquals(
            "Padrão (download opcional de modelo)",
            formatFlavorLabel("standard", allowModelDownload = true),
        )
    }

    private fun sampleModel(
        id: String = "whisper-tiny-pt",
        state: ModelInstallState = ModelInstallState.INSTALLED,
    ): ModelManifest =
        ModelManifest(
            id = id,
            version = "1.0.0",
            architecture = "Whisper tiny multilingual",
            languages = listOf("pt"),
            url = "https://example.invalid/$id.bin",
            sha256 = "0000",
            sizeBytes = 75_000_000L,
            license = "MIT",
            runtime = "whisper.cpp",
            installState = state,
        )
}
