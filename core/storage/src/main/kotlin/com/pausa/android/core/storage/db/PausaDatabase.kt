package com.pausa.android.core.storage.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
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
    version = 1,
    exportSchema = true,
)
abstract class PausaDatabase : RoomDatabase() {
    abstract fun dao(): PausaDao

    companion object {
        const val FILE_NAME = "pausa.db"

        fun create(context: Context): PausaDatabase =
            Room
                .databaseBuilder(context.applicationContext, PausaDatabase::class.java, FILE_NAME)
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
