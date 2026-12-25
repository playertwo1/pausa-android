package com.pausa.android

import com.pausa.android.core.domain.model.PcmFrame

/**
 * Acumulador thread-safe de quadros PCM durante uma sessão ativa,
 * drenado de forma atômica para o armazenamento criptografado ao encerrar.
 */
class PcmCaptureBuffer {
    private val lock = Any()
    private val chunks = mutableListOf<ShortArray>()
    private var totalSamples: Long = 0L
    private var sampleRate: Int = 16_000

    fun append(frame: PcmFrame) {
        synchronized(lock) {
            if (frame.samples.isNotEmpty()) {
                chunks.add(frame.samples.copyOf())
                totalSamples += frame.samples.size.toLong()
                sampleRate = frame.rate
            }
        }
    }

    fun hasSamples(): Boolean = synchronized(lock) { totalSamples > 0L }

    fun snapshot(): Snapshot =
        synchronized(lock) {
            Snapshot(
                chunks = chunks.map { it.copyOf() },
                totalSamples = totalSamples,
                sampleRate = sampleRate,
            )
        }

    fun clear() {
        synchronized(lock) {
            chunks.clear()
            totalSamples = 0L
            sampleRate = 16_000
        }
    }

    data class Snapshot(
        val chunks: List<ShortArray>,
        val totalSamples: Long,
        val sampleRate: Int,
    )
}
