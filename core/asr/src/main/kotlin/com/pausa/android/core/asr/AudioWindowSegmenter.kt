package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.Interval
import kotlin.math.max
import kotlin.math.min

/**
 * Janela de áudio enviada para decodificação ASR, derivada apenas de regiões com fala.
 */
data class AudioWindow(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val sourceSegmentIndex: Int,
    val coreStartMs: Long,
    val coreEndMs: Long,
) {
    init {
        require(startMs >= 0L && endMs >= startMs) {
            "AudioWindow inválida: startMs=$startMs, endMs=$endMs"
        }
        require(coreStartMs >= 0L && coreEndMs >= coreStartMs) {
            "Core interval inválido: coreStartMs=$coreStartMs, coreEndMs=$coreEndMs"
        }
    }

    val durationMs: Long
        get() = endMs - startMs
}

/**
 * Divide regiões de fala detectadas pelo VAD em janelas de até 30 s (alvo 20–30 s)
 * com margem e overlap ajustável (~1 s), evitando decodificar silêncio prolongado.
 */
class AudioWindowSegmenter(
    val maxWindowMs: Long = DEFAULT_MAX_WINDOW_MS,
    val overlapMs: Long = DEFAULT_OVERLAP_MS,
    val marginMs: Long = DEFAULT_MARGIN_MS,
) {
    init {
        require(maxWindowMs in 1_000L..30_000L) {
            "maxWindowMs deve estar entre 1000 e 30000 ms (recebido: $maxWindowMs)."
        }
        require(overlapMs >= 0L && overlapMs < maxWindowMs) {
            "overlapMs deve ser >= 0 e < maxWindowMs (recebido: $overlapMs, maxWindowMs: $maxWindowMs)."
        }
        require(marginMs >= 0L) {
            "marginMs deve ser >= 0 (recebido: $marginMs)."
        }
    }

    /**
     * Segmenta uma lista de intervalos de fala em janelas ≤ [maxWindowMs] com overlap [overlapMs].
     * Intervalos de silêncio prolongado entre regiões de fala nunca são incluídos nas janelas.
     */
    fun segment(
        speechIntervals: List<Interval>,
        totalDurationMs: Long? = null,
    ): List<AudioWindow> {
        val validIntervals =
            speechIntervals
                .filter { it.durationMs > 0L }
                .sortedBy { it.startMs }
        if (validIntervals.isEmpty()) return emptyList()

        val windows = mutableListOf<AudioWindow>()
        var nextIndex = 0
        val stepMs = maxWindowMs - overlapMs

        validIntervals.forEachIndexed { segmentIndex, interval ->
            val paddedStart = max(0L, interval.startMs - marginMs)
            val paddedEndRaw = interval.endMs + marginMs
            val paddedEnd =
                if (totalDurationMs != null) {
                    min(totalDurationMs, paddedEndRaw)
                } else {
                    paddedEndRaw
                }

            if (paddedEnd <= paddedStart) return@forEachIndexed

            if (paddedEnd - paddedStart <= maxWindowMs) {
                windows.add(
                    AudioWindow(
                        index = nextIndex++,
                        startMs = paddedStart,
                        endMs = paddedEnd,
                        sourceSegmentIndex = segmentIndex,
                        coreStartMs = interval.startMs,
                        coreEndMs = interval.endMs,
                    ),
                )
            } else {
                var windowStart = paddedStart
                while (windowStart < paddedEnd) {
                    val windowEnd = min(paddedEnd, windowStart + maxWindowMs)
                    val coreStart = max(interval.startMs, windowStart)
                    val coreEnd = min(interval.endMs, windowEnd)

                    windows.add(
                        AudioWindow(
                            index = nextIndex++,
                            startMs = windowStart,
                            endMs = windowEnd,
                            sourceSegmentIndex = segmentIndex,
                            coreStartMs = coreStart,
                            coreEndMs = max(coreStart, coreEnd),
                        ),
                    )

                    if (windowEnd >= paddedEnd) break
                    windowStart += stepMs
                }
            }
        }

        return windows
    }

    companion object {
        const val DEFAULT_MAX_WINDOW_MS: Long = 30_000L
        const val DEFAULT_OVERLAP_MS: Long = 1_000L
        const val DEFAULT_MARGIN_MS: Long = 200L
    }
}
