package com.pausa.android.core.asr

import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptReconcilerTest {
    private val reconciler = TranscriptReconciler(overlapWindowMs = 1_000L)

    @Test
    fun reconcile_overlapOneSecond_doesNotDuplicateWords() {
        val window1 =
            WindowTranscript(
                windowStartMs = 0L,
                segmentIndex = 0,
                segmentOffsetMs = 0L,
                words =
                    listOf(
                        Word("hoje", 0L, 400L, 0.9f, TimestampQuality.APPROXIMATE),
                        Word("vamos", 450L, 850L, 0.9f, TimestampQuality.APPROXIMATE),
                        Word("falar", 29_100L, 29_500L, 0.88f, TimestampQuality.APPROXIMATE),
                        Word("sobre", 29_550L, 29_950L, 0.88f, TimestampQuality.APPROXIMATE),
                    ),
            )
        // Janela 2 começa em 29.000 ms (overlap de 1.000 ms com o final da janela 1)
        val window2 =
            WindowTranscript(
                windowStartMs = 29_000L,
                segmentIndex = 0,
                segmentOffsetMs = 29_000L,
                words =
                    listOf(
                        Word("Falar", 120L, 520L, 0.91f, TimestampQuality.APPROXIMATE),
                        Word("sobre,", 560L, 950L, 0.91f, TimestampQuality.APPROXIMATE),
                        Word("pausas", 1_050L, 1_500L, 0.93f, TimestampQuality.APPROXIMATE),
                        Word("claras", 1_550L, 2_000L, 0.92f, TimestampQuality.APPROXIMATE),
                    ),
            )

        val result =
            reconciler.reconcile(
                windows = listOf(window1, window2),
                language = "pt",
                modelId = ModelManifestCatalog.MODEL_ID_TINY_PT_Q5_1,
            )

        assertEquals(
            listOf("hoje", "vamos", "falar", "sobre", "pausas", "claras"),
            result.words.map { it.text },
        )
        assertEquals("hoje vamos falar sobre pausas claras", result.rawText)
        assertEquals(30_050L, result.words[4].startMs)
        assertEquals(30_500L, result.words[4].endMs)
    }

    @Test
    fun reconcile_afterManualPause_shiftsAbsoluteOffsetsAndDoesNotDropWords() {
        val beforePause =
            WindowTranscript(
                windowStartMs = 0L,
                segmentIndex = 0,
                segmentOffsetMs = 0L,
                isAfterManualPause = false,
                words =
                    listOf(
                        Word("primeiro", 500L, 900L, 0.9f, TimestampQuality.APPROXIMATE),
                        Word("bloco", 950L, 1_400L, 0.9f, TimestampQuality.APPROXIMATE),
                    ),
            )
        val afterPause =
            WindowTranscript(
                windowStartMs = 15_000L,
                segmentIndex = 1,
                segmentOffsetMs = 15_000L,
                isAfterManualPause = true,
                words =
                    listOf(
                        Word("bloco", 200L, 600L, 0.9f, TimestampQuality.APPROXIMATE),
                        Word("seguinte", 650L, 1_100L, 0.9f, TimestampQuality.APPROXIMATE),
                    ),
            )

        val result =
            reconciler.reconcile(
                windows = listOf(beforePause, afterPause),
                language = "pt",
                modelId = ModelManifestCatalog.MODEL_ID_BASE_PT_Q5_1,
            )

        assertEquals(
            listOf("primeiro", "bloco", "bloco", "seguinte"),
            result.words.map { it.text },
        )
        assertEquals(15_200L, result.words[2].startMs)
        assertEquals(15_600L, result.words[2].endMs)
        assertEquals(15_650L, result.words[3].startMs)
        assertEquals(16_100L, result.words[3].endMs)
    }

    @Test
    fun reconcile_preservesTimestampQualityWithoutUpgradingPrecision() {
        val window =
            WindowTranscript(
                windowStartMs = 5_000L,
                segmentIndex = 0,
                segmentOffsetMs = 5_000L,
                words =
                    listOf(
                        Word("aprox", 100L, 300L, 0.8f, TimestampQuality.APPROXIMATE),
                        Word("segmento", 0L, 2_000L, null, TimestampQuality.SEGMENT_ONLY),
                        Word("semtempo", null, null, null, TimestampQuality.NONE),
                    ),
            )

        val result =
            reconciler.reconcile(
                windows = listOf(window),
                language = "pt",
                modelId = ModelManifestCatalog.MODEL_ID_TINY_PT_Q5_1,
            )

        assertEquals(TimestampQuality.APPROXIMATE, result.words[0].timestampQuality)
        assertEquals(TimestampQuality.SEGMENT_ONLY, result.words[1].timestampQuality)
        assertEquals(TimestampQuality.NONE, result.words[2].timestampQuality)
        assertEquals(5_100L, result.words[0].startMs)
        assertEquals(5_000L, result.words[1].startMs)
        assertEquals(7_000L, result.words[1].endMs)
        assertEquals(null, result.words[2].startMs)
    }

    @Test
    fun reconcile_emptyWindows_returnsEmptyTranscript() {
        val result =
            reconciler.reconcile(
                windows = emptyList(),
                language = "pt",
                modelId = ModelManifestCatalog.MODEL_ID_TINY_PT_Q5_1,
            )

        assertEquals("", result.rawText)
        assertTrue(result.words.isEmpty())
    }
}
