package com.pausa.android.feature.session

import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.model.targetDescription

const val MIN_METRONOME_BPM: Int = 30
const val MAX_METRONOME_BPM: Int = 90
const val DEFAULT_METRONOME_BPM: Int = 45
const val DEFAULT_SESSION_DURATION_SEC: Int = 180

val SESSION_DURATION_OPTIONS_SEC: List<Int> = listOf(60, 180, 300)

/**
 * Estado imutável da tela S04 (Configurar sessão) e preferências de pulso (S06).
 */
data class SessionConfigState(
    val durationSec: Int = DEFAULT_SESSION_DURATION_SEC,
    val topic: String = "",
    val goal: TrainingGoal? = null,
    val metronomeEnabled: Boolean = true,
    val metronomeBpm: Int = DEFAULT_METRONOME_BPM,
    val reduceMotion: Boolean = false,
    val isAcousticOnly: Boolean = false,
) {
    val sanitizedBpm: Int
        get() = clampMetronomeBpm(metronomeBpm)
}

/**
 * Estado imutável da tela imersiva S05 (Contagem, Ensaio e Pausado) e S14 (Interrupção).
 */
data class SessionRunUiState(
    val state: SessionState = SessionState.IDLE,
    val countdownSec: Int = 3,
    val elapsedActiveMs: Long = 0L,
    val durationLimitSec: Int = DEFAULT_SESSION_DURATION_SEC,
    val levelNormalized: Float = 0f,
    val amplitudes: List<Float> = emptyList(),
    val metronomeEnabled: Boolean = true,
    val metronomeBpm: Int = DEFAULT_METRONOME_BPM,
    val reduceMotion: Boolean = false,
    val pulseTick: Long = 0L,
    val microphoneActive: Boolean = false,
    val isAcousticOnly: Boolean = false,
    val interruptionReason: String? = null,
) {
    val remainingMs: Long
        get() =
            (durationLimitSec.coerceAtLeast(0).toLong() * 1000L - elapsedActiveMs.coerceAtLeast(0L))
                .coerceAtLeast(0L)

    val sanitizedBpm: Int
        get() = clampMetronomeBpm(metronomeBpm)

    val canAnalyzePartial: Boolean
        get() = elapsedActiveMs > 0L
}

/**
 * Garante que o BPM do metrônomo silencioso permaneça no intervalo normativo 30..90 (SPEC §5.4).
 */
fun clampMetronomeBpm(bpm: Int): Int = bpm.coerceIn(MIN_METRONOME_BPM, MAX_METRONOME_BPM)

/**
 * Formata milissegundos no padrão tabular `MM:SS`, limitando valores negativos a `00:00`.
 */
fun formatTimer(remainingOrElapsedMs: Long): String {
    val totalSeconds = remainingOrElapsedMs.coerceAtLeast(0L) / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%02d:%02d".format(minutes, seconds)
}

/**
 * Rótulo acessível para as opções de duração de S04.
 */
fun formatDurationOptionLabel(durationSec: Int): String {
    val minutes = durationSec / 60
    return "${durationSec}s (${minutes}m)"
}

/**
 * Garante que S14 nunca exiba stacktrace ou mensagens técnicas brutas ao usuário.
 */
fun sanitizeInterruptionReason(reason: String?): String {
    val trimmed = reason?.trim().orEmpty()
    if (trimmed.isEmpty()) {
        return "Sessão interrompida inesperadamente"
    }
    val looksLikeStacktrace =
        trimmed.contains("\n") ||
            trimmed.contains("\tat ") ||
            trimmed.contains("Exception:") ||
            trimmed.contains("Error:") ||
            trimmed.length > 160
    return if (looksLikeStacktrace) {
        "Sessão interrompida inesperadamente"
    } else {
        trimmed
    }
}

const val NO_GOAL_LABEL: String = "Nenhuma meta escolhida"

/** Aviso de S04 quando a meta não poderá ser avaliada sem transcrição. */
fun goalRequiresTranscriptWarning(
    goal: TrainingGoal?,
    isAcousticOnly: Boolean,
): String? =
    "Precisa de transcrição: não será avaliada no modo só acústico."
        .takeIf { isAcousticOnly && GoalPreset.of(goal)?.requiresTranscript == true }

fun goalOptionDescription(
    preset: GoalPreset,
    targetWpmMin: Int,
    targetWpmMax: Int,
    isAcousticOnly: Boolean,
): String {
    val goal = preset.toGoal(id = "", createdAtUtcMs = 0L, wpmMin = targetWpmMin, wpmMax = targetWpmMax)
    return listOfNotNull("${goal.targetDescription()}.", goalRequiresTranscriptWarning(goal, isAcousticOnly))
        .joinToString(" ")
}
