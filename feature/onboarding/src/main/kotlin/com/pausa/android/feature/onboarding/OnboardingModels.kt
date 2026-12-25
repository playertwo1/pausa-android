package com.pausa.android.feature.onboarding

import com.pausa.android.core.domain.model.MetricKey
import com.pausa.android.core.domain.model.MetricState
import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.ModelManifest
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.SessionDetail
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionSummaryMetrics
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class MicPermissionState {
    GRANTED,
    DENIED,
    PERMANENTLY_DENIED,
}

data class PreparationUiState(
    val model: ModelManifest? = null,
    val allowModelDownload: Boolean = true,
    val downloadProgress: Float? = null,
    val errorMessage: String? = null,
    val micPermission: MicPermissionState = MicPermissionState.DENIED,
    val useAcousticOnly: Boolean = false,
    val reduceMotion: Boolean = false,
) {
    val isModelInstalled: Boolean
        get() = model?.installState == ModelInstallState.INSTALLED

    val canContinue: Boolean
        get() = isModelInstalled || useAcousticOnly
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
        fun fromSessionDetail(detail: SessionDetail): LastSessionSummary {
            val wpmMetric = detail.metrics.firstOrNull { it.key == MetricKey.WPM_GLOBAL }
            val validWpm = wpmMetric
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

        fun fromSessionSummaryMetrics(summary: SessionSummaryMetrics): LastSessionSummary =
            LastSessionSummary(
                id = summary.session.id,
                mode = summary.session.mode,
                durationActiveMs = summary.session.durationActiveMs,
                wpmGlobal = summary.wpmGlobal,
                isAcousticOnly = summary.session.isAcousticOnly || summary.wpmGlobal == null,
                qualityState = summary.session.qualityState,
                createdAtUtcMs = summary.session.createdAtUtcMs,
            )
    }
}

data class TodayUiState(
    val defaultDurationSec: Int = 180,
    val currentGoalLabel: String = "Pausar entre ideias",
    val targetWpmRangeLabel: String? = null,
    val lastSession: LastSessionSummary? = null,
    val isAcousticOnlyMode: Boolean = false,
    val reduceMotion: Boolean = false,
)

const val TODAY_EMPTY_SESSION_MESSAGE =
    "Nenhuma sessão ainda. Faça seu primeiro ensaio de 3 minutos."

const val ACOUSTIC_ONLY_BADGE_LABEL = "Só acústico"

fun formatDurationMmSs(durationSec: Int): String {
    val clamped = durationSec.coerceAtLeast(0)
    val minutes = clamped / 60
    val seconds = clamped % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

fun formatDurationMsMmSs(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L).toInt()
    return formatDurationMmSs(totalSeconds)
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

fun formatModeLabel(mode: SessionMode): String = when (mode) {
    SessionMode.FREE_SPEECH -> "Fala livre"
}

fun formatLastSessionMetricLabel(summary: LastSessionSummary): String {
    val wpm = summary.wpmGlobal
    return if (summary.isAcousticOnly || wpm == null) {
        ACOUSTIC_ONLY_BADGE_LABEL
    } else {
        "${wpm.roundToInt()} palavras/min"
    }
}

fun formatModelStateLabel(state: ModelInstallState): String = when (state) {
    ModelInstallState.NOT_INSTALLED -> "Não instalado"
    ModelInstallState.DOWNLOADING -> "Baixando…"
    ModelInstallState.VERIFYING -> "Verificando integridade…"
    ModelInstallState.INSTALLED -> "Instalado"
    ModelInstallState.CORRUPT -> "Arquivo corrompido"
    ModelInstallState.FAILED -> "Falha na instalação"
}

fun formatMicPermissionLabel(state: MicPermissionState): String = when (state) {
    MicPermissionState.GRANTED -> "Permitido"
    MicPermissionState.DENIED -> "Não permitido"
    MicPermissionState.PERMANENTLY_DENIED -> "Negado permanentemente"
}
