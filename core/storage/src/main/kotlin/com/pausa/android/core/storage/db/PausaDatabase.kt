package com.pausa.android.core.storage.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Banco local do Pausa (SPEC §6.1, ADR-004).
 *
 * `fallbackToDestructiveMigration()` é proibido: uma migração ausente deve falhar de forma
 * visível, nunca apagar dados. Quando o esquema mudar, a versão sobe e a migração é testada.
 */
@Database(
    entities = [
        SessionEntity::class,
        AudioAssetEntity::class,
        CaptureSegmentEntity::class,
        TranscriptRevisionEntity::class,
        WordTokenEntity::class,
        SpeechIntervalEntity::class,
        MetricEntity::class,
        FillerEventEntity::class,
        TrainingGoalEntity::class,
        CoachTipEntity::class,
        ModelManifestEntity::class,
        ConsentGrantEntity::class,
        ExportJobEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class PausaDatabase : RoomDatabase() {
    abstract fun dao(): PausaDao

    companion object {
        const val FILE_NAME = "pausa.db"

        /**
         * Migração unificada v1 -> v2:
         * - Adiciona índices de manutenção e limpeza (`sessions.audioId`, `sessions.status`,
         *   `sessions.retentionUntilUtcMs`, `audio_assets.status`).
         * - Adiciona coluna `wordsEncrypted` em `transcript_revisions` para criptografia em lote
         *   dos tokens de palavra (mantendo fallback de leitura para registros v1 em `word_tokens`).
         */
        val MIGRATION_1_2: Migration =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_sessions_audioId` ON `sessions` (`audioId`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_sessions_status` ON `sessions` (`status`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_sessions_retentionUntilUtcMs` ON `sessions` (`retentionUntilUtcMs`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_audio_assets_status` ON `audio_assets` (`status`)")
                    db.execSQL("ALTER TABLE `transcript_revisions` ADD COLUMN `wordsEncrypted` TEXT DEFAULT NULL")
                }
            }

        fun create(context: Context): PausaDatabase =
            Room
                .databaseBuilder(context.applicationContext, PausaDatabase::class.java, FILE_NAME)
                .addMigrations(MIGRATION_1_2)
                .addCallback(EnableForeignKeys)
                .build()
    }
}

/** SQLite só aplica ON DELETE CASCADE com `PRAGMA foreign_keys` ligado por conexão. */
private object EnableForeignKeys : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        db.execSQL("PRAGMA foreign_keys = ON")
    }
}
