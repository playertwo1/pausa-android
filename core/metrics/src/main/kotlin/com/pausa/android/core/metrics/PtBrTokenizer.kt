package com.pausa.android.core.metrics

import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.Word
import java.text.Normalizer
import java.util.Locale

/**
 * Token produzido pelo [PtBrTokenizer].
 * Preserva o texto original ([raw]) e a forma normalizada ([normalized]) para detecção e contagem.
 */
data class Token(
    val index: Int,
    val raw: String,
    val normalized: String,
    val startMs: Long? = null,
    val endMs: Long? = null,
    val timestampQuality: TimestampQuality = TimestampQuality.NONE,
)

/**
 * Tokenizador Unicode PT-BR (SPEC §5.1):
 * - Normalização NFC ([Normalizer.Form.NFC])
 * - Casefold PT-BR (`pt-BR`)
 * - Remoção controlada de pontuação periférica, preservando acentos, apóstrofos/hífens internos e hesitações
 * - Nunca reescreve formas faladas no texto bruto (ex.: "né" permanece "né").
 */
object PtBrTokenizer {
    private val PT_BR_LOCALE: Locale = Locale.forLanguageTag("pt-BR")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val INTERNAL_PUNCTUATION = setOf('\'', '\u2019', '-')

    fun normalizeToken(text: String): String {
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        val lowered = nfc.lowercase(PT_BR_LOCALE)
        return stripPeripheralPunctuation(lowered)
    }

    fun tokenize(text: String): List<Token> {
        if (text.isBlank()) return emptyList()
        val parts = text.trim().split(WHITESPACE_REGEX)
        val result = ArrayList<Token>(parts.size)
        var index = 0
        for (part in parts) {
            val normalized = normalizeToken(part)
            if (normalized.isNotEmpty()) {
                result.add(
                    Token(
                        index = index++,
                        raw = part,
                        normalized = normalized,
                    ),
                )
            }
        }
        return result
    }

    fun tokenizeWords(words: List<Word>): List<Token> {
        if (words.isEmpty()) return emptyList()
        val result = ArrayList<Token>(words.size)
        var index = 0
        for (word in words) {
            val parts = word.text.trim().split(WHITESPACE_REGEX)
            for (part in parts) {
                val normalized = normalizeToken(part)
                if (normalized.isNotEmpty()) {
                    result.add(
                        Token(
                            index = index++,
                            raw = part,
                            normalized = normalized,
                            startMs = word.startMs,
                            endMs = word.endMs,
                            timestampQuality = word.timestampQuality,
                        ),
                    )
                }
            }
        }
        return result
    }

    private fun stripPeripheralPunctuation(value: String): String {
        var start = 0
        var end = value.length
        while (start < end && !isTokenBoundaryChar(value[start])) {
            start++
        }
        while (end > start && !isTokenBoundaryChar(value[end - 1])) {
            end--
        }
        if (start >= end) return ""
        return buildString(end - start) {
            for (i in start until end) {
                val c = value[i]
                if (c.isLetterOrDigit() || c in INTERNAL_PUNCTUATION) {
                    append(c)
                }
            }
        }
    }

    private fun isTokenBoundaryChar(c: Char): Boolean = c.isLetterOrDigit()
}
