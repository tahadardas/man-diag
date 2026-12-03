package com.example

import com.example.core.diagnostic.BatchExport
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.model.BatchFaultRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchExportTest {

    private fun row(code: String, fmi: Int? = null) = BatchFaultRow(rowId = "$code$fmi", serial = 1, rawCode = code, fmi = fmi)

    @Test
    fun `before and after comparison separates cleared remaining and new faults`() {
        val result = BatchExport.compare(listOf(row("03776", 1), row("03751")), listOf(row("3751"), row("00190")))
        assertEquals(listOf("03776"), result.cleared.map { it.rawCode })
        assertEquals(listOf("3751"), result.remaining.map { it.rawCode })
        assertEquals(listOf("00190"), result.appeared.map { it.rawCode })
    }

    @Test
    fun `csv neutralises spreadsheet formulas and quotes`() {
        val csv = BatchExport.csv(listOf(row("03776").copy(notes = "=HYPERLINK(\"x\")")))
        assertTrue(csv.contains("\"'=HYPERLINK(\"\"x\"\")\""))
    }

    @Test
    fun `two hundred codes parse with stable unique keys`() {
        val rows = FaultCodeParser.parse((1..200).joinToString("\n") { "EDC %05d".format(it + 3000) }, emptyList()).rows
        assertEquals(200, rows.size)
        assertEquals(200, rows.map { it.rowId }.toSet().size)
    }
}
