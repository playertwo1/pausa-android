package com.pausa.android

import com.pausa.android.core.domain.model.PcmFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmCaptureBufferTest {

    @Test
    fun drain_returnsAppendedChunksWithoutCopyingAndClearsBufferAtomically() {
        val buffer = PcmCaptureBuffer()
        val first = shortArrayOf(1, 2, 3)
        val second = shortArrayOf(4, 5)

        buffer.append(PcmFrame(samples = first, rate = 16_000, startSample = 0L))
        buffer.append(PcmFrame(samples = second, rate = 16_000, startSample = 3L))
        assertTrue(buffer.hasSamples())

        val drained = buffer.drain()
        assertEquals(2, drained.chunks.size)
        assertSame(first, drained.chunks[0])
        assertSame(second, drained.chunks[1])
        assertEquals(5L, drained.totalSamples)
        assertEquals(16_000, drained.sampleRate)

        assertFalse(buffer.hasSamples())
        val secondDrain = buffer.drain()
        assertTrue(secondDrain.chunks.isEmpty())
        assertEquals(0L, secondDrain.totalSamples)
    }
}
