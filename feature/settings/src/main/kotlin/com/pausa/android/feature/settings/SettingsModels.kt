package com.pausa.android.feature.settings

import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.UserPreferences
import java.util.Locale
import kotlin.math.roundToLong

const val ACOUSTIC_MODE_LABEL = "Modo acústico (sem modelo)"
const val EXPORT_IRREVERSIBLE_WARNING = "Exportações já compartilhadas não podem ser revogadas."
const val INCLUDE_TRANSCRIPT_LABEL = "Incluir transcrição (desligado por padrão)"
const val AUDIO_NEVER_EXPORTED_NOTE = "O áudio nunca é incluído no JSON exportado."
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
        "Modelos de voz locais possuem licenças próprias exibidas no manifesto."

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val availableModels: List<ModelManifest> = emptyList(),
    val appVersion: String = "0.1.0",
    val flavor: String = "standard",
    val allowModelDownload: Boolean = true,
) {
    val activeModel: ModelManifest?
        get() =
            preferences.activeModelId?.let { activeId ->
                availableModels.firstOrNull { it.id == activeId && it.installState == ModelInstallState.INSTALLED }
            }

    val activeModelLabel: String
        get() = activeModel?.let { "${it.id} (${it.version})" } ?: ACOUSTIC_MODE_LABEL
}

data class PrivacyUiState(
    val preferences: UserPreferences = UserPreferences(),
    val includeTranscript: Boolean = false,
    val exportPreviewJson: String? = null,
    val isGeneratingPreview: Boolean = false,
    val isDeletingAll: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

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

fun formatModelStateLabel(state: ModelInstallState): String =
    when (state) {
        ModelInstallState.NOT_INSTALLED -> "Não instalado"
        ModelInstallState.DOWNLOADING -> "Baixando…"
        ModelInstallState.VERIFYING -> "Verificando integridade…"
        ModelInstallState.INSTALLED -> "Instalado"
        ModelInstallState.CORRUPT -> "Arquivo corrompido"
        ModelInstallState.FAILED -> "Falha na instalação"
    }

fun formatModelSize(sizeBytes: Long): String {
    if (sizeBytes <= 0L) return "Tamanho indisponível"
    return when {
        sizeBytes >= 1_000_000_000L -> {
            val gb = sizeBytes / 1_000_000_000.0
            String.format(Locale.forLanguageTag("pt-BR"), "%.1f GB", gb)
        }
        sizeBytes >= 1_000_000L -> {
            val mb = (sizeBytes / 1_000_000.0).roundToLong()
            "$mb MB"
        }
        else -> {
            val kb = (sizeBytes / 1_000.0).roundToLong().coerceAtLeast(1L)
            "$kb KB"
        }
    }
}

fun formatFlavorLabel(flavor: String): String =
    when (flavor.lowercase(Locale.ROOT)) {
        "offline" -> "offline (sem permissão de internet)"
        "standard" -> "standard (download opcional de modelo)"
        else -> flavor
    }
