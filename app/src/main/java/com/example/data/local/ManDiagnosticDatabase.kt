package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WorkshopTruckEntity::class,
        DiagnosticSessionEntity::class,
        WorkshopKnowledgeEntity::class,
        TechnicalDocumentEntity::class,
        InstalledPackEntity::class,
        KbSearchFtsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ManDiagnosticDatabase : RoomDatabase() {
    abstract fun dao(): ManDiagnosticDao

    companion object {
        @Volatile
        private var INSTANCE: ManDiagnosticDatabase? = null

        fun getInstance(context: Context): ManDiagnosticDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ManDiagnosticDatabase::class.java,
                    "man_diagnostic_pro.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
