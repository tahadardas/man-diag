package com.example.hardening

import com.example.core.diagnostic.FaultCodeParser
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultMatchQuality
import com.example.core.model.FaultStatus
import org.junit.Assert.*
import org.junit.Test

class FaultParserTest {
    private val cat = listOf(
        fault("EDC", "03776", fmi = 1), fault("FFR", "00647", fmi = 10), fault("ZBR", "03201"),
        fault("EDC", "00094", system = FaultCodeSystem.SAE_J1939_SPN, fmi = 1)
    )
    private fun parse(t: String) = FaultCodeParser.parseDetailed(t, cat, "EDC")

    @Test fun `supported input formats`() {
        val r = parse("EDC 03776-01\nEDC 3776 FMI 1\nEDC7C32 03776\nFFR 00647-10\nZBR2 03201\nSPN 94 FMI 1\nP0087\nU0100\n0x123456")
        val rows = r.rows
        assertEquals(9, rows.size)
        assertEquals(1, rows[0].fmi); assertEquals("03776", rows[0].rawCode); assertEquals("3776", rows[0].canonicalCode)
        assertEquals(1, rows[1].fmi)
        assertEquals("EDC7C32", rows[2].moduleCode); assertEquals("EDC7C32", rows[2].moduleVariant)
        assertEquals("FFR", rows[3].moduleCode); assertEquals(10, rows[3].fmi)
        assertEquals("ZBR2", rows[4].moduleCode)
        assertEquals("94", rows[5].canonicalCode); assertEquals(FaultCodeSystem.SAE_J1939_SPN, rows[5].codeSystem)
        assertEquals(FaultCodeSystem.OBD_P_CODE, rows[6].codeSystem); assertEquals("P0087", rows[6].rawCode)
        assertEquals("U0100", rows[7].rawCode)
        assertEquals(FaultCodeSystem.HEX_DTC, rows[8].codeSystem)
    }

    @Test fun `short codes with module or SPN prefix are kept`() {
        val rows = parse("EDC 32\nSPN 84\nFFR 91\nSPN 94").rows
        assertEquals(listOf("32", "84", "91", "94"), rows.map { it.rawCode })
    }

    @Test fun `years are not silently dropped when they carry a module or SPN`() {
        val r = parse("EDC 2018\nSPN 2005\nمنذ 2019 تغيير الزيت")
        assertEquals(listOf("2018", "2005"), r.rows.map { it.rawCode })
        assertTrue(r.needsReview.any { it.reason.contains("2019") })
    }

    @Test fun `status defaults to UNKNOWN and is only set by evidence`() {
        val rows = parse("EDC 03776\nEDC 03776 active\nEDC 00094 stored\nFFR 00647 مخزن\nZBR 03201 intermittent\nEDC 03800 active stored").rows
        assertEquals(FaultStatus.UNKNOWN, rows[0].status)
        assertEquals(FaultStatus.ACTIVE, rows[1].status)
        assertEquals(FaultStatus.STORED, rows[2].status)
        assertEquals(FaultStatus.STORED, rows[3].status)
        assertEquals(FaultStatus.INTERMITTENT, rows[4].status)
        assertEquals(FaultStatus.UNKNOWN, rows[5].status)
    }

    @Test fun `module header applies to following lines and per-line modules bind to nearest preceding module`() {
        val rows = parse("FFR:\n00647\n03118\nZBR 03201 EDC 03776").rows
        assertEquals(listOf("FFR", "FFR", "ZBR", "EDC"), rows.map { it.moduleCode })
        assertEquals(listOf("00647", "03118", "03201", "03776"), rows.map { it.rawCode })
    }

    @Test fun `module substring inside words does not create a module`() {
        val rows = parse("SCRATCHED 12345").rows
        assertTrue(rows.all { it.moduleCode == "EDC" })
    }

    @Test fun `arabic digits and separators`() {
        val rows = parse("EDC ٠٣٧٧٦ FMI ١, 03776-1; EDC 03776/1").rows
        assertEquals(3, rows.size)
        assertEquals(listOf(false, true, true), rows.map { it.isDuplicate })
    }

    @Test fun `leading zero variants are duplicates`() {
        val rows = parse("EDC 03776\nEDC 3776\nEDC 003776").rows
        assertEquals(listOf(false, true, true), rows.map { it.isDuplicate })
    }

    @Test fun `ocr confusable letters inside numbers are corrected and flagged`() {
        val rows = parse("EDC O3776").rows
        assertEquals(1, rows.size); assertEquals("03776", rows[0].rawCode); assertTrue(rows[0].notes.contains("OCR"))
    }

    @Test fun `fmi match quality is exposed per row and mismatch keeps component title only`() {
        val rows = parse("EDC 03776 FMI 2\nEDC 03776 FMI 1").rows
        assertEquals(FaultMatchQuality.FMI_MISMATCH, rows[0].matchQuality)
        assertNull(rows[0].matchedFaultId); assertFalse(rows[0].isUnknown)
        assertTrue(rows[0].autoDescriptionAr.contains("FMI"))
        assertEquals(FaultMatchQuality.EXACT_VARIANT_AND_FMI, rows[1].matchQuality)
    }

    @Test fun `unparsed text is retained`() {
        val r = parse("no fault here\nEDC 03776")
        assertEquals(listOf("no fault here"), r.unparsed.map { it.text })
    }

    @Test fun `plain measurement numbers in prose are routed to review not accepted as codes`() {
        val r = parse("Rail pressure 510 bar at idle")
        assertTrue(r.rows.isEmpty()); assertTrue(r.needsReview.isNotEmpty())
    }
}
