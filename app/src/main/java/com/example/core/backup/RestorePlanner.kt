package com.example.core.backup

import com.example.core.model.DiagnosticSessionRecord
import com.example.core.model.FullBackupArchive
import com.example.core.model.WorkshopKnowledgeEntry
import com.example.core.model.WorkshopTruckRecord

enum class RestoreMode { MERGE, REPLACE, SELECTED_TRUCK }

data class RestoreConflict(val entityType: String, val id: String, val label: String)

data class RestorePlan(
    val mode: RestoreMode,
    val trucks: List<WorkshopTruckRecord>,
    val sessions: List<DiagnosticSessionRecord>,
    val notes: List<WorkshopKnowledgeEntry>,
    /** Local records that differ from the backup. Merge keeps the local copy. */
    val conflicts: List<RestoreConflict>,
    val clearExisting: Boolean
) {
    fun summaryAr(): String =
        "سيُكتب: ${trucks.size} شاحنة، ${sessions.size} جلسة، ${notes.size} ملاحظة. تعارضات: ${conflicts.size}" +
            if (clearExisting) " — سيتم استبدال جميع البيانات الحالية." else " — تُحفظ النسخة المحلية عند التعارض."
}

object RestorePlanner {

    fun plan(local: FullBackupArchive, backup: FullBackupArchive, mode: RestoreMode, truckId: String? = null): RestorePlan {
        require(mode != RestoreMode.SELECTED_TRUCK || backup.trucks.any { it.id == truckId }) { "الشاحنة المحددة غير موجودة في النسخة." }
        val inTrucks = if (mode == RestoreMode.SELECTED_TRUCK) backup.trucks.filter { it.id == truckId } else backup.trucks
        val inSessions = if (mode == RestoreMode.SELECTED_TRUCK) backup.sessions.filter { it.truckRecordId == truckId } else backup.sessions
        val inNotes = if (mode == RestoreMode.SELECTED_TRUCK) emptyList() else backup.workshopNotes
        val conflicts = mutableListOf<RestoreConflict>()

        fun <T> select(type: String, mine: List<T>, theirs: List<T>, id: (T) -> String, label: (T) -> String): List<T> {
            val current = mine.associateBy(id)
            val unique = theirs.associateBy(id).values.toList()
            unique.forEach { item ->
                val existing = current[id(item)]
                if (existing != null && existing != item) conflicts.add(RestoreConflict(type, id(item), label(item)))
            }
            return if (mode == RestoreMode.REPLACE) unique else unique.filter { id(it) !in current }
        }

        return RestorePlan(
            mode = mode,
            trucks = select("شاحنة", local.trucks, inTrucks, { it.id }, { it.plateNumber }),
            sessions = select("جلسة", local.sessions, inSessions, { it.id }, { it.truckLabel }),
            notes = select("ملاحظة", local.workshopNotes, inNotes, { it.id }, { it.title }),
            conflicts = conflicts,
            clearExisting = mode == RestoreMode.REPLACE
        )
    }
}
