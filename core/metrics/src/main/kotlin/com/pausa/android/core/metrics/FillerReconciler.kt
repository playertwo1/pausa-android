package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState
import com.pausa.android.core.domain.model.TranscriptRevision

/** Decisão tomada pelo usuário, e não apenas um candidato apontado pela regra. */
val FillerEvent.isUserDecision: Boolean
    get() = state != FillerState.CANDIDATE || source == FillerSource.USER

/**
 * Junta a nova detecção de um texto editado com o que já havia sido revisado (SPEC §5.1, AC07).
 *
 * As ocorrências antigas são localizadas no texto novo pelo alinhamento das palavras. As que
 * continuam lá mantêm a decisão do usuário e o tempo; as que sumiram do texto são descartadas.
 */
object FillerReconciler {
    /** Acima disso o alinhamento do trecho alterado é pulado, e ele volta a ter só candidatos. */
    private const val MAX_ALIGNMENT_CELLS = 4_000_000L

    fun reconcile(
        previous: TranscriptRevision?,
        editedText: String,
        reviewed: List<FillerEvent>,
        detected: List<FillerEvent>,
    ): List<FillerEvent> {
        if (previous == null || reviewed.isEmpty()) return detected
        val oldTokens =
            previous.words.takeIf { it.isNotEmpty() }?.let(PtBrTokenizer::tokenizeWords)
                ?: PtBrTokenizer.tokenize(previous.rawText)
        val newIndexOf =
            align(
                oldTokens.map { it.normalized },
                PtBrTokenizer.tokenize(editedText).map { it.normalized },
            )
        val moved = reviewed.mapNotNull { it.movedTo(newIndexOf) }
        val movedByRange = moved.associateBy { it.tokenStart to it.tokenEnd }

        val merged = detected.map { movedByRange[it.tokenStart to it.tokenEnd] ?: it }
        val extra =
            moved.filter { old ->
                old.isUserDecision && detected.none { it.tokenStart < old.tokenEnd && old.tokenStart < it.tokenEnd }
            }
        return (merged + extra).sortedBy { it.tokenStart }
    }

    private fun FillerEvent.movedTo(newIndexOf: IntArray): FillerEvent? {
        if (tokenStart < 0 || tokenEnd <= tokenStart || tokenEnd > newIndexOf.size) return null
        val start = newIndexOf[tokenStart]
        if (start < 0) return null
        val isContiguous = (tokenStart until tokenEnd).all { newIndexOf[it] == start + (it - tokenStart) }
        return if (isContiguous) copy(tokenStart = start, tokenEnd = start + (tokenEnd - tokenStart)) else null
    }

    /** Índice de cada palavra antiga no texto novo, ou -1 (maior subsequência comum). */
    private fun align(
        old: List<String>,
        new: List<String>,
    ): IntArray {
        val result = IntArray(old.size) { -1 }
        var prefix = 0
        while (prefix < old.size && prefix < new.size && old[prefix] == new[prefix]) {
            result[prefix] = prefix
            prefix++
        }
        var oldEnd = old.size
        var newEnd = new.size
        while (oldEnd > prefix && newEnd > prefix && old[oldEnd - 1] == new[newEnd - 1]) {
            result[--oldEnd] = --newEnd
        }

        val rows = oldEnd - prefix
        val cols = newEnd - prefix
        if (rows == 0 || cols == 0 || (rows + 1L) * (cols + 1L) > MAX_ALIGNMENT_CELLS) return result
        val length = Array(rows + 1) { IntArray(cols + 1) }
        for (i in rows - 1 downTo 0) {
            for (j in cols - 1 downTo 0) {
                length[i][j] =
                    if (old[prefix + i] == new[prefix + j]) {
                        length[i + 1][j + 1] + 1
                    } else {
                        maxOf(length[i + 1][j], length[i][j + 1])
                    }
            }
        }
        var i = 0
        var j = 0
        while (i < rows && j < cols) {
            when {
                old[prefix + i] == new[prefix + j] -> result[prefix + i++] = prefix + j++
                length[i + 1][j] >= length[i][j + 1] -> i++
                else -> j++
            }
        }
        return result
    }
}
