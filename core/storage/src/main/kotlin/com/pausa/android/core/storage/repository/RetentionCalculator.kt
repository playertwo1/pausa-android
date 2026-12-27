package com.pausa.android.core.storage.repository

import com.pausa.android.core.domain.model.RetentionPolicy

/**
 * Calcula `Session.retentionUntilUtcMs` a partir da política escolhida (ADR-004).
 *
 * Toda política tem um teto: 24 h para `DELETE_AFTER_REVIEW` (mesmo que o usuário não conclua a
 * revisão) e o período explícito para 24 h / 7 / 30 / 90 dias. Apenas o áudio expira; o histórico
 * de métricas permanece até exclusão pelo usuário.
 */
object RetentionCalculator {
    const val DAY_MS: Long = 86_400_000L

    fun retentionUntilUtcMs(
        policy: RetentionPolicy,
        createdAtUtcMs: Long,
    ): Long {
        val days = policy.days ?: 1
        return createdAtUtcMs + days * DAY_MS
    }
}
