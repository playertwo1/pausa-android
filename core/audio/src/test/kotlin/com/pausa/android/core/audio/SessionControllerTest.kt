package com.pausa.android.core.audio

import com.pausa.android.core.domain.model.PcmFrame
import com.pausa.android.core.domain.model.SessionState
import com.pausa.android.core.domain.port.AudioSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionControllerTest {
    private class FakeAudioSource(
        private val failWith: Throwable? = null,
    ) : AudioSource {
        var stopped: Boolean = false
        var framesEmitted: Int = 0

        override fun frames(): Flow<PcmFrame> =
            flow {
                emit(PcmFrame(startSample = 0L, samples = ShortArray(320) { 4000 }, rate = 16_000))
                framesEmitted++
                if (failWith != null) {
                    throw failWith
                }
                awaitCancellation()
            }

        override suspend fun stop() {
            stopped = true
        }
    }

    @Test
    fun `pausa manual de 30s nao entra em durationActiveMs AC03`() =
        runTest {
            var fakeNowMs = 10_000L
            val sources = mutableListOf<FakeAudioSource>()
            val writtenFrames = mutableListOf<PcmFrame>()

            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = {
                        FakeAudioSource().also { sources += it }
                    },
                    pcmChunkSink = PcmChunkSink { writtenFrames += it },
                    nowMs = { fakeNowMs },
                    countdownStepDelayMs = 100L,
                    sessionIdGenerator = { "session-ac03" },
                )

            controller.startCountdown(durationLimitSec = 180, bpm = 45, metronomeEnabled = false)
            assertEquals(SessionState.COUNTDOWN, controller.snapshot.value.state)

            // Conclui contagem regressiva (3 * 100ms)
            advanceTimeBy(350L)
            runCurrent()
            assertEquals(SessionState.RECORDING, controller.snapshot.value.state)

            // 10 segundos de gravação ativa
            fakeNowMs += 10_000L
            controller.pauseManual()
            assertEquals(SessionState.USER_PAUSED, controller.snapshot.value.state)
            assertEquals(10_000L, controller.snapshot.value.durationActiveMs)
            assertTrue("Microfone deve ser liberado na pausa manual", sources.first().stopped)
            assertEquals(1, controller.snapshot.value.segments.size)

            // 30 segundos em pausa manual (NÃO deve contar em durationActiveMs!)
            fakeNowMs += 30_000L
            assertEquals(10_000L, controller.refreshActiveDuration())

            // Retoma e grava mais 5 segundos
            controller.resume()
            assertEquals(SessionState.RECORDING, controller.snapshot.value.state)
            fakeNowMs += 5_000L

            val result = controller.stopAndFinalize()
            assertEquals(SessionState.FINALIZING, controller.snapshot.value.state)
            assertEquals("Pausa manual de 30s não pode entrar em durationActiveMs", 15_000L, result.durationActiveMs)
            assertEquals(2, result.segments.size)
            assertEquals(0L, result.segments[0].mediaStartMs)
            assertEquals(10_000L, result.segments[0].mediaEndMs)
            assertEquals(10_000L, result.segments[1].mediaStartMs)
            assertEquals(15_000L, result.segments[1].mediaEndMs)
            assertTrue("Todas as fontes devem estar liberadas", sources.all { it.stopped })
            assertTrue(writtenFrames.isNotEmpty())
        }

    @Test
    fun `cancelamento na contagem regressiva volta a IDLE`() =
        runTest {
            var sourceCreated = false
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = {
                        sourceCreated = true
                        FakeAudioSource()
                    },
                    countdownStepDelayMs = 500L,
                )

            controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            assertEquals(SessionState.COUNTDOWN, controller.snapshot.value.state)

            advanceTimeBy(400L)
            controller.cancelCountdown()
            assertEquals(SessionState.IDLE, controller.snapshot.value.state)
            assertEquals(0, controller.snapshot.value.countdownRemainingSec)

            // Avança além do tempo da contagem para garantir que não inicia gravação
            advanceTimeBy(5_000L)
            runCurrent()
            assertEquals(SessionState.IDLE, controller.snapshot.value.state)
            assertTrue("Microfone nunca deve ser aberto após cancelamento", !sourceCreated)
        }

    @Test
    fun `erro na fonte de audio libera microfone e entra em RECOVER_OR_DISCARD AC04`() =
        runTest {
            val fakeSource = FakeAudioSource(failWith = IllegalStateException("Mic ocupado"))
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { fakeSource },
                    countdownStepDelayMs = 100L,
                )

            controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            advanceTimeBy(400L)
            runCurrent()

            assertEquals(SessionState.RECOVER_OR_DISCARD, controller.snapshot.value.state)
            assertEquals("Mic ocupado", controller.snapshot.value.interruptionReason)
            assertTrue("Microfone deve ser liberado no finally em caso de erro", fakeSource.stopped)
        }

    @Test
    fun `interrupcao manual libera microfone e nao retoma sozinho AC04`() =
        runTest {
            var fakeNowMs = 0L
            val fakeSource = FakeAudioSource()
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { fakeSource },
                    nowMs = { fakeNowMs },
                    countdownStepDelayMs = 50L,
                )

            controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            advanceTimeBy(200L)
            runCurrent()
            assertEquals(SessionState.RECORDING, controller.snapshot.value.state)

            fakeNowMs += 2_000L
            controller.interrupt("chamada_recebida")

            assertEquals(SessionState.RECOVER_OR_DISCARD, controller.snapshot.value.state)
            assertEquals("chamada_recebida", controller.snapshot.value.interruptionReason)
            assertTrue(fakeSource.stopped)

            // Reset explícito volta para IDLE
            controller.resetToIdle()
            assertEquals(SessionState.IDLE, controller.snapshot.value.state)
        }

    private class ScriptedAudioSource(
        private val blocks: List<Pair<Long, Short>>,
        private val rate: Int = 16_000,
    ) : AudioSource {
        var stopped: Boolean = false

        override fun frames(): Flow<PcmFrame> =
            flow {
                val frameSize = 320 // 20 ms @ 16 kHz
                var startSample = 0L
                for ((durationMs, amplitude) in blocks) {
                    val frameCount = (durationMs / 20L).toInt()
                    repeat(frameCount) {
                        emit(
                            PcmFrame(
                                startSample = startSample,
                                samples = ShortArray(frameSize) { amplitude },
                                rate = rate,
                            ),
                        )
                        startSample += frameSize
                    }
                }
                awaitCancellation()
            }

        override suspend fun stop() {
            stopped = true
        }
    }

    @Test
    fun `pausa manual cenario A 10s fala pausa 5s fala resulta em aproximadamente 15000ms`() =
        runTest {
            var fakeNowMs = 0L
            var segment = 0
            val sources =
                listOf(
                    ScriptedAudioSource(listOf(10_000L to 4000.toShort())),
                    ScriptedAudioSource(listOf(5_000L to 4000.toShort())),
                )
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { sources[segment++] },
                    nowMs = { fakeNowMs },
                    countdownStepDelayMs = 10L,
                )

            controller.startCountdown(durationLimitSec = 180, bpm = 45, metronomeEnabled = false)
            advanceTimeBy(100L)
            runCurrent()

            fakeNowMs += 10_000L
            controller.pauseManual()
            fakeNowMs += 30_000L

            controller.resume()
            runCurrent()
            fakeNowMs += 5_000L

            val result = controller.stopAndFinalize()
            val totalSpeechMs = result.speechIntervals.sumOf { it.durationMs }
            assertTrue(
                "Esperado ~15000ms de fala, obtido ${totalSpeechMs}ms (intervalos=${result.speechIntervals})",
                totalSpeechMs in 14_900L..15_100L,
            )
            assertTrue(sources.all { it.stopped })
        }

    @Test
    fun `pausa manual cenario B 9s fala 1s silencio pausa 1s silencio 4s fala resulta em aproximadamente 13000ms`() =
        runTest {
            var fakeNowMs = 0L
            var segment = 0
            val sources =
                listOf(
                    ScriptedAudioSource(listOf(9_000L to 4000.toShort(), 1_000L to 0.toShort())),
                    ScriptedAudioSource(listOf(1_000L to 0.toShort(), 4_000L to 4000.toShort())),
                )
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { sources[segment++] },
                    nowMs = { fakeNowMs },
                    countdownStepDelayMs = 10L,
                )

            controller.startCountdown(durationLimitSec = 180, bpm = 45, metronomeEnabled = false)
            advanceTimeBy(100L)
            runCurrent()

            fakeNowMs += 10_000L
            controller.pauseManual()
            fakeNowMs += 15_000L

            controller.resume()
            runCurrent()
            fakeNowMs += 5_000L

            val result = controller.stopAndFinalize()
            val totalSpeechMs = result.speechIntervals.sumOf { it.durationMs }
            assertTrue(
                "Esperado ~13000ms de fala, obtido ${totalSpeechMs}ms (intervalos=${result.speechIntervals})",
                totalSpeechMs in 12_900L..13_100L,
            )
            assertTrue(
                "Intervalos não podem se sobrepor: ${result.speechIntervals}",
                result.speechIntervals.zipWithNext().all { (a, b) -> b.startMs >= a.endMs },
            )
        }

    @Test
    fun `pausa manual cenario C 3s fala 7s silencio pausa 5s silencio 3s fala sem sobreposicao nem pausa falsa`() =
        runTest {
            var fakeNowMs = 0L
            var segment = 0
            val sources =
                listOf(
                    ScriptedAudioSource(listOf(3_000L to 4000.toShort(), 7_000L to 0.toShort())),
                    ScriptedAudioSource(listOf(5_000L to 0.toShort(), 3_000L to 4000.toShort())),
                )
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { sources[segment++] },
                    nowMs = { fakeNowMs },
                    countdownStepDelayMs = 10L,
                )

            controller.startCountdown(durationLimitSec = 180, bpm = 45, metronomeEnabled = false)
            advanceTimeBy(100L)
            runCurrent()

            fakeNowMs += 10_000L
            controller.pauseManual()
            fakeNowMs += 20_000L

            controller.resume()
            runCurrent()
            fakeNowMs += 8_000L

            val result = controller.stopAndFinalize()
            assertEquals("Devem existir exatamente 2 intervalos de fala", 2, result.speechIntervals.size)
            val first = result.speechIntervals[0]
            val second = result.speechIntervals[1]
            assertTrue("Primeiro intervalo ~[0, 3000]: $first", first.startMs in 0L..100L && first.endMs in 2_900L..3_100L)
            assertTrue("Segundo intervalo ~[15000, 18000]: $second", second.startMs in 14_900L..15_100L && second.endMs in 17_900L..18_100L)
            assertTrue("Sem sobreposição", second.startMs >= first.endMs)
        }

    @Test
    fun `interrupt durante COUNTDOWN volta para IDLE e retorna null AC04`() =
        runTest {
            var sourceCreated = false
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = {
                        sourceCreated = true
                        FakeAudioSource()
                    },
                    countdownStepDelayMs = 500L,
                )

            controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            assertEquals(SessionState.COUNTDOWN, controller.snapshot.value.state)

            val partial = controller.interrupt("chamada_no_countdown")
            assertEquals(null, partial)
            assertEquals(SessionState.IDLE, controller.snapshot.value.state)
            assertEquals(null, controller.getPendingCaptureResult())

            advanceTimeBy(5_000L)
            runCurrent()
            assertEquals(SessionState.IDLE, controller.snapshot.value.state)
            assertTrue("Microfone não deve ser aberto após interrupção no countdown", !sourceCreated)
        }

    @Test
    fun `interrupt durante RECORDING devolve SessionCaptureResult parcial com speechIntervals preservados AC04`() =
        runTest {
            var fakeNowMs = 0L
            val source = ScriptedAudioSource(listOf(2_000L to 4000.toShort()))
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { source },
                    nowMs = { fakeNowMs },
                    countdownStepDelayMs = 10L,
                    sessionIdGenerator = { "session-s14" },
                )

            controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            advanceTimeBy(100L)
            runCurrent()
            assertEquals(SessionState.RECORDING, controller.snapshot.value.state)

            fakeNowMs += 2_000L
            val partial = controller.interrupt("perda_foco_audio")

            assertEquals(SessionState.RECOVER_OR_DISCARD, controller.snapshot.value.state)
            assertTrue(source.stopped)
            assertTrue("Resultado parcial deve ser retornado", partial != null)
            assertEquals("session-s14", partial?.sessionId)
            assertEquals(partial, controller.getPendingCaptureResult())
            assertTrue(
                "Intervalos de fala devem ser preservados para S14: ${partial?.speechIntervals}",
                (partial?.speechIntervals?.sumOf { it.durationMs } ?: 0L) >= 1_900L,
            )
        }

    @Test
    fun `ciclo completo stopAndFinalize ate markSaved permite iniciar nova sessao`() =
        runTest {
            var fakeNowMs = 0L
            var sessionCounter = 0
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { FakeAudioSource() },
                    nowMs = { fakeNowMs },
                    countdownStepDelayMs = 10L,
                    sessionIdGenerator = { "session-${++sessionCounter}" },
                )

            controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            advanceTimeBy(100L)
            runCurrent()
            assertEquals(SessionState.RECORDING, controller.snapshot.value.state)

            fakeNowMs += 1_000L
            controller.stopAndFinalize()
            assertEquals(SessionState.FINALIZING, controller.snapshot.value.state)

            controller.markAnalyzing()
            assertEquals(SessionState.ANALYZING, controller.snapshot.value.state)

            controller.markReview()
            assertEquals(SessionState.REVIEW, controller.snapshot.value.state)

            controller.markSaved()
            assertEquals(SessionState.SAVED, controller.snapshot.value.state)

            // Deve permitir iniciar nova sessão diretamente após SAVED
            controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            assertEquals(SessionState.COUNTDOWN, controller.snapshot.value.state)
            assertEquals("session-2", controller.snapshot.value.sessionId)
            assertEquals(null, controller.getPendingCaptureResult())
        }

    @Test
    fun `handleFrame encaminha o mesmo array PCM ao sink sem copia defensiva extra`() =
        runTest {
            val originalSamples = ShortArray(320) { 3000 }
            val sinkFrames = mutableListOf<PcmFrame>()
            val source =
                object : AudioSource {
                    override fun frames(): Flow<PcmFrame> =
                        flow {
                            emit(PcmFrame(startSample = 0L, samples = originalSamples, rate = 16_000))
                            awaitCancellation()
                        }

                    override suspend fun stop() = Unit
                }

            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { source },
                    pcmChunkSink = PcmChunkSink { sinkFrames += it },
                    countdownStepDelayMs = 10L,
                )

            controller.startCountdown(durationLimitSec = 60, bpm = 45, metronomeEnabled = false)
            advanceTimeBy(50L)
            runCurrent()

            assertEquals(1, sinkFrames.size)
            assertTrue(
                "Sink deve receber o mesmo ShortArray sem alocação redundante de snapshot()",
                sinkFrames.first().samples === originalSamples,
            )
        }

    @Test
    fun `atualizacoes concorrentes de pulso, telemetria e pausa preservam estado atomico`() =
        runTest {
            var fakeNowMs = 0L
            val source = ScriptedAudioSource(listOf(1_000L to 4000.toShort()))
            val controller =
                SessionController(
                    scope = backgroundScope,
                    audioSourceFactory = { source },
                    nowMs = { fakeNowMs },
                    countdownStepDelayMs = 10L,
                )

            controller.startCountdown(durationLimitSec = 60, bpm = 60, metronomeEnabled = true)
            advanceTimeBy(50L)
            runCurrent()
            assertEquals(SessionState.RECORDING, controller.snapshot.value.state)

            // Avança metrônomo e chama refreshActiveDuration concorrentemente
            fakeNowMs += 1_500L
            advanceTimeBy(1_500L)
            runCurrent()
            assertEquals(1_500L, controller.refreshActiveDuration())
            assertTrue("Pulso do metrônomo deve ter avançado", controller.snapshot.value.pulseTick > 0L)
            assertTrue(
                "Amplitudes recentes devem estar preenchidas",
                controller.snapshot.value.recentAmplitudes
                    .isNotEmpty(),
            )

            // Pausa e verifica que refreshActiveDuration não sobrescreve estado nem duração acumulada
            controller.pauseManual()
            assertEquals(SessionState.USER_PAUSED, controller.snapshot.value.state)
            val pausedDuration = controller.snapshot.value.durationActiveMs
            fakeNowMs += 5_000L
            assertEquals(pausedDuration, controller.refreshActiveDuration())
            assertEquals(SessionState.USER_PAUSED, controller.snapshot.value.state)
            assertEquals(pausedDuration, controller.snapshot.value.durationActiveMs)
        }
}
