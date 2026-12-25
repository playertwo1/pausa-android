package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import org.junit.Assert.assertEquals
import org.junit.Test

class FillerReconcilerTest {
    private fun detect(text: String) = FillerDetector().detect("s-1", "t-1", PtBrTokenizer.tokenize(text))

    private fun reconcile(
        old: String,
        new: String,
        reviewed: List<FillerEvent>,
    ): List<FillerEvent> =
        FillerReconciler.reconcile(
            previous = TranscriptRevision("t-1", "s-1", 1, TranscriptOrigin.USER_EDITED, old, null, 0L),
            editedText = new,
            reviewed = reviewed,
            detected = detect(new),
        )

    private fun FillerEvent.decided(state: FillerState) = copy(state = state, source = FillerSource.USER)

    @Test
    fun `decisao acompanha a mesma ocorrencia quando o texto muda antes dela`() {
        val old = "eu acho né que hoje vai hum chover"
        val (ne, hum) = detect(old)
        val result =
            reconcile(
                old,
                "bom né eu acho né que hoje talvez vai hum chover muito",
                listOf(ne.decided(FillerState.REJECTED).copy(startMs = 900L), hum.decided(FillerState.CONFIRMED)),
            )
        assertEquals(
            listOf(1 to FillerState.CANDIDATE, 4 to FillerState.REJECTED, 9 to FillerState.CONFIRMED),
            result.map { it.tokenStart to it.state },
        )
        assertEquals(900L, result[1].startMs)
    }

    @Test
    fun `ocorrencia apagada do texto some e a marcada a mao permanece`() {
        val old = "olha né o projeto basicamente terminou"
        val manual =
            detect(old)
                .single()
                .copy(id = "m", tokenStart = 4, tokenEnd = 5, label = "basicamente")
                .decided(FillerState.MANUAL)
        val result = reconcile(old, "olha o projeto basicamente terminou", detect(old) + manual)
        assertEquals(listOf("basicamente" to 3), result.map { it.label to it.tokenStart })
    }

    @Test
    fun `sem transcricao anterior vale a nova deteccao`() {
        val detected = detect("né tipo hum")
        assertEquals(detected, FillerReconciler.reconcile(null, "né tipo hum", emptyList(), detected))
    }
}
