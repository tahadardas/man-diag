package com.example.core.diagnostic

import com.example.core.model.BatchFaultRow

data class RepairComparison(val cleared: List<BatchFaultRow>, val remaining: List<BatchFaultRow>, val appeared: List<BatchFaultRow>)

object BatchExport {

    private fun key(row: BatchFaultRow) =
        "${row.moduleCode.uppercase()}|${row.codeSystem}|${FaultCatalogIndex.canonicalCode(row.rawCode)}|${row.fmi ?: -1}"

    private fun filled(rows: List<BatchFaultRow>) = rows.filter { it.rawCode.isNotBlank() }

    fun compare(before: List<BatchFaultRow>, after: List<BatchFaultRow>): RepairComparison {
        val old = filled(before).associateBy(::key)
        val new = filled(after).associateBy(::key)
        return RepairComparison(
            cleared = old.filterKeys { it !in new }.values.toList(),
            remaining = new.filterKeys { it in old }.values.toList(),
            appeared = new.filterKeys { it !in old }.values.toList()
        )
    }

    fun text(rows: List<BatchFaultRow>): String = filled(rows).joinToString("\n") {
        "${it.moduleCode} ${it.rawCode}${it.fmi?.let { fmi -> "-$fmi" }.orEmpty()} [${it.status.labelAr()}]"
    }

    fun csv(rows: List<BatchFaultRow>): String {
        fun cell(value: String): String {
            val guarded = if (value.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$value" else value
            return "\"" + guarded.replace("\"", "\"\"") + "\""
        }
        val header = listOf("module", "code", "fmi", "status", "occurrences", "matchQuality", "description", "notes")
        val lines = filled(rows).map {
            listOf(
                it.moduleCode, it.rawCode, it.fmi?.toString().orEmpty(), it.status.name, it.occurrenceCount.toString(),
                it.matchQuality?.name.orEmpty(), it.autoDescriptionAr, it.notes
            ).joinToString(",", transform = ::cell)
        }
        return (listOf(header.joinToString(",")) + lines).joinToString("\r\n", postfix = "\r\n")
    }
}
