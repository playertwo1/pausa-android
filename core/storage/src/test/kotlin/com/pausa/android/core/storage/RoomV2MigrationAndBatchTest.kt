package com.pausa.android.core.storage

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.pausa.android.core.domain.model.AudioAsset
import com.pausa.android.core.domain.model.QualityState
import com.pausa.android.core.domain.model.Session
import com.pausa.android.core.domain.model.SessionMode
import com.pausa.android.core.domain.model.SessionStatus
import com.pausa.android.core.domain.model.TimestampQuality
import com.pausa.android.core.domain.model.TranscriptOrigin
import com.pausa.android.core.domain.model.TranscriptRevision
import com.pausa.android.core.domain.model.Word
import com.pausa.android.core.storage.crypto.InMemoryAesGcmCipher
import com.pausa.android.core.storage.crypto.PayloadCipher
import com.pausa.android.core.storage.db.PausaDatabase
import com.pausa.android.core.storage.file.EncryptedPcmFileStore
import com.pausa.android.core.storage.repository.RoomSessionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomV2MigrationAndBatchTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `v2 commit criptografa palavras em lote unico e observe descriptografa apenas duas vezes`() =
        runBlocking {
            val cipher = CountingCipher(InMemoryAesGcmCipher())
            val db =
                Room
                    .inMemoryDatabaseBuilder(
                        ApplicationProvider.getApplicationContext(),
                        PausaDatabase::class.java,
                    ).allowMainThreadQueries()
                    .build()

            try {
                val audioStore = EncryptedPcmFileStore(File(tmp.root, "audio-v2"), cipher)
                val repo = RoomSessionRepository(db, audioStore, cipher)

                val words =
                    List(500) { i ->
                        Word(
                            text = "palavra_$i",
                            startMs = i * 200L,
                            endMs = i * 200L + 150L,
                            confidence = 0.9f,
                            timestampQuality = TimestampQuality.EXACT,
                        )
                    }
                val transcript =
                    TranscriptRevision(
                        id = "tr-batch",
                        sessionId = "s-batch",
                        revision = 1,
                        origin = TranscriptOrigin.ASR_AUTO,
                        rawText = words.joinToString(" ") { it.text },
                        modelId = "whisper-tiny-pt-q5_1",
                        createdAtUtcMs = 1_766_000_000_000L,
                        words = words,
                    )

                cipher.reset()
                repo.commit(
                    session =
                        Session(
                            id = "s-batch",
                            createdAtUtcMs = 1_766_000_000_000L,
                            mode = SessionMode.FREE_SPEECH,
                            durationActiveMs = 100_000L,
                            speechMs = 80_000L,
                            status = SessionStatus.SAVED,
                            modelId = "whisper-tiny-pt-q5_1",
                            metricsVersion = "1.0.0",
                            qualityState = QualityState.GOOD,
                            revision = 1,
                        ),
                    report = null,
                    transcript = transcript,
                )

                // 1 encrypt para rawText + 1 encrypt para o lote wordsEncrypted
                assertEquals(2, cipher.encryptCalls.get())

                // Nenhum registro deve ser gravado em word_tokens para revisões v2
                db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM word_tokens").use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0, c.getInt(0))
                }

                cipher.reset()
                val detail = repo.observe("s-batch").first()
                assertNotNull(detail)
                assertEquals(500, detail!!.latestTranscript!!.words.size)
                assertEquals(words, detail.latestTranscript!!.words)
                assertEquals(transcript.rawText, detail.latestTranscript!!.rawText)
                assertEquals(2, cipher.decryptCalls.get())
            } finally {
                db.close()
            }
        }

    @Test
    fun `migracao v1 para v2 cria indices, coluna wordsEncrypted e mantem fallback de leitura v1`() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbName = "migration_v1_v2_test.db"
            context.deleteDatabase(dbName)

            val cipher = InMemoryAesGcmCipher()

            fun seal(text: String): String = Base64.getEncoder().encodeToString(cipher.encrypt(text.toByteArray(Charsets.UTF_8)))

            // Cria banco v1 manualmente com uma transcrição e word_tokens legados
            val v1Helper =
                FrameworkSQLiteOpenHelperFactory().create(
                    SupportSQLiteOpenHelper.Configuration
                        .builder(context)
                        .name(dbName)
                        .callback(
                            object : SupportSQLiteOpenHelper.Callback(1) {
                                override fun onCreate(db: SupportSQLiteDatabase) {
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `sessions` (
                                            `id` TEXT NOT NULL, `createdAtUtcMs` INTEGER NOT NULL, `mode` TEXT NOT NULL,
                                            `topic` TEXT, `goalId` TEXT, `durationActiveMs` INTEGER NOT NULL, `speechMs` INTEGER,
                                            `status` TEXT NOT NULL, `inputType` TEXT NOT NULL, `language` TEXT NOT NULL,
                                            `modelId` TEXT, `metricsVersion` TEXT NOT NULL, `qualityState` TEXT NOT NULL,
                                            `audioId` TEXT, `revision` INTEGER NOT NULL, `retentionUntilUtcMs` INTEGER,
                                            `isAcousticOnly` INTEGER NOT NULL, PRIMARY KEY(`id`)
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_sessions_createdAtUtcMs` ON `sessions` (`createdAtUtcMs`)")
                                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_sessions_mode_createdAtUtcMs` ON `sessions` (`mode`, `createdAtUtcMs`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `audio_assets` (
                                            `id` TEXT NOT NULL, `privateRelativePath` TEXT NOT NULL, `codec` TEXT NOT NULL,
                                            `sampleRate` INTEGER NOT NULL, `channels` INTEGER NOT NULL, `numSamples` INTEGER NOT NULL,
                                            `encrypted` INTEGER NOT NULL, `sizeBytes` INTEGER NOT NULL, `sha256` TEXT,
                                            `status` TEXT NOT NULL, PRIMARY KEY(`id`)
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_audio_assets_privateRelativePath` ON `audio_assets` (`privateRelativePath`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `capture_segments` (
                                            `id` TEXT NOT NULL, `sessionId` TEXT NOT NULL, `mediaStartMs` INTEGER NOT NULL,
                                            `mediaEndMs` INTEGER NOT NULL, `elapsedStartMs` INTEGER NOT NULL, `route` TEXT NOT NULL,
                                            `interruptionReason` TEXT, PRIMARY KEY(`id`),
                                            FOREIGN KEY(`sessionId`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_capture_segments_sessionId_mediaStartMs` ON `capture_segments` (`sessionId`, `mediaStartMs`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `transcript_revisions` (
                                            `id` TEXT NOT NULL, `sessionId` TEXT NOT NULL, `revision` INTEGER NOT NULL,
                                            `origin` TEXT NOT NULL, `rawTextEncrypted` TEXT NOT NULL, `modelId` TEXT,
                                            `createdAtUtcMs` INTEGER NOT NULL, PRIMARY KEY(`id`),
                                            FOREIGN KEY(`sessionId`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transcript_revisions_sessionId_revision` ON `transcript_revisions` (`sessionId`, `revision`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `word_tokens` (
                                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `transcriptId` TEXT NOT NULL,
                                            `position` INTEGER NOT NULL, `textEncrypted` TEXT NOT NULL, `startMs` INTEGER,
                                            `endMs` INTEGER, `confidence` REAL, `timestampQuality` TEXT NOT NULL,
                                            FOREIGN KEY(`transcriptId`) REFERENCES `transcript_revisions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_word_tokens_transcriptId_position` ON `word_tokens` (`transcriptId`, `position`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `speech_intervals` (
                                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` TEXT NOT NULL,
                                            `startMs` INTEGER NOT NULL, `endMs` INTEGER NOT NULL, `detectorVersion` TEXT NOT NULL,
                                            FOREIGN KEY(`sessionId`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_speech_intervals_sessionId_startMs` ON `speech_intervals` (`sessionId`, `startMs`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `metrics` (
                                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` TEXT NOT NULL,
                                            `revision` INTEGER NOT NULL, `key` TEXT NOT NULL, `value` REAL, `unit` TEXT NOT NULL,
                                            `coverage` REAL, `state` TEXT NOT NULL, `reason` TEXT, `algorithmVersion` TEXT NOT NULL,
                                            `paramsJson` TEXT NOT NULL,
                                            FOREIGN KEY(`sessionId`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_metrics_sessionId_revision_key` ON `metrics` (`sessionId`, `revision`, `key`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `filler_events` (
                                            `id` TEXT NOT NULL, `sessionId` TEXT NOT NULL, `transcriptId` TEXT NOT NULL,
                                            `tokenStart` INTEGER NOT NULL, `tokenEnd` INTEGER NOT NULL, `startMs` INTEGER,
                                            `endMs` INTEGER, `label` TEXT NOT NULL, `state` TEXT NOT NULL, `source` TEXT NOT NULL,
                                            PRIMARY KEY(`id`),
                                            FOREIGN KEY(`sessionId`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                                            FOREIGN KEY(`transcriptId`) REFERENCES `transcript_revisions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_filler_events_sessionId` ON `filler_events` (`sessionId`)")
                                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_filler_events_transcriptId_tokenStart` ON `filler_events` (`transcriptId`, `tokenStart`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `training_goals` (
                                            `id` TEXT NOT NULL, `mode` TEXT NOT NULL, `metricKey` TEXT NOT NULL,
                                            `targetMin` REAL, `targetMax` REAL, `label` TEXT NOT NULL,
                                            `createdAtUtcMs` INTEGER NOT NULL, `active` INTEGER NOT NULL, PRIMARY KEY(`id`)
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_training_goals_mode_active` ON `training_goals` (`mode`, `active`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `coach_tips` (
                                            `id` TEXT NOT NULL, `sessionId` TEXT NOT NULL, `ruleVersion` TEXT NOT NULL,
                                            `text` TEXT NOT NULL, `exercise` TEXT NOT NULL, `evidenceRefsJson` TEXT NOT NULL,
                                            `createdAtUtcMs` INTEGER NOT NULL, PRIMARY KEY(`id`),
                                            FOREIGN KEY(`sessionId`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_coach_tips_sessionId_createdAtUtcMs` ON `coach_tips` (`sessionId`, `createdAtUtcMs`)")
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `model_manifests` (
                                            `id` TEXT NOT NULL, `version` TEXT NOT NULL, `architecture` TEXT NOT NULL,
                                            `languages` TEXT NOT NULL, `url` TEXT NOT NULL, `sha256` TEXT NOT NULL,
                                            `sizeBytes` INTEGER NOT NULL, `license` TEXT NOT NULL, `runtime` TEXT NOT NULL,
                                            `installState` TEXT NOT NULL, `localPath` TEXT, PRIMARY KEY(`id`, `version`)
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `consent_grants` (
                                            `id` TEXT NOT NULL, `integration` TEXT NOT NULL, `scope` TEXT NOT NULL,
                                            `grantedAtUtcMs` INTEGER NOT NULL, `revokedAtUtcMs` INTEGER, `version` INTEGER NOT NULL,
                                            PRIMARY KEY(`id`)
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL(
                                        """
                                        CREATE TABLE IF NOT EXISTS `export_jobs` (
                                            `id` TEXT NOT NULL, `sessionId` TEXT, `format` TEXT NOT NULL, `status` TEXT NOT NULL,
                                            `createdAtUtcMs` INTEGER NOT NULL, `expiresAtUtcMs` INTEGER, PRIMARY KEY(`id`),
                                            FOREIGN KEY(`sessionId`) REFERENCES `sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                                        )
                                        """.trimIndent(),
                                    )
                                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_export_jobs_sessionId` ON `export_jobs` (`sessionId`)")

                                    db.execSQL(
                                        "INSERT INTO sessions VALUES ('s-v1', 1000, 'FREE_SPEECH', NULL, NULL, 10000, 8000, 'SAVED', 'MICROPHONE', 'pt-BR', 'm1', '1.0', 'GOOD', NULL, 1, NULL, 0)",
                                    )
                                    db.execSQL(
                                        "INSERT INTO transcript_revisions VALUES ('tr-v1', 's-v1', 1, 'ASR_AUTO', ?, 'm1', 1000)",
                                        arrayOf(seal("ola mundo")),
                                    )
                                    db.execSQL(
                                        "INSERT INTO word_tokens (transcriptId, position, textEncrypted, startMs, endMs, confidence, timestampQuality) VALUES ('tr-v1', 0, ?, 0, 500, 0.9, 'EXACT')",
                                        arrayOf(seal("ola")),
                                    )
                                    db.execSQL(
                                        "INSERT INTO word_tokens (transcriptId, position, textEncrypted, startMs, endMs, confidence, timestampQuality) VALUES ('tr-v1', 1, ?, 500, 1000, 0.9, 'EXACT')",
                                        arrayOf(seal("mundo")),
                                    )
                                }

                                override fun onUpgrade(
                                    db: SupportSQLiteDatabase,
                                    oldVersion: Int,
                                    newVersion: Int,
                                ) = Unit
                            },
                        ).build(),
                )
            v1Helper.writableDatabase.close()

            // Abre via Room v2 com MIGRATION_1_2
            val migratedDb =
                Room
                    .databaseBuilder(context, PausaDatabase::class.java, dbName)
                    .addMigrations(PausaDatabase.MIGRATION_1_2)
                    .allowMainThreadQueries()
                    .build()

            try {
                // Verifica índices criados
                val indexNames = mutableSetOf<String>()
                migratedDb.openHelper.readableDatabase
                    .query(
                        "SELECT name FROM sqlite_master WHERE type = 'index'",
                    ).use { c ->
                        while (c.moveToNext()) indexNames += c.getString(0)
                    }
                assertTrue("index_sessions_audioId" in indexNames)
                assertTrue("index_sessions_status" in indexNames)
                assertTrue("index_sessions_retentionUntilUtcMs" in indexNames)
                assertTrue("index_audio_assets_status" in indexNames)

                // Verifica fallback de leitura dos word_tokens legados
                val audioStore = EncryptedPcmFileStore(File(tmp.root, "audio-mig"), cipher)
                val repo = RoomSessionRepository(migratedDb, audioStore, cipher)
                val detail = repo.observe("s-v1").first()
                assertNotNull(detail)
                assertEquals("ola mundo", detail!!.latestTranscript!!.rawText)
                assertEquals(listOf("ola", "mundo"), detail.latestTranscript!!.words.map { it.text })
            } finally {
                migratedDb.close()
                context.deleteDatabase(dbName)
            }
        }

    @Test
    fun `deleteAll e purgeExpiredAudio executam em lote com numero constante de transacoes`() =
        runBlocking {
            val beginTxCount = AtomicInteger(0)
            val cipher = InMemoryAesGcmCipher()
            val directExecutor = Executor { it.run() }
            val db =
                Room
                    .inMemoryDatabaseBuilder(
                        ApplicationProvider.getApplicationContext(),
                        PausaDatabase::class.java,
                    ).allowMainThreadQueries()
                    .setQueryCallback(
                        { sql, _ ->
                            if (sql.trimStart().startsWith("BEGIN", ignoreCase = true)) {
                                beginTxCount.incrementAndGet()
                            }
                        },
                        directExecutor,
                    ).build()

            try {
                val audioDir = File(tmp.root, "audio-batch")
                val audioStore = EncryptedPcmFileStore(audioDir, cipher)
                val repo = RoomSessionRepository(db, audioStore, cipher)

                // Cria 30 sessões com áudio expirado
                repeat(30) { i ->
                    val audioId = "a-$i"
                    val relPath = "$audioId.pcm.enc"
                    audioStore.write(relPath) { sink -> sink.append(ShortArray(160) { 1000 }) }
                    repo.commit(
                        session =
                            Session(
                                id = "s-$i",
                                createdAtUtcMs = 1_000L + i,
                                mode = SessionMode.FREE_SPEECH,
                                durationActiveMs = 10_000L,
                                speechMs = 8_000L,
                                status = SessionStatus.SAVED,
                                metricsVersion = "1.0",
                                qualityState = QualityState.GOOD,
                                audioId = audioId,
                                revision = 1,
                                retentionUntilUtcMs = 2_000L,
                            ),
                        report = null,
                        audioAsset =
                            AudioAsset(
                                id = audioId,
                                privateRelativePath = relPath,
                                codec = "pcm16",
                                sampleRate = 16_000,
                                channels = 1,
                                numSamples = 160L,
                                encrypted = true,
                                sizeBytes = 320L,
                                sha256 = null,
                                status = "READY",
                            ),
                    )
                }

                beginTxCount.set(0)
                val purged = repo.purgeExpiredAudio(nowUtcMs = 5_000L)
                assertEquals(30, purged)
                assertTrue("purgeExpiredAudio deve executar em lote O(1), usou ${beginTxCount.get()}", beginTxCount.get() <= 12)
                assertEquals(0, db.dao().getAllAudioAssets().size)
                assertEquals(30, repo.observeAll().first().size)
                assertNull(
                    repo
                        .observe("s-0")
                        .first()
                        ?.session
                        ?.audioId,
                )

                beginTxCount.set(0)
                repo.deleteAll()
                assertTrue("deleteAll deve executar em lote O(1), usou ${beginTxCount.get()}", beginTxCount.get() <= 12)
                assertEquals(0, repo.observeAll().first().size)
                assertFalse(audioStore.exists("a-0.pcm.enc"))
            } finally {
                db.close()
            }
        }

    private class CountingCipher(
        private val delegate: PayloadCipher,
    ) : PayloadCipher {
        val encryptCalls = AtomicInteger(0)
        val decryptCalls = AtomicInteger(0)

        override fun encrypt(plaintext: ByteArray): ByteArray {
            encryptCalls.incrementAndGet()
            return delegate.encrypt(plaintext)
        }

        override fun decrypt(ciphertext: ByteArray): ByteArray {
            decryptCalls.incrementAndGet()
            return delegate.decrypt(ciphertext)
        }

        fun reset() {
            encryptCalls.set(0)
            decryptCalls.set(0)
        }
    }
}
