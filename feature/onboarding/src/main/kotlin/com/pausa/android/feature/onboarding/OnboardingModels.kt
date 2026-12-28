package com.pausa.android.feature.onboarding

import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.ModelImportPhase
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionSummary
import com.pausa.android.core.domain.model.TrainingGoal
import kotlin.math.roundToInt

enum class MicPermissionState {
    GRANTED,
    DENIED,
    PERMANENTLY_DENIED,
}

data class PreparationUiState(
    val model: ModelManifest? = null,
    val allowModelDownload: Boolean = true,
    val downloadProgress: Float? = null,
    val importingModelId: String? = null,
    val importPhase: ModelImportPhase = ModelImportPhase.IDLE,
    val importProgress: Float? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val micPermission: MicPermissionState = MicPermissionState.DENIED,
    val useAcousticOnly: Boolean = false,
    val reduceMotion: Boolean = false,
) {
    val isModelInstalled: Boolean
        get() = model?.installState == ModelInstallState.INSTALLED

    val isImporting: Boolean
        get() =
            importingModelId != null ||
                importPhase == ModelImportPhase.STAGING ||
                importPhase == ModelImportPhase.VERIFYING ||
                model?.installState == ModelInstallState.VERIFYING

    val canContinue: Boolean
        get() = !isImporting && (isModelInstalled || useAcousticOnly)
}

data class LastSessionSummary(
    val id: String,
    val mode: SessionMode,
    val durationActiveMs: Long,
    val wpmGlobal: Double?,
    val isAcousticOnly: Boolean,
    val qualityState: QualityState,
    val createdAtUtcMs: Long,
) {
    companion object {
        fun fromSessionSummary(summary: SessionSummary): LastSessionSummary =
            LastSessionSummary(
                id = summary.session.id,
                mode = summary.session.mode,
                durationActiveMs = summary.session.durationActiveMs,
                wpmGlobal = summary.wpmGlobal,
                isAcousticOnly = summary.session.isAcousticOnly || summary.wpmGlobal == null,
                qualityState = summary.session.qualityState,
                createdAtUtcMs = summary.session.createdAtUtcMs,
            )

        fun fromSessionDetail(detail: SessionDetail): LastSessionSummary {
            val wpmMetric = detail.metrics.firstOrNull { it.key == MetricKey.WPM_GLOBAL }
            val validWpm =
                wpmMetric
                    ?.takeIf { it.state != MetricState.UNAVAILABLE }
                    ?.value

            return LastSessionSummary(
                id = detail.session.id,
                mode = detail.session.mode,
                durationActiveMs = detail.session.durationActiveMs,
                wpmGlobal = validWpm,
                isAcousticOnly = detail.session.isAcousticOnly || validWpm == null,
                qualityState = detail.session.qualityState,
                createdAtUtcMs = detail.session.createdAtUtcMs,
            )
        }
    }
}

data class TodayUiState(
    val defaultDurationSec: Int = 180,
    val currentGoal: TrainingGoal? = null,
    val lastSession: LastSessionSummary? = null,
    val isAcousticOnlyMode: Boolean = false,
    val reduceMotion: Boolean = false,
)

const val TODAY_EMPTY_SESSION_MESSAGE =
    "Nenhuma sessão ainda. Faça seu primeiro ensaio de 3 minutos."

const val ACOUSTIC_ONLY_BADGE_LABEL = "Só acústico"

fun formatLastSessionMetricLabel(summary: LastSessionSummary): String {
    val wpm = summary.wpmGlobal
    return if (summary.isAcousticOnly || wpm == null) {
        ACOUSTIC_ONLY_BADGE_LABEL
    } else {
        "${wpm.roundToInt()} palavras/min"
    }
}

fun formatMicPermissionLabel(state: MicPermissionState): String =
    when (state) {
        MicPermissionState.GRANTED -> "Permitido"
        MicPermissionState.DENIED -> "Não permitido"
        MicPermissionState.PERMANENTLY_DENIED -> "Negado permanentemente"
    }
