package com.example.core.session

import com.example.core.model.BatchFaultRow
import com.example.core.model.DiagnosticSessionRecord
import com.example.core.model.SessionLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

interface SessionStore {
    /** Latest draft for exactly this truck (null = sessions not bound to a truck). */
    suspend fun latestDraft(truckId: String?): DiagnosticSessionRecord?

    /** Writes only if the stored copy is an older draft or absent; returns false otherwise. */
    suspend fun saveIfNewer(record: DiagnosticSessionRecord): Boolean
}

/**
 * Single owner of the working diagnostic session. A session is bound to one truck for life,
 * writes are serialized and revisioned, and a committed session is never reused as a draft.
 */
class DiagnosticSessionCoordinator(
    private val store: SessionStore,
    private val scope: CoroutineScope,
    private val autosaveDelayMillis: Long = 400,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    private val _session = MutableStateFlow(blank(null, ""))
    val session: StateFlow<DiagnosticSessionRecord> = _session.asStateFlow()

    private val persistence = Mutex()
    private val switching = Mutex()
    private var autosave: Job? = null
    private var persistedRevision = 0L

    private fun blank(truckId: String?, label: String) = DiagnosticSessionRecord(
        id = newId(), truckRecordId = truckId, truckLabel = label,
        sessionDateMillis = clock(), faultsBefore = emptyList()
    )

    /** Applies an edit. Identity, truck binding, lifecycle and revision cannot be changed by [change]. */
    fun edit(change: (DiagnosticSessionRecord) -> DiagnosticSessionRecord) {
        _session.update { current ->
            val next = change(current)
            if (next == current) current else next.copy(
                id = current.id,
                truckRecordId = current.truckRecordId,
                lifecycle = SessionLifecycle.DRAFT,
                isDraft = true,
                revision = current.revision + 1,
                sessionDateMillis = clock()
            )
        }
        scheduleAutosave()
    }

    fun setRows(rows: List<BatchFaultRow>) = edit { it.copy(faultsBefore = rows) }

    private fun scheduleAutosave() {
        autosave?.cancel()
        autosave = scope.launch {
            delay(autosaveDelayMillis)
            flush()
        }
    }

    /** Persists the current revision now. An emptied table is persisted too. */
    suspend fun flush(): Boolean = persistence.withLock {
        val snapshot = _session.value
        if (snapshot.revision == 0L || snapshot.revision == persistedRevision) return@withLock true
        store.saveIfNewer(snapshot).also { if (it) persistedRevision = snapshot.revision }
    }

    /** Saves the current session, then resumes the other truck's draft or starts a new one. */
    suspend fun switchTruck(truckId: String?, truckLabel: String) = switching.withLock {
        val current = _session.value
        if (current.revision > 0 && current.truckRecordId == truckId) return@withLock
        autosave?.cancel()
        flush()
        val restored = store.latestDraft(truckId)
        persistence.withLock {
            val next = restored ?: blank(truckId, truckLabel)
            persistedRevision = next.revision
            _session.value = next
        }
    }

    /** Drops the in-memory session and re-reads it, after storage was replaced underneath (restore). */
    suspend fun reload() = switching.withLock {
        autosave?.cancel()
        persistence.withLock {
            val current = _session.value
            val next = store.latestDraft(current.truckRecordId) ?: blank(current.truckRecordId, current.truckLabel)
            persistedRevision = next.revision
            _session.value = next
        }
    }

    /** Finalises the session under its own id and opens a fresh draft with a new id. */
    suspend fun commit(finalise: (DiagnosticSessionRecord) -> DiagnosticSessionRecord): DiagnosticSessionRecord? =
        switching.withLock {
            autosave?.cancel()
            persistence.withLock {
                val current = _session.value
                val committed = finalise(current).copy(
                    id = current.id,
                    truckRecordId = current.truckRecordId,
                    lifecycle = SessionLifecycle.COMMITTED,
                    isDraft = false,
                    revision = current.revision + 1,
                    sessionDateMillis = clock()
                )
                if (!store.saveIfNewer(committed)) return@withLock null
                persistedRevision = 0
                _session.value = blank(current.truckRecordId, current.truckLabel)
                committed
            }
        }

    /** Starts an empty session for the same truck; the previous draft is kept in history. */
    suspend fun startNew() = switching.withLock {
        autosave?.cancel()
        flush()
        persistence.withLock {
            val current = _session.value
            persistedRevision = 0
            // Revision 1 so that the empty draft is written and a restart does not resurrect the previous one.
            _session.value = blank(current.truckRecordId, current.truckLabel).copy(revision = 1)
        }
        flush()
    }

    /** True while [snapshot] still describes the working session; stale analysis results fail this. */
    fun isCurrent(snapshot: DiagnosticSessionRecord): Boolean =
        _session.value.id == snapshot.id && _session.value.revision == snapshot.revision
}
