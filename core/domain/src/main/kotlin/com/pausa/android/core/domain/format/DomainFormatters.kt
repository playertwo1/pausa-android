package com.pausa.android.core.domain.format

import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.SessionMode
import java.util.Locale
import kotlin.math.roundToLong

val PT_BR_LOCALE: Locale = Locale.forLanguageTag("pt-BR")

fun formatDurationMmSs(durationSec: Int): String {
    val clamped = durationSec.coerceAtLeast(0)
    val minutes = clamped / 60
    val seconds = clamped % 60
    return String.format(PT_BR_LOCALE, "%02d:%02d", minutes, seconds)
}

fun formatDurationMsMmSs(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(PT_BR_LOCALE, "%02d:%02d", minutes, seconds)
}

fun formatModelSize(sizeBytes: Long): String {
    if (sizeBytes <= 0L) return "Tamanho indisponível"
    return when {
        sizeBytes >= 1_000_000_000L -> {
            val gb = sizeBytes / 1_000_000_000.0
            String.format(PT_BR_LOCALE, "%.1f GB", gb)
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

fun formatModelStateLabel(state: ModelInstallState): String =
    when (state) {
        ModelInstallState.NOT_INSTALLED -> "Não instalado"
        ModelInstallState.DOWNLOADING -> "Baixando…"
        ModelInstallState.VERIFYING -> "Verificando integridade…"
        ModelInstallState.INSTALLED -> "Instalado"
        ModelInstallState.CORRUPT -> "Arquivo corrompido"
        ModelInstallState.FAILED -> "Falha na instalação"
    }

fun formatModeLabel(mode: SessionMode): String =
    when (mode) {
        SessionMode.FREE_SPEECH -> "Fala livre"
    }

fun formatModelDisplayName(modelId: String?): String {
    val normalized = modelId?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (normalized.isEmpty()) return "Sem modelo"
    return when {
        normalized == "whisper-tiny-pt-q5_1" ||
            normalized == "whisper-tiny-pt" ||
            normalized.contains("whisper-tiny")
        -> "Voz Compacta (PT-BR)"
        normalized == "whisper-base-pt-q5_1" ||
            normalized == "whisper-base-pt" ||
            normalized.contains("whisper-base")
        -> "Voz Equilibrada (PT-BR)"
        normalized.contains("whisper-small") -> "Voz Detalhada (PT-BR)"
        else -> "Modelo local personalizado"
    }
}
