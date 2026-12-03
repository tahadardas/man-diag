package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ManDiagnosticDao {

    // Workshop Trucks
    @Query("SELECT * FROM workshop_trucks ORDER BY createdAtMillis DESC")
    fun observeAllTrucks(): Flow<List<WorkshopTruckEntity>>

    @Query("SELECT * FROM workshop_trucks ORDER BY createdAtMillis DESC")
    suspend fun getAllTrucksOnce(): List<WorkshopTruckEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTruck(truck: WorkshopTruckEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrucks(trucks: List<WorkshopTruckEntity>)

    @Query("DELETE FROM workshop_trucks WHERE id = :id")
    suspend fun deleteTruck(id: String)

    // Diagnostic Sessions
    @Query("SELECT * FROM diagnostic_sessions ORDER BY sessionDateMillis DESC")
    fun observeAllSessions(): Flow<List<DiagnosticSessionEntity>>

    @Query("SELECT * FROM diagnostic_sessions WHERE truckRecordId = :truckId ORDER BY sessionDateMillis DESC")
    fun observeSessionsForTruck(truckId: String): Flow<List<DiagnosticSessionEntity>>

    @Query("SELECT * FROM diagnostic_sessions ORDER BY sessionDateMillis DESC")
    suspend fun getAllSessionsOnce(): List<DiagnosticSessionEntity>

    @Query("SELECT * FROM diagnostic_sessions WHERE isDraft = 1 ORDER BY sessionDateMillis DESC LIMIT 1")
    suspend fun getLatestDraftSession(): DiagnosticSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: DiagnosticSessionEntity)

    @Query("SELECT * FROM diagnostic_sessions WHERE id = :id")
    suspend fun getSession(id: String): DiagnosticSessionEntity?

    @Query("SELECT * FROM diagnostic_sessions WHERE isDraft = 1 AND truckRecordId IS :truckId AND guidedTreeId IS NULL ORDER BY sessionDateMillis DESC LIMIT 1")
    suspend fun getLatestDraftForTruck(truckId: String?): DiagnosticSessionEntity?

    /** Optimistic concurrency: a finished session or a newer revision is never overwritten. */
    @Transaction
    suspend fun saveSessionIfNewer(session: DiagnosticSessionEntity): Boolean {
        val stored = getSession(session.id)
        if (stored != null && (!stored.isDraft || stored.revision >= session.revision)) return false
        upsertSession(session)
        return true
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessions(sessions: List<DiagnosticSessionEntity>)

    @Query("DELETE FROM diagnostic_sessions WHERE id = :id")
    suspend fun deleteSession(id: String)

    // Workshop Knowledge Base (isolated from OEM KB)
    @Query("SELECT * FROM workshop_knowledge ORDER BY createdAtMillis DESC")
    fun observeAllWorkshopNotes(): Flow<List<WorkshopKnowledgeEntity>>

    @Query("SELECT * FROM workshop_knowledge ORDER BY createdAtMillis DESC")
    suspend fun getAllWorkshopNotesOnce(): List<WorkshopKnowledgeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkshopNote(note: WorkshopKnowledgeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWorkshopNotes(notes: List<WorkshopKnowledgeEntity>)

    @Query("DELETE FROM workshop_knowledge WHERE id = :id")
    suspend fun deleteWorkshopNote(id: String)

    // Technical Documents (Imported PDF / CSV / DBC / JSON)
    @Query("SELECT * FROM technical_documents ORDER BY importedAtMillis DESC")
    fun observeAllDocuments(): Flow<List<TechnicalDocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(doc: TechnicalDocumentEntity)

    @Query("SELECT * FROM technical_documents")
    suspend fun getAllDocumentsOnce(): List<TechnicalDocumentEntity>

    @Query("DELETE FROM workshop_trucks")
    suspend fun clearTrucks()

    @Query("DELETE FROM diagnostic_sessions")
    suspend fun clearSessions()

    @Query("DELETE FROM workshop_knowledge")
    suspend fun clearNotes()

    @Query("DELETE FROM technical_documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    // Installed Knowledge Packs
    @Query("SELECT * FROM installed_knowledge_packs ORDER BY installedAtMillis DESC")
    fun observeInstalledPacks(): Flow<List<InstalledPackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPack(pack: InstalledPackEntity)

    @Query("UPDATE installed_knowledge_packs SET isActive = 0")
    suspend fun deactivateAllPacks()

    @Transaction
    suspend fun activatePackAtomically(pack: InstalledPackEntity) {
        deactivateAllPacks()
        upsertPack(pack.copy(isActive = true))
    }

    // FTS4 Index Management
    @Query("DELETE FROM kb_search_fts")
    suspend fun clearSearchIndex()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSearchEntries(entries: List<KbSearchFtsEntity>)

    @Query("SELECT * FROM kb_search_fts WHERE kb_search_fts MATCH :ftsQuery LIMIT :limit")
    suspend fun querySearchFts(ftsQuery: String, limit: Int = 40): List<KbSearchFtsEntity>

    @Transaction
    suspend fun rebuildSearchIndex(entries: List<KbSearchFtsEntity>) {
        clearSearchIndex()
        if (entries.isNotEmpty()) {
            insertSearchEntries(entries)
        }
    }

    // One transaction: either the whole restore is applied or none of it. Local documents are never deleted.
    @Transaction
    suspend fun restoreAtomically(
        clearExisting: Boolean,
        trucks: List<WorkshopTruckEntity>,
        sessions: List<DiagnosticSessionEntity>,
        notes: List<WorkshopKnowledgeEntity>,
        documents: List<TechnicalDocumentEntity>
    ) {
        if (clearExisting) {
            clearTrucks()
            clearSessions()
            clearNotes()
        }
        if (trucks.isNotEmpty()) upsertTrucks(trucks)
        if (sessions.isNotEmpty()) upsertSessions(sessions)
        if (notes.isNotEmpty()) upsertWorkshopNotes(notes)
        documents.forEach { upsertDocument(it) }
    }
}
