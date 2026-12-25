package com.pausa.android.core.storage.repository

import androidx.room.withTransaction
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.domain.port.GoalRepository
import com.pausa.android.core.storage.db.PausaDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Metas em Room, com no máximo uma ativa por modo (SPEC §6.1, ADR-006).
 * O alvo de uma linha nunca muda, e linhas só somem na exclusão total: sessões antigas seguem apontando para o alvo que valia.
 */
class RoomGoalRepository(
    private val database: PausaDatabase,
) : GoalRepository {
    private val dao = database.dao()

    override fun observeActive(mode: SessionMode): Flow<TrainingGoal?> = dao.observeActiveGoal(mode).map { it?.toDomain() }

    override suspend fun get(id: String): TrainingGoal? = dao.getGoal(id)?.toDomain()

    override suspend fun activate(goal: TrainingGoal) {
        database.withTransaction {
            dao.deactivateGoals(goal.mode)
            val existingId =
                dao.findEquivalentGoalId(
                    mode = goal.mode,
                    metricKey = goal.metricKey,
                    targetMin = goal.targetMin,
                    targetMax = goal.targetMax,
                    label = goal.label,
                )
            if (existingId != null) {
                dao.markGoalActive(existingId)
            } else {
                dao.insertGoal(goal.copy(active = true).toEntity())
            }
        }
    }

    override suspend fun clearActive(mode: SessionMode) = dao.deactivateGoals(mode)

    override suspend fun deleteAll() = dao.deleteAllGoals()
}
