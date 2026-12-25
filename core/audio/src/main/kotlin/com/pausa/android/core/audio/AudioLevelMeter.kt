package com.pausa.android.core.audio

import com.pausa.android.core.domain.model.AudioQualityMetrics
import com.pausa.android.core.domain.model.QualityState
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Medição instantânea de nível e integridade para um bloco PCM.
 */
data class AudioLevelSample(
    val rmsDbfs: Double,
    val clippingRatio: Double,
    val normalizedLevel: Float,
    val isSilent: Boolean,
    val isHighClipping: Boolean,
)

/**
 * Medidor de nível RMS dBFS, taxa de clipping e nível normalizado (SPEC §4.1, §5 M06).
 */
class AudioLevelMeter(
    private val silenceThresholdDbfs: Double = SILENCE_THRESHOLD_DBFS,
    private val highClippingThreshold: Double = HIGH_CLIPPING_RATIO_THRESHOLD,
    private val minVisualDbfs: Double = MIN_VISUAL_DBFS,
) {
    /**
     * Calcula métricas acústicas para [samples].
     */
    fun measure(samples: ShortArray): AudioLevelSample {
        if (samples.isEmpty()) {
            return AudioLevelSample(
                rmsDbfs = SILENCE_FLOOR_DBFS,
                clippingRatio = 0.0,
                normalizedLevel = 0f,
                isSilent = true,
                isHighClipping = false,
            )
        }

        var sumSquares = 0.0
        var clippedCount = 0

        for (sample in samples) {
            val value = sample.toInt()
            sumSquares += value.toDouble() * value.toDouble()
            if (abs(value) >= CLIPPING_SAMPLE_THRESHOLD) {
                clippedCount++
            }
        }

        val rms = sqrt(sumSquares / samples.size.toDouble())
        val rmsDbfs = 20.0 * log10(max(MIN_NORMALIZED_RMS, rms / FULL_SCALE_AMPLITUDE))
        val clippingRatio = clippedCount.toDouble() / samples.size.toDouble()
        val normalizedLevel =
            ((rmsDbfs - minVisualDbfs) / (0.0 - minVisualDbfs))
                .toFloat()
                .coerceIn(0f, 1f)

        return AudioLevelSample(
            rmsDbfs = rmsDbfs,
            clippingRatio = clippingRatio,
            normalizedLevel = normalizedLevel,
            isSilent = rmsDbfs < silenceThresholdDbfs,
            isHighClipping = clippingRatio > highClippingThreshold,
        )
    }

    /**
     * Converte uma medição e contagem de frames perdidos em [AudioQualityMetrics].
     */
    fun toQualityMetrics(
        sample: AudioLevelSample,
        droppedFrames: Int,
    ): AudioQualityMetrics {
        val qualityState =
            when {
                sample.isSilent -> QualityState.SILENT
                sample.isHighClipping -> QualityState.NOISY
                droppedFrames > 0 -> QualityState.DEGRADED
                else -> QualityState.GOOD
            }

        return AudioQualityMetrics(
            rmsDbfs = sample.rmsDbfs,
            clippingRatio = sample.clippingRatio,
            droppedFrames = droppedFrames,
            isSilent = sample.isSilent,
            isNoisy = sample.isHighClipping,
            qualityState = qualityState,
        )
    }

    companion object {
        const val FULL_SCALE_AMPLITUDE = 32768.0
        const val MIN_NORMALIZED_RMS = 1e-9
        const val CLIPPING_SAMPLE_THRESHOLD = 32700
        const val SILENCE_THRESHOLD_DBFS = -55.0
        const val HIGH_CLIPPING_RATIO_THRESHOLD = 0.05
        const val MIN_VISUAL_DBFS = -60.0
        const val SILENCE_FLOOR_DBFS = -180.0
    }
}

/**
 * Acumulador incremental de qualidade de áudio ao longo de uma sessão.
 *
 * Detecta ruído estacionário (limiar experimental documentado v1.0):
 * com pelo menos [MIN_WINDOWS_FOR_STATIONARY_NOISE] janelas, sinal não silencioso
 * (`p10 > -45.0 dBFS`) e faixa dinâmica comprimida (`p90 - p10 < 6.0 dB`),
 * marca `isNoisy = true` e `qualityState = QualityState.NOISY` (AC06, SPEC §4.2).
 */
class AudioQualityAccumulator(
    private val silenceThresholdDbfs: Double = AudioLevelMeter.SILENCE_THRESHOLD_DBFS,
    private val highClippingThreshold: Double = AudioLevelMeter.HIGH_CLIPPING_RATIO_THRESHOLD,
    private val minWindowsForStationaryNoise: Int = MIN_WINDOWS_FOR_STATIONARY_NOISE,
    private val stationaryNoiseP10ThresholdDbfs: Double = STATIONARY_NOISE_P10_THRESHOLD_DBFS,
    private val stationaryNoiseMaxDynamicRangeDb: Double = STATIONARY_NOISE_MAX_DYNAMIC_RANGE_DB,
) {
    private var totalSamples: Long = 0L
    private var sumSquares: Double = 0.0
    private var clippedSamples: Long = 0L
    private val windowRmsDbfsSamples = mutableListOf<Double>()

    fun add(samples: ShortArray) {
        if (samples.isEmpty()) return
        var windowSumSquares = 0.0
        for (sample in samples) {
            val value = sample.toInt()
            val sq = value.toDouble() * value.toDouble()
            windowSumSquares += sq
            sumSquares += sq
            if (abs(value) >= AudioLevelMeter.CLIPPING_SAMPLE_THRESHOLD) {
                clippedSamples++
            }
        }
        totalSamples += samples.size.toLong()
        val windowRms = sqrt(windowSumSquares / samples.size.toDouble())
        val windowRmsDbfs =
            20.0 *
                log10(
                    max(AudioLevelMeter.MIN_NORMALIZED_RMS, windowRms / AudioLevelMeter.FULL_SCALE_AMPLITUDE),
                )
        windowRmsDbfsSamples += windowRmsDbfs
    }

    fun reset() {
        totalSamples = 0L
        sumSquares = 0.0
        clippedSamples = 0L
        windowRmsDbfsSamples.clear()
    }

    fun buildMetrics(droppedFrames: Int): AudioQualityMetrics {
        if (totalSamples == 0L) {
            return AudioQualityMetrics(
                rmsDbfs = null,
                clippingRatio = 0.0,
                droppedFrames = droppedFrames,
                isSilent = true,
                isNoisy = false,
                qualityState = QualityState.INSUFFICIENT,
                sampleCount = 0L,
            )
        }

        val rms = sqrt(sumSquares / totalSamples.toDouble())
        val rmsDbfs = 20.0 * log10(max(AudioLevelMeter.MIN_NORMALIZED_RMS, rms / AudioLevelMeter.FULL_SCALE_AMPLITUDE))
        val clippingRatio = clippedSamples.toDouble() / totalSamples.toDouble()
        val isSilent = rmsDbfs < silenceThresholdDbfs
        val isHighClipping = clippingRatio > highClippingThreshold
        val isStationaryNoise =
            if (windowRmsDbfsSamples.size >= minWindowsForStationaryNoise) {
                val sorted = windowRmsDbfsSamples.sorted()
                val p10 = percentile(sorted, 0.10)
                val p90 = percentile(sorted, 0.90)
                p10 > stationaryNoiseP10ThresholdDbfs && (p90 - p10) < stationaryNoiseMaxDynamicRangeDb
            } else {
                false
            }
        val isNoisy = isHighClipping || isStationaryNoise
        val qualityState =
            when {
                isSilent -> QualityState.SILENT
                isNoisy -> QualityState.NOISY
                droppedFrames > 0 -> QualityState.DEGRADED
                else -> QualityState.GOOD
            }

        return AudioQualityMetrics(
            rmsDbfs = rmsDbfs,
            clippingRatio = clippingRatio,
            droppedFrames = droppedFrames,
            isSilent = isSilent,
            isNoisy = isNoisy,
            qualityState = qualityState,
            sampleCount = totalSamples,
        )
    }

    private fun percentile(
        sorted: List<Double>,
        p: Double,
    ): Double {
        if (sorted.isEmpty()) return AudioLevelMeter.SILENCE_FLOOR_DBFS
        if (sorted.size == 1) return sorted[0]
        val index = ((sorted.size - 1) * p).coerceIn(0.0, (sorted.size - 1).toDouble())
        val lower = index.toInt()
        val upper = (lower + 1).coerceAtMost(sorted.size - 1)
        val weight = index - lower
        return sorted[lower] * (1.0 - weight) + sorted[upper] * weight
    }

    companion object {
        const val MIN_WINDOWS_FOR_STATIONARY_NOISE = 10
        const val STATIONARY_NOISE_P10_THRESHOLD_DBFS = -45.0
        const val STATIONARY_NOISE_MAX_DYNAMIC_RANGE_DB = 6.0
    }
}
