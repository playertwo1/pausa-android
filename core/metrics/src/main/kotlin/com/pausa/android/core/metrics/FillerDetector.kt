package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.FillerEvent
import com.pausa.android.core.domain.model.FillerSource
import com.pausa.android.core.domain.model.FillerState

/**
 * Detector determinístico de candidatos a muletas PT-BR (SPEC §5.1).
 *
 * - Lista versionada ([FILLER_LIST_VERSION]).
 * - *Longest-match* para termos multiword ("é que", "assim ó") sem dupla contagem.
 * - Regras simples de contexto para reduzir falsos positivos semânticos óbvios.
 * - Todos os eventos produzidos têm `state = CANDIDATE` e `source = AUTO_RULE`.
 *
 * Convenção de índice em [FillerEvent]: `tokenStart` inclusivo, `tokenEnd` exclusivo (`[tokenStart, tokenEnd)`).
 */
class FillerDetector(
    private val multiwordFillers: List<List<String>> = DEFAULT_MULTIWORD_FILLERS,
    private val singleWordFillers: Set<String> = DEFAULT_SINGLE_WORD_FILLERS,
) {
    private val sortedMultiword = multiwordFillers.sortedByDescending { it.size }

    fun detect(
        sessionId: String,
        transcriptId: String,
        tokens: List<Token>,
    ): List<FillerEvent> {
        if (tokens.isEmpty()) return emptyList()
        val events = mutableListOf<FillerEvent>()
        var i = 0
        var eventCounter = 0

        while (i < tokens.size) {
            val multiMatch = matchMultiword(tokens, i)
            if (multiMatch != null) {
                val endIdx = i + multiMatch.size
                val startMs = tokens[i].startMs
                val endMs = tokens[endIdx - 1].endMs ?: startMs
                events.add(
                    FillerEvent(
                        id = "$sessionId-filler-${eventCounter++}",
                        sessionId = sessionId,
                        transcriptId = transcriptId,
                        tokenStart = i,
                        tokenEnd = endIdx,
                        startMs = startMs,
                        endMs = endMs,
                        label = multiMatch.joinToString(" "),
                        state = FillerState.CANDIDATE,
                        source = FillerSource.AUTO_RULE,
                    ),
                )
                i = endIdx
                continue
            }

            val word = tokens[i].normalized
            if (word in singleWordFillers && !isSemanticUse(tokens, i, word)) {
                events.add(
                    FillerEvent(
                        id = "$sessionId-filler-${eventCounter++}",
                        sessionId = sessionId,
                        transcriptId = transcriptId,
                        tokenStart = i,
                        tokenEnd = i + 1,
                        startMs = tokens[i].startMs,
                        endMs = tokens[i].endMs,
                        label = word,
                        state = FillerState.CANDIDATE,
                        source = FillerSource.AUTO_RULE,
                    ),
                )
            }
            i++
        }

        return events
    }

    private fun matchMultiword(
        tokens: List<Token>,
        startIndex: Int,
    ): List<String>? {
        for (phrase in sortedMultiword) {
            if (startIndex + phrase.size > tokens.size) continue
            var matches = true
            for (offset in phrase.indices) {
                if (tokens[startIndex + offset].normalized != phrase[offset]) {
                    matches = false
                    break
                }
            }
            if (matches) return phrase
        }
        return null
    }

    private fun isSemanticUse(
        tokens: List<Token>,
        index: Int,
        word: String,
    ): Boolean {
        val next = tokens.getOrNull(index + 1)?.normalized ?: return false
        return when (word) {
            "tipo" -> next == "de"
            "então" -> next == "o" || next == "a"
            "é" -> next in E_SEMANTIC_FOLLOWERS
            else -> false
        }
    }

    companion object {
        const val FILLER_LIST_VERSION = "1.0.0"

        val DEFAULT_MULTIWORD_FILLERS: List<List<String>> =
            listOf(
                listOf("é", "que"),
                listOf("assim", "ó"),
            )

        val DEFAULT_SINGLE_WORD_FILLERS: Set<String> =
            setOf(
                "né",
                "tipo",
                "então",
                "assim",
                "é",
                "ah",
                "hum",
                "ã",
                "sabe",
                "tá",
            )

        private val E_SEMANTIC_FOLLOWERS: Set<String> =
            setOf(
                "importante",
                "necessário",
                "possível",
                "um",
                "uma",
            )
    }
}
