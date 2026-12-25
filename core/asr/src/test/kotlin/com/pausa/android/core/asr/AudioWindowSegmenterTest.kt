package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.Interval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioWindowSegmenterTest {
    @Test
    fun segment_longSpeech_splitsIntoMax30sWindowsWith1sOverlap() {
        val segmenter =
            AudioWindowSegmenter(
                maxWindowMs = 30_000L,
                overlapMs = 1_000L,
                marginMs = 0L,
            )

        val windows =
            segmenter.segment(
                speechIntervals = listOf(Interval(0L, 65_000L)),
                totalDurationMs = 65_000L,
            )

        assertEquals(3, windows.size)
        windows.forEach { window ->
            assertTrue("Janela deve ter duração <= 30000 ms: ${window.durationMs}", window.durationMs <= 30_000L)
        }

        // Overlap exato de 1.000 ms entre janelas consecutivas do mesmo segmento de fala
        assertEquals(0L, windows[0].startMs)
        assertEquals(30_000L, windows[0].endMs)

        assertEquals(29_000L, windows[1].startMs)
        assertEquals(59_000L, windows[1].endMs)
        assertEquals(1_000L, windows[0].endMs - windows[1].startMs)

        assertEquals(58_000L, windows[2].startMs)
        assertEquals(65_000L, windows[2].endMs)
        assertEquals(1_000L, windows[1].endMs - windows[2].startMs)
    }

    @Test
    fun segment_prolongedSilenceBetweenSpeech_neverDecodesSilence() {
        val segmenter =
            AudioWindowSegmenter(
                maxWindowMs = 30_000L,
                overlapMs = 1_000L,
                marginMs = 200L,
            )

        val windows =
            segmenter.segment(
                speechIntervals =
                    listOf(
                        Interval(1_000L, 6_000L),
                        Interval(40_000L, 45_000L),
                    ),
                totalDurationMs = 50_000L,
            )

        assertEquals(2, windows.size)
        assertEquals(800L, windows[0].startMs)
        assertEquals(6_200L, windows[0].endMs)
        assertEquals(39_800L, windows[1].startMs)
        assertEquals(45_200L, windows[1].endMs)
        assertTrue(
            "Silêncio prolongado entre 6.200 ms e 39.800 ms não deve ser incluído",
            windows[0].endMs < windows[1].startMs,
        )
    }

    @Test
    fun segment_marginClampedToAudioBounds() {
        val segmenter =
            AudioWindowSegmenter(
                maxWindowMs = 30_000L,
                overlapMs = 1_000L,
                marginMs = 500L,
            )

        val windows =
            segmenter.segment(
                speechIntervals = listOf(Interval(100L, 9_800L)),
                totalDurationMs = 10_000L,
            )

        assertEquals(1, windows.size)
        assertEquals(0L, windows[0].startMs)
        assertEquals(10_000L, windows[0].endMs)
    }

    @Test
    fun segment_emptySpeechIntervals_returnsEmptyList() {
        val segmenter = AudioWindowSegmenter()
        assertTrue(segmenter.segment(emptyList()).isEmpty())
        assertTrue(segmenter.segment(listOf(Interval(1_000L, 1_000L))).isEmpty())
    }
}
