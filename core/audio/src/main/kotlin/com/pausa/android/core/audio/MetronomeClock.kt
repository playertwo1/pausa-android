package com.pausa.android.core.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.ceil

/**
 * Relógio de pulso silencioso (metrônomo visual/háptico opcional) baseado em relógio monotônico.
 *
 * - Faixa configurável: 30..90 BPM (default 45 BPM -> intervalo nominal 1333,33 ms).
 * - Calcula deadlines a partir de [startTimeMs] para evitar drift acumulado.
 * - Nunca enfileira pulsos atrasados: se o tempo saltar vários intervalos, avança diretamente
 *   para o próximo slot futuro.
 * - [stop] interrompe imediatamente o loop de pulsos (AC11).
 */
class MetronomeClock(
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val delayMs: suspend (Long) -> Unit = { delay(it) },
) {
    private val _tickCount = MutableStateFlow(0L)
    val tickCount: StateFlow<Long> = _tickCount.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _currentBpm = MutableStateFlow(DEFAULT_BPM)
    val currentBpm: StateFlow<Int> = _currentBpm.asStateFlow()

    private var job: Job? = null
    private var startTimeMs: Long = 0L
    private var nextTickIndex: Long = 1L

    /**
     * Inicia o metrônomo no [scope] informado com [bpm] entre [MIN_BPM] e [MAX_BPM].
     */
    fun start(
        scope: CoroutineScope,
        bpm: Int = DEFAULT_BPM,
        onTick: (Long) -> Unit = {},
    ) {
        validateBpm(bpm)
        stop()

        _currentBpm.value = bpm
        _tickCount.value = 0L
        _isRunning.value = true

        val intervalMs = nominalIntervalMs(bpm)
        startTimeMs = nowMs()
        nextTickIndex = 1L

        job =
            scope.launch {
                try {
                    while (isActive && _isRunning.value) {
                        val now = nowMs()
                        val nextDeadlineMs = startTimeMs + ceil(nextTickIndex * intervalMs).toLong()
                        val waitMs = nextDeadlineMs - now

                        if (waitMs > 0L) {
                            delayMs(waitMs)
                        }

                        if (!isActive || !_isRunning.value) break

                        val afterWaitNow = nowMs()
                        if (afterWaitNow >= nextDeadlineMs) {
                            val newTick = _tickCount.value + 1L
                            _tickCount.value = newTick
                            onTick(newTick)

                            // Avança diretamente para o próximo tick futuro, sem enfileirar pulsos atrasados.
                            val elapsedSinceStart = (afterWaitNow - startTimeMs).coerceAtLeast(0L)
                            val computedNext = (elapsedSinceStart / intervalMs).toLong() + 1L
                            nextTickIndex = maxOf(nextTickIndex + 1L, computedNext)
                        }
                    }
                } finally {
                    _isRunning.value = false
                }
            }
    }

    /**
     * Inicia o modo determinístico/manual (sem lançar coroutine) para testes unitários.
     */
    fun startManual(bpm: Int = DEFAULT_BPM) {
        validateBpm(bpm)
        stop()
        _currentBpm.value = bpm
        _tickCount.value = 0L
        _isRunning.value = true
        startTimeMs = nowMs()
        nextTickIndex = 1L
    }

    /**
     * Avança no máximo 1 pulso se o deadline atual já tiver vencido no relógio monotônico.
     * Nunca enfileira pulsos atrasados. Retorna `true` se um pulso foi emitido.
     */
    fun stepIfDue(onTick: (Long) -> Unit = {}): Boolean {
        if (!_isRunning.value) return false
        val intervalMs = nominalIntervalMs(_currentBpm.value)
        val now = nowMs()
        val nextDeadlineMs = startTimeMs + (nextTickIndex * intervalMs).toLong()
        if (now < nextDeadlineMs) return false

        val newTick = _tickCount.value + 1L
        _tickCount.value = newTick
        onTick(newTick)

        val elapsedSinceStart = (now - startTimeMs).coerceAtLeast(0L)
        val computedNext = (elapsedSinceStart / intervalMs).toLong() + 1L
        nextTickIndex = maxOf(nextTickIndex + 1L, computedNext)
        return true
    }

    /**
     * Interrompe imediatamente o pulso (AC11).
     */
    fun stop() {
        _isRunning.value = false
        job?.cancel()
        job = null
    }

    companion object {
        const val MIN_BPM = 30
        const val MAX_BPM = 90
        const val DEFAULT_BPM = 45

        fun nominalIntervalMs(bpm: Int): Double {
            validateBpm(bpm)
            return 60_000.0 / bpm.toDouble()
        }

        private fun validateBpm(bpm: Int) {
            require(bpm in MIN_BPM..MAX_BPM) {
                "BPM fora da faixa permitida ($MIN_BPM..$MAX_BPM): $bpm"
            }
        }
    }
}
