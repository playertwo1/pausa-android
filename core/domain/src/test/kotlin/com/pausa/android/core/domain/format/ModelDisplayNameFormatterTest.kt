package com.pausa.android.core.domain.format

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelDisplayNameFormatterTest {
    @Test
    fun `formatModelDisplayName maps known models and acoustic fallback cleanly`() {
        assertEquals("Voz Compacta (PT-BR)", formatModelDisplayName("whisper-tiny-pt"))
        assertEquals("Voz Equilibrada (PT-BR)", formatModelDisplayName("whisper-base-pt"))
        assertEquals("Voz Detalhada (PT-BR)", formatModelDisplayName("whisper-small-pt"))
        assertEquals("Sem modelo", formatModelDisplayName(null))
        assertEquals("Sem modelo", formatModelDisplayName(""))
        assertEquals("Sem modelo", formatModelDisplayName("   "))
        assertEquals("Modelo local personalizado", formatModelDisplayName("custom-unknown-model"))
    }
}
