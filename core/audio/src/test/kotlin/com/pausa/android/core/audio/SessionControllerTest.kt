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

        override fun frames(): Flow<PcmFrame> = flow {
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
    fun `pausa manual de 30s nao entra em durationActiveMs AC03`() = runTest {
        var fakeNowMs = 10_000L
        val sources = mutableListOf<FakeAudioSource>()
        val writtenFrames = mutableListOf<PcmFrame>()

        val controller = SessionController(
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
    fun `cancelamento na contagem regressiva volta a IDLE`() = runTest {
        var sourceCreated = false
        val controller = SessionController(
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
    fun `erro na fonte de audio libera microfone e entra em RECOVER_OR_DISCARD AC04`() = runTest {
        val fakeSource = FakeAudioSource(failWith = IllegalStateException("Mic ocupado"))
        val controller = SessionController(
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
    fun `interrupcao manual libera microfone e nao retoma sozinho AC04`() = runTest {
        var fakeNowMs = 0L
        val fakeSource = FakeAudioSource()
        val controller = SessionController(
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
}
