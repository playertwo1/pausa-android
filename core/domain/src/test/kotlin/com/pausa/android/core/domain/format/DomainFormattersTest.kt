package com.pausa.android.core.domain.format

import com.pausa.android.core.domain.model.ModelInstallState
import com.pausa.android.core.domain.model.SessionMode
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class DomainFormattersTest {
    @Test
    fun `formatDurationMmSs handles zero negative sub-minute exact minute and multi-hour values`() {
        assertEquals("00:00", formatDurationMmSs(0))
        assertEquals("00:00", formatDurationMmSs(-1))
        assertEquals("00:00", formatDurationMmSs(-600))
        assertEquals("00:05", formatDurationMmSs(5))
        assertEquals("00:59", formatDurationMmSs(59))
        assertEquals("01:00", formatDurationMmSs(60))
        assertEquals("03:00", formatDurationMmSs(180))
        assertEquals("05:00", formatDurationMmSs(300))
        assertEquals("60:00", formatDurationMmSs(3_600))
        assertEquals("65:03", formatDurationMmSs(3_903))
        assertEquals("121:05", formatDurationMmSs(7_265))
    }

    @Test
    fun `formatDurationMsMmSs clamps negative values truncates milliseconds and formats multi-hour durations`() {
        assertEquals("00:00", formatDurationMsMmSs(0L))
        assertEquals("00:00", formatDurationMsMmSs(-1L))
        assertEquals("00:00", formatDurationMsMmSs(-500L))
        assertEquals("00:00", formatDurationMsMmSs(-60_000L))
        assertEquals("00:00", formatDurationMsMmSs(999L))
        assertEquals("00:01", formatDurationMsMmSs(1_000L))
        assertEquals("00:05", formatDurationMsMmSs(5_000L))
        assertEquals("00:59", formatDurationMsMmSs(59_999L))
        assertEquals("01:00", formatDurationMsMmSs(60_000L))
        assertEquals("01:42", formatDurationMsMmSs(102_450L))
        assertEquals("02:05", formatDurationMsMmSs(125_000L))
        assertEquals("03:00", formatDurationMsMmSs(180_000L))
        assertEquals("65:03", formatDurationMsMmSs(3_903_000L))
    }

    @Test
    fun `formatModelSize preserves thresholds for unavailable KB MB and PT-BR GB`() {
        assertEquals("Tamanho indisponível", formatModelSize(0L))
        assertEquals("Tamanho indisponível", formatModelSize(-1L))
        assertEquals("Tamanho indisponível", formatModelSize(-500_000L))

        assertEquals("1 KB", formatModelSize(1L))
        assertEquals("1 KB", formatModelSize(499L))
        assertEquals("500 KB", formatModelSize(500_000L))
        assertEquals("512 KB", formatModelSize(512_000L))
        assertEquals("999 KB", formatModelSize(999_499L))
        assertEquals("1000 KB", formatModelSize(999_999L))

        assertEquals("1 MB", formatModelSize(1_000_000L))
        assertEquals("31 MB", formatModelSize(31_000_000L))
        assertEquals("57 MB", formatModelSize(57_000_000L))
        assertEquals("75 MB", formatModelSize(75_000_000L))
        assertEquals("1000 MB", formatModelSize(999_999_999L))

        assertEquals("1,0 GB", formatModelSize(1_000_000_000L))
        assertEquals("1,5 GB", formatModelSize(1_500_000_000L))
        assertEquals("2,4 GB", formatModelSize(2_350_000_000L))
    }

    @Test
    fun `formatModelStateLabel maps every ModelInstallState entry`() {
        val expected =
            mapOf(
                ModelInstallState.NOT_INSTALLED to "Não instalado",
                ModelInstallState.DOWNLOADING to "Baixando…",
                ModelInstallState.VERIFYING to "Verificando integridade…",
                ModelInstallState.INSTALLED to "Instalado",
                ModelInstallState.CORRUPT to "Arquivo corrompido",
                ModelInstallState.FAILED to "Falha na instalação",
            )
        assertEquals(ModelInstallState.entries.size, expected.size)
        for (state in ModelInstallState.entries) {
            assertEquals(expected.getValue(state), formatModelStateLabel(state))
        }
    }

    @Test
    fun `formatModeLabel maps every SessionMode entry`() {
        val expected =
            mapOf(
                SessionMode.FREE_SPEECH to "Fala livre",
            )
        assertEquals(SessionMode.entries.size, expected.size)
        for (mode in SessionMode.entries) {
            assertEquals(expected.getValue(mode), formatModeLabel(mode))
        }
    }

    @Test
    fun `formatters remain deterministic under non-Latin and US default JVM locales`() {
        val originalLocale = Locale.getDefault()
        val alternateLocales =
            listOf(
                Locale.forLanguageTag("ar-EG-u-nu-arab"),
                Locale.forLanguageTag("hi-IN-u-nu-deva"),
                Locale.US,
            )
        try {
            for (locale in alternateLocales) {
                Locale.setDefault(locale)
                assertEquals("Locale $locale: duration sec", "03:05", formatDurationMmSs(185))
                assertEquals("Locale $locale: duration ms", "65:03", formatDurationMsMmSs(3_903_999L))
                assertEquals("Locale $locale: negative ms", "00:00", formatDurationMsMmSs(-42L))
                assertEquals("Locale $locale: GB decimal", "1,5 GB", formatModelSize(1_500_000_000L))
            }
        } finally {
            Locale.setDefault(originalLocale)
        }
    }
}
