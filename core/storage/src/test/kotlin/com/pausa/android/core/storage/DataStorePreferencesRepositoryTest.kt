package com.pausa.android.core.storage

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.pausa.android.core.domain.model.RetentionPolicy
import com.pausa.android.core.domain.model.UserPreferences
import com.pausa.android.core.storage.preferences.DataStorePreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStorePreferencesRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `sem gravacao devolve os padroes e depois persiste alteracoes`() =
        runTest {
            val store =
                PreferenceDataStoreFactory.create(
                    scope = backgroundScope,
                    produceFile = { File(tmp.root, "pausa_preferences.preferences_pb") },
                )
            val repo = DataStorePreferencesRepository(store)

            assertEquals(UserPreferences(), repo.observe().first())

            repo.update {
                it.copy(
                    metronomeBpm = 60,
                    retentionPolicy = RetentionPolicy.DAYS_7,
                    activeModelId = "modelo-local",
                    onboardingCompleted = true,
                    micPermissionRequestedOnce = true,
                )
            }
            val saved = repo.observe().first()
            assertEquals(60, saved.metronomeBpm)
            assertEquals(RetentionPolicy.DAYS_7, saved.retentionPolicy)
            assertEquals("modelo-local", saved.activeModelId)
            assertEquals(true, saved.onboardingCompleted)
            assertEquals(true, saved.micPermissionRequestedOnce)

            repo.update { it.copy(activeModelId = null) }
            assertNull(repo.observe().first().activeModelId)
        }
}
