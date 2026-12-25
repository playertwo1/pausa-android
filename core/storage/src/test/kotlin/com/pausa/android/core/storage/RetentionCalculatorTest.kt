package com.pausa.android.core.storage

import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.storage.repository.RetentionCalculator
import org.junit.Assert.assertEquals
import org.junit.Test

class RetentionCalculatorTest {

    private val created = 1_766_433_600_000L
    private val day = RetentionCalculator.DAY_MS

    @Test
    fun `politicas de dias somam a janela exata`() {
        assertEquals(created + 7 * day, RetentionCalculator.retentionUntilUtcMs(RetentionPolicy.DAYS_7, created))
        assertEquals(created + 30 * day, RetentionCalculator.retentionUntilUtcMs(RetentionPolicy.DAYS_30, created))
        assertEquals(created + 90 * day, RetentionCalculator.retentionUntilUtcMs(RetentionPolicy.DAYS_90, created))
    }

    @Test
    fun `HOURS_24 expira em exatamente 24 horas`() {
        assertEquals(created + day, RetentionCalculator.retentionUntilUtcMs(RetentionPolicy.HOURS_24, created))
    }

    @Test
    fun `DELETE_AFTER_REVIEW tem teto de 24 horas quando a revisao nao conclui`() {
        assertEquals(
            created + day,
            RetentionCalculator.retentionUntilUtcMs(RetentionPolicy.DELETE_AFTER_REVIEW, created),
        )
    }
}
