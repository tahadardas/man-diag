package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WorkshopTruckEntity::class,
        DiagnosticSessionEntity::class,
        WorkshopKnowledgeEntity::class,
        TechnicalDocumentEntity::class,
        InstalledPackEntity::class,
        KbSearchFtsEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class ManDiagnosticDatabase : RoomDatabase() {
    abstract fun dao(): ManDiagnosticDao

    companion object {
        /** Additive only: every existing truck, session and note is preserved. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE diagnostic_sessions ADD COLUMN lifecycle TEXT NOT NULL DEFAULT 'DRAFT'")
                db.execSQL("ALTER TABLE diagnostic_sessions ADD COLUMN revision INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE diagnostic_sessions ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE diagnostic_sessions ADD COLUMN selectedEcu TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE diagnostic_sessions ADD COLUMN structuredMeasurementsJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("UPDATE diagnostic_sessions SET lifecycle = 'COMMITTED' WHERE isDraft = 0")
            }
        }

        @Volatile
        private var INSTANCE: ManDiagnosticDatabase? = null

        fun getInstance(context: Context): ManDiagnosticDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ManDiagnosticDatabase::class.java,
                    "man_diagnostic_pro.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}
