package com.pausa.android.feature.settings

import com.pausa.android.core.domain.format.formatModelDisplayName
import com.pausa.android.core.domain.model.ModelImportPhase
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.UserPreferences
import java.util.Locale

const val ACOUSTIC_MODE_LABEL = "Modo acústico (sem modelo)"
const val EXPORT_IRREVERSIBLE_WARNING = "Exportações já compartilhadas não podem ser revogadas."
const val INCLUDE_TRANSCRIPT_LABEL = "Incluir transcrição (desligado por padrão)"
const val AUDIO_NEVER_EXPORTED_NOTE = "O áudio nunca é incluído no arquivo exportado."
const val DELETE_ALL_CONFIRM_MESSAGE =
    "Esta ação remove histórico, metas, áudios e transcrições deste aparelho."
const val DELETE_ALL_STEP_TWO_MESSAGE =
    "Esta exclusão não pode ser desfeita. Deseja realmente apagar todos os dados locais agora?"
const val OFFLINE_BADGE_LABEL = "Sem envio externo automático — funciona 100% offline"
const val ACCESSIBILITY_SUPPORT_NOTE =
    "O Pausa oferece suporte a fonte ampliada até 200%, navegação com TalkBack e alternativas textuais para gráficos e indicadores."
const val CLINICAL_DISCLAIMER =
    "O Pausa é um treinador pessoal de comunicação verbal. Ele não realiza diagnóstico clínico nem avaliação de eloquência."
const val LICENSES_SUMMARY =
    "Componentes com licenças permissivas (Apache-2.0 e MIT), incluindo AndroidX, Jetpack Compose, Material 3, Room e Kotlin Coroutines. " +
        "Modelos de voz locais possuem licenças próprias exibidas no catálogo."

data class ExportSessionOption(
    val sessionId: String,
    val modeLabel: String,
    val dateLabel: String,
    val durationLabel: String,
    val modelDisplayName: String,
    val isAcousticOnly: Boolean,
)

data class ExportSummaryMetadata(
    val sessionId: String,
    val dateLabel: String,
    val durationLabel: String,
    val modeLabel: String,
    val metricsSummary: String,
    val modelDisplayName: String,
    val includesTranscript: Boolean,
)

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val availableModels: List<ModelManifest> = emptyList(),
    val appVersion: String = "0.1.0",
    val flavor: String = "standard",
    val allowModelDownload: Boolean = false,
    val importingModelId: String? = null,
    val importPhase: ModelImportPhase = ModelImportPhase.IDLE,
    val importProgress: Float? = null,
    val modelStatusMessage: String? = null,
    val modelErrorMessage: String? = null,
) {
    val activeModel: ModelManifest?
        get() =
            preferences.activeModelId?.let { activeId ->
                availableModels.firstOrNull { it.id == activeId && it.installState == ModelInstallState.INSTALLED }
            }

    val activeModelLabel: String
        get() = activeModel?.let { formatModelDisplayName(it.id) } ?: ACOUSTIC_MODE_LABEL

    val isAnyModelImporting: Boolean
        get() =
            importingModelId != null ||
                importPhase == ModelImportPhase.STAGING ||
                importPhase == ModelImportPhase.VERIFYING ||
                availableModels.any { it.installState == ModelInstallState.VERIFYING }
}

data class PrivacyUiState(
    val preferences: UserPreferences = UserPreferences(),
    val availableSessions: List<ExportSessionOption> = emptyList(),
    val selectedSessionId: String? = null,
    val includeTranscript: Boolean = false,
    val exportSummaryMetadata: ExportSummaryMetadata? = null,
    val exportPreviewJson: String? = null,
    val isGeneratingPreview: Boolean = false,
    val isDeletingAll: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val exportStatusMessage: String? = null,
    val exportErrorMessage: String? = null,
    val deleteStatusMessage: String? = null,
    val deleteErrorMessage: String? = null,
) {
    val selectedSession: ExportSessionOption?
        get() =
            selectedSessionId?.let { id -> availableSessions.firstOrNull { it.sessionId == id } }
                ?: availableSessions.firstOrNull()
}

fun RetentionPolicy.labelPtBr(): String =
    when (this) {
        RetentionPolicy.DELETE_AFTER_REVIEW -> "Excluir após revisão"
        RetentionPolicy.HOURS_24 -> "24 horas"
        RetentionPolicy.DAYS_7 -> "7 dias"
        RetentionPolicy.DAYS_30 -> "30 dias"
        RetentionPolicy.DAYS_90 -> "90 dias"
    }

fun RetentionPolicy.descriptionPtBr(): String =
    when (this) {
        RetentionPolicy.DELETE_AFTER_REVIEW ->
            "Apaga o áudio após você revisar o resultado. Sem áudio, não é possível ouvir trechos depois."
        RetentionPolicy.HOURS_24 ->
            "Mantém o áudio criptografado no aparelho por 24 horas para revisão."
        RetentionPolicy.DAYS_7 ->
            "Mantém o áudio criptografado no aparelho por 7 dias."
        RetentionPolicy.DAYS_30 ->
            "Mantém o áudio criptografado no aparelho por 30 dias."
        RetentionPolicy.DAYS_90 ->
            "Mantém o áudio criptografado no aparelho por 90 dias."
    }

fun isModelInUse(
    model: ModelManifest,
    activeModelId: String?,
): Boolean = activeModelId != null && model.id == activeModelId

/**
 * Regras de remoção de modelo (SPEC §4.4):
 * - Nunca permitir remover o modelo atualmente em uso.
 * - Permitir remover somente quando há arquivo local/estado removível
 *   (INSTALLED, CORRUPT ou FAILED).
 */
fun canRemoveModel(
    model: ModelManifest,
    activeModelId: String?,
): Boolean {
    if (isModelInUse(model, activeModelId)) return false
    return when (model.installState) {
        ModelInstallState.INSTALLED,
        ModelInstallState.CORRUPT,
        ModelInstallState.FAILED,
        -> true
        ModelInstallState.NOT_INSTALLED,
        ModelInstallState.DOWNLOADING,
        ModelInstallState.VERIFYING,
        -> false
    }
}

fun formatFlavorLabel(
    flavor: String,
    allowModelDownload: Boolean = false,
): String =
    when (flavor.lowercase(Locale.ROOT)) {
        "offline" -> "Offline (sem permissão de internet)"
        "standard" ->
            if (allowModelDownload) {
                "Padrão (download opcional de modelo)"
            } else {
                "Padrão (importação local de modelo)"
            }
        else -> flavor
    }
