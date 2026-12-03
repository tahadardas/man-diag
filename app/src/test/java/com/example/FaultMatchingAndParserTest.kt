package com.example

import com.example.core.diagnostic.FaultCatalogIndex
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultCodeKey
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultLookupContext
import com.example.core.model.FaultMatchQuality
import com.example.core.model.FaultSeverity
import com.example.core.model.FaultStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun entry(
    module: String,
    code: String,
    fmi: Int? = null,
    variant: String = module,
    system: FaultCodeSystem = FaultCodeSystem.MAN_MANUFACTURER,
    manufacturer: String = "MAN",
    engine: String = "ALL",
    hardware: List<String> = emptyList(),
    title: String = "$module $code"
) = FaultCodeEntry(
    id = "t_${manufacturer}_${module}_${variant}_${code}_${fmi}_${system}_$engine",
    key = FaultCodeKey(manufacturer, "ALL", engine, variant, system, code, fmi),
    issuingModuleCode = module,
    titleAr = title, titleEn = title, descriptionAr = title,
    severity = FaultSeverity.MEDIUM,
    symptomsAr = emptyList(), possibleCausesAr = emptyList(), relatedSensorIds = emptyList(),
    relatedComponentNamesAr = emptyList(), relatedDiagramIds = emptyList(),
    diagnosticStepsAr = listOf("step for $module $code"), expectedValuesAr = emptyList(),
    possibleRepairsAr = emptyList(), postRepairVerificationAr = emptyList(), relatedFaultCodes = emptyList(),
    hardwareApplicability = hardware
)

class FaultMatchingTest {

    private fun lookup(catalog: List<FaultCodeEntry>, code: String, fmi: Int?, ctx: FaultLookupContext) =
        FaultCatalogIndex(catalog).lookup(code, fmi, ctx)

    private fun unit(name: String) = FaultLookupContext(moduleVariantId = name)

    @Test
    fun `same code in different modules resolves per module and is ambiguous without one`() {
        val catalog = listOf(entry("EDC", "03063"), entry("FFR", "03063"), entry("ECAS", "03063"))
        assertEquals("FFR", lookup(catalog, "3063", null, unit("FFR")).exactMatch!!.issuingModuleCode)
        assertEquals("ECAS", lookup(catalog, "03063", null, unit("ECAS")).exactMatch!!.issuingModuleCode)
        val open = lookup(catalog, "03063", null, FaultLookupContext())
        assertEquals(FaultMatchQuality.AMBIGUOUS, open.quality)
        assertNull(open.exactMatch)
        assertEquals(3, open.candidates.size)
    }

    @Test
    fun `different FMI never activates another FMI procedure`() {
        val result = lookup(listOf(entry("FFR", "03000", fmi = 4)), "3000", 9, unit("FFR"))
        assertEquals(FaultMatchQuality.FMI_MISMATCH, result.quality)
        assertNull(result.exactMatch)
        assertFalse(result.diagnosticAllowed)
    }

    @Test
    fun `source without FMI is reported as a generic definition`() {
        val result = lookup(listOf(entry("FFR", "03000")), "3000", 9, unit("FFR"))
        assertEquals(FaultMatchQuality.EXACT_VARIANT_GENERIC_FMI, result.quality)
        assertFalse(result.diagnosticAllowed)
    }

    @Test
    fun `ECU variants and ZBR generations are never mixed`() {
        val catalog = listOf(entry("EDC", "03776", 1, variant = "EDC7C32"))
        assertEquals(FaultMatchQuality.CONTEXT_MISMATCH, lookup(catalog, "3776", 1, unit("EDC17CV42")).quality)
        assertEquals(FaultMatchQuality.CONTEXT_MISMATCH, lookup(catalog, "3776", 1, unit("EDC7C3")).quality)
        assertEquals(FaultMatchQuality.EXACT_VARIANT_AND_FMI, lookup(catalog, "3776", 1, unit("EDC7C32")).quality)
        val zbr = listOf(entry("ZBR", "00111"))
        assertEquals(FaultMatchQuality.CONTEXT_MISMATCH, lookup(zbr, "111", null, unit("ZBR2")).quality)
    }

    @Test
    fun `unknown ECU variant only yields a family reference`() {
        val result = lookup(listOf(entry("EDC", "03776", 1)), "3776", 1, unit("EDC7C32"))
        assertEquals(FaultMatchQuality.FAMILY_REFERENCE_ONLY, result.quality)
    }

    @Test
    fun `manufacturer code system engine and hardware restrict the match`() {
        assertEquals(
            FaultMatchQuality.NOT_FOUND,
            lookup(listOf(entry("FFR", "00091", manufacturer = "SCANIA")), "91", null, unit("FFR")).quality
        )
        val both = listOf(entry("EDC", "00094", 1, system = FaultCodeSystem.SAE_J1939_SPN), entry("EDC", "00094", 1))
        assertEquals(FaultMatchQuality.AMBIGUOUS, lookup(both, "94", 1, unit("EDC")).quality)
        assertEquals(
            FaultCodeSystem.SAE_J1939_SPN,
            lookup(both, "94", 1, unit("EDC").copy(codeSystem = FaultCodeSystem.SAE_J1939_SPN)).exactMatch!!.key.codeSystem
        )
        val engine = listOf(entry("EDC", "03000", engine = "D2066"))
        assertEquals(
            FaultMatchQuality.CONTEXT_MISMATCH,
            lookup(engine, "3000", null, unit("EDC").copy(engineVariantId = "D0836 LFL")).quality
        )
        val hw = listOf(entry("FFR", "03000", hardware = listOf("81.25805-7001")))
        assertEquals(
            FaultMatchQuality.CONTEXT_MISMATCH,
            lookup(hw, "3000", null, unit("FFR").copy(hardwarePartNumber = "81.25805-7999")).quality
        )
    }
}

class FaultParserTest {

    private fun parse(text: String, module: String = "EDC") = FaultCodeParser.parse(text, emptyList(), module)

    private fun summary(text: String) = parse(text).rows.map { "${it.moduleCode} ${it.rawCode}/${it.fmi}" }

    @Test
    fun `accepts every required input format`() {
        assertEquals(listOf("EDC 03776/1"), summary("EDC 03776-01"))
        assertEquals(listOf("EDC 3776/1"), summary("EDC 3776 FMI 1"))
        assertEquals(listOf("EDC7C32 03776/null"), summary("EDC7C32 03776"))
        assertEquals(listOf("FFR 00647/10"), summary("FFR 00647-10"))
        assertEquals(listOf("ZBR2 03201/null"), summary("ZBR2 03201"))
        assertEquals(listOf("EDC 94/1"), summary("SPN 94 FMI 1"))
        assertEquals(listOf("EDC P0087/null"), summary("P0087"))
        assertEquals(listOf("EDC U0100/null"), summary("U0100"))
        assertEquals(listOf("EDC 0X123456/null"), summary("0x123456"))
        assertEquals(listOf("EDC 03776/2"), summary("EDC ٠٣٧٧٦ FMI ٢"))
        assertEquals(FaultCodeSystem.SAE_J1939_SPN, parse("SPN 94 FMI 1").rows.single().codeSystem)
    }

    @Test
    fun `short codes and year-like codes survive with module context`() {
        assertEquals(listOf("32", "84", "91", "94"), parse("32, 84, 91, 94").rows.map { it.rawCode })
        assertEquals(listOf("EDC 2020/null"), summary("EDC 2020"))
        val bare = parse("workshop visit 2024 notes")
        assertTrue(bare.rows.isEmpty())
        assertEquals("2024", bare.needsReview.single().token)
    }

    @Test
    fun `module header applies to the following lines and inline modules split a line`() {
        assertEquals(listOf("FFR 00647/null", "FFR 03118/null", "FFR 03284/null"), summary("FFR:\n00647\n03118, 03284"))
        assertEquals(listOf("EDC 03776/null", "FFR 00647/null"), summary("EDC 03776 FFR 00647"))
    }

    @Test
    fun `status defaults to unknown and negated words are not active`() {
        assertEquals(FaultStatus.UNKNOWN, parse("EDC 03776").rows.single().status)
        assertEquals(FaultStatus.ACTIVE, parse("EDC 03776 Active").rows.single().status)
        assertEquals(FaultStatus.STORED, parse("EDC 03776 inactive").rows.single().status)
        assertEquals(FaultStatus.STORED, parse("EDC 03776 غير نشط").rows.single().status)
    }

    @Test
    fun `measurements and prose are kept for review instead of becoming codes`() {
        val result = parse("EDC 00094 rail 516 bar, coolant 57.44\nsomething unreadable")
        assertEquals(listOf("00094"), result.rows.map { it.rawCode })
        assertEquals(2, result.needsReview.size)
        assertEquals("something unreadable", result.unparsed.single().line)
    }

    @Test
    fun `leading zeros do not hide duplicates`() {
        val rows = parse("EDC 00094\nEDC 94").rows
        assertEquals(listOf("00094", "94"), rows.map { it.rawCode })
        assertTrue(rows[1].isDuplicate)
    }
}
