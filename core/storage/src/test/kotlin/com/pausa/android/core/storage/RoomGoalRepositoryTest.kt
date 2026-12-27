package com.pausa.android.core.storage

import androidx.room.Room
import com.pausa.android.core.domain.model.GoalPreset
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.TrainingGoal
import com.pausa.android.core.storage.db.PausaDatabase
import com.pausa.android.core.storage.repository.RoomGoalRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Regras de meta no SQLite real (ADR-006): uma ativa, alvo imutável e reaproveitamento. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class RoomGoalRepositoryTest {
    private val database =
        Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), PausaDatabase::class.java).build()
    private val repository = RoomGoalRepository(database)

    @After
    fun close() = database.close()

    private fun goal(
        id: String,
        preset: GoalPreset,
        wpmMin: Int = 120,
    ): TrainingGoal = preset.toGoal(id, createdAtUtcMs = 1_000L, wpmMin = wpmMin, wpmMax = 160)

    private suspend fun activeId() = repository.observeActive(SessionMode.FREE_SPEECH).first()?.id

    private fun rows(where: String = "1"): Int =
        database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM training_goals WHERE $where").use {
            it.moveToFirst()
            it.getInt(0)
        }

    @Test
    fun `so uma meta fica ativa e a anterior continua legivel`() =
        runBlocking {
            assertNull(activeId())
            repository.activate(goal("pausa", GoalPreset.PAUSE_BETWEEN_IDEAS))
            repository.activate(goal("ritmo", GoalPreset.PACE_IN_RANGE))

            assertEquals("ritmo", activeId())
            assertEquals(1, rows("active = 1"))
            assertEquals(700.0, repository.get("pausa")!!.targetMin!!, 0.0)
        }

    @Test
    fun `meta equivalente e reativada mesmo com alvo nulo`() =
        runBlocking {
            repository.activate(goal("pausa", GoalPreset.PAUSE_BETWEEN_IDEAS)) // targetMax nulo
            repository.activate(goal("muletas", GoalPreset.FEWER_FILLERS)) // targetMin nulo
            repository.activate(goal("pausa-2", GoalPreset.PAUSE_BETWEEN_IDEAS))
            assertEquals("pausa", activeId())
            repository.activate(goal("muletas-2", GoalPreset.FEWER_FILLERS))
            assertEquals("muletas", activeId())
            assertEquals(2, rows())
        }

    @Test
    fun `alvo diferente cria linha nova sem mudar a antiga`() =
        runBlocking {
            repository.activate(goal("ritmo", GoalPreset.PACE_IN_RANGE))
            repository.activate(goal("ritmo-100", GoalPreset.PACE_IN_RANGE, wpmMin = 100))
            assertEquals("ritmo-100", activeId())
            assertEquals(120.0, repository.get("ritmo")!!.targetMin!!, 0.0)
            assertEquals(2, rows())
        }

    @Test
    fun `retirar a meta guarda a linha e exclusao total apaga tudo`() =
        runBlocking {
            repository.activate(goal("pausa", GoalPreset.PAUSE_BETWEEN_IDEAS))
            repository.clearActive(SessionMode.FREE_SPEECH)
            assertNull(activeId())
            assertEquals(1, rows())

            repository.deleteAll()
            assertNull(repository.get("pausa"))
            assertEquals(0, rows())
        }
}
