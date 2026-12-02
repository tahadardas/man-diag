package com.example.core.session

import com.example.core.model.BatchFaultRow
import com.example.core.model.DiagnosticMeasurement

enum class SessionState { DRAFT, COMMITTED, ARCHIVED }

/** Everything needed to restore a working session after process death. truckId never changes after creation. */
data class DiagnosticSessionSnapshot(
    val sessionId: String,
    val truckId: String,
    val state: SessionState = SessionState.DRAFT,
    val revision: Int = 0,
    val rows: List<BatchFaultRow> = emptyList(),
    val measurements: List<DiagnosticMeasurement> = emptyList(),
    val symptoms: List<String> = emptyList(),
    val notes: String = "",
    val selectedEcu: String? = null,
    val guidedDiagnosisState: String? = null,
    val beforeRepairRows: List<BatchFaultRow> = emptyList(),
    val afterRepairRows: List<BatchFaultRow> = emptyList()
)

interface SessionStore {
    fun load(sessionId: String): DiagnosticSessionSnapshot?
    fun loadLatestDraftForTruck(truckId: String): DiagnosticSessionSnapshot?
    /** Must write only when the stored revision == [expectedRevision]; returns false on a conflict. */
    fun compareAndSave(snapshot: DiagnosticSessionSnapshot, expectedRevision: Int?): Boolean
}

class InMemorySessionStore : SessionStore {
    private val map = LinkedHashMap<String, DiagnosticSessionSnapshot>()
    @Synchronized override fun load(sessionId: String) = map[sessionId]
    @Synchronized override fun loadLatestDraftForTruck(truckId: String) =
        map.values.lastOrNull { it.truckId == truckId && it.state == SessionState.DRAFT }
    @Synchronized override fun compareAndSave(snapshot: DiagnosticSessionSnapshot, expectedRevision: Int?): Boolean {
        val cur = map[snapshot.sessionId]
        if (cur != null && cur.revision != expectedRevision) return false
        if (cur == null && expectedRevision != null) return false
        map[snapshot.sessionId] = snapshot
        return true
    }
}

sealed class SessionUpdate {
    data class Ok(val snapshot: DiagnosticSessionSnapshot) : SessionUpdate()
    data class Conflict(val current: DiagnosticSessionSnapshot) : SessionUpdate()
    data class Rejected(val reasonAr: String) : SessionUpdate()
}

/**
 * Serialised persistence with optimistic concurrency. Rules:
 * - A session is bound to one truck for life; switching truck saves the current draft and opens (or restores) another.
 * - A committed session is immutable and its id is never reused for a new draft.
 * - Every successful write bumps the revision; stale writers get Conflict instead of silently overwriting.
 * - Empty tables are persisted too (deleting the last code is a real change).
 * - Analysis jobs carry a ticket; a result is applied only if the ticket is still current.
 */
class DiagnosticSessionCoordinator(
    private val store: SessionStore,
    private val newId: () -> String
) {
    private val lock = Any()

    fun openDraft(truckId: String): DiagnosticSessionSnapshot = synchronized(lock) {
        store.loadLatestDraftForTruck(truckId) ?: DiagnosticSessionSnapshot(newId(), truckId).also {
            check(store.compareAndSave(it, null)) { "فشل إنشاء المسودة" }
        }
    }

    fun update(sessionId: String, expectedRevision: Int, mutate: (DiagnosticSessionSnapshot) -> DiagnosticSessionSnapshot): SessionUpdate = synchronized(lock) {
        val cur = store.load(sessionId) ?: return SessionUpdate.Rejected("الجلسة غير موجودة")
        if (cur.state != SessionState.DRAFT) return SessionUpdate.Rejected("الجلسة المعتمدة/المؤرشفة للقراءة فقط")
        if (cur.revision != expectedRevision) return SessionUpdate.Conflict(cur)
        val next = mutate(cur)
        if (next.truckId != cur.truckId) return SessionUpdate.Rejected("لا يمكن تغيير الشاحنة داخل جلسة قائمة")
        if (next.sessionId != cur.sessionId) return SessionUpdate.Rejected("لا يمكن تغيير معرّف الجلسة")
        val saved = next.copy(state = SessionState.DRAFT, revision = cur.revision + 1)
        return if (store.compareAndSave(saved, cur.revision)) SessionUpdate.Ok(saved) else SessionUpdate.Conflict(store.load(sessionId)!!)
    }

    /** Explicit commit. The next openDraft for the same truck creates a NEW session id. */
    fun commit(sessionId: String): SessionUpdate = synchronized(lock) {
        val cur = store.load(sessionId) ?: return SessionUpdate.Rejected("الجلسة غير موجودة")
        if (cur.state != SessionState.DRAFT) return SessionUpdate.Rejected("الجلسة معتمدة مسبقاً")
        val saved = cur.copy(state = SessionState.COMMITTED, revision = cur.revision + 1)
        if (store.compareAndSave(saved, cur.revision)) SessionUpdate.Ok(saved) else SessionUpdate.Conflict(store.load(sessionId)!!)
    }

    fun archive(sessionId: String): SessionUpdate = synchronized(lock) {
        val cur = store.load(sessionId) ?: return SessionUpdate.Rejected("الجلسة غير موجودة")
        val saved = cur.copy(state = SessionState.ARCHIVED, revision = cur.revision + 1)
        if (store.compareAndSave(saved, cur.revision)) SessionUpdate.Ok(saved) else SessionUpdate.Conflict(store.load(sessionId)!!)
    }

    /** The current draft is already persisted on every update; switching just opens the other truck's draft. */
    fun switchTruck(newTruckId: String): DiagnosticSessionSnapshot = openDraft(newTruckId)

    /** Analysis tickets: (sessionId, revision). A result computed for an older revision must be discarded. */
    data class AnalysisTicket(val sessionId: String, val revision: Int)
    fun ticketFor(s: DiagnosticSessionSnapshot) = AnalysisTicket(s.sessionId, s.revision)
    fun isCurrent(t: AnalysisTicket): Boolean = synchronized(lock) { store.load(t.sessionId)?.revision == t.revision }
}
