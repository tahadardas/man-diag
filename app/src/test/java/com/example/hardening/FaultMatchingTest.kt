package com.example.hardening

import com.example.core.diagnostic.FaultMatcher
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultLookupContext
import com.example.core.model.FaultMatchQuality
import org.junit.Assert.*
import org.junit.Test

class FaultMatchingTest {
    private val catalog = listOf(
        fault("EDC", "03063", title = "EDC 03063 post-run"),
        fault("FFR", "03063", title = "FFR 03063 EDC2 timeout"),
        fault("ECAS", "03063", title = "ECAS 03063 EEC1"),
        fault("EDC", "03776", fmi = 1, title = "rail low"),
        fault("EDC", "03776", fmi = 0, title = "rail high"),
        fault("EDC", "00032", fmi = null, title = "short spn generic"),
        fault("EDC", "03800", variant = "EDC7C32", title = "7c32 only"),
        fault("EDC", "03800", variant = "EDC17CV42", title = "17cv42 only"),
        fault("EDC", "00094", system = FaultCodeSystem.SAE_J1939_SPN, title = "SAE 94"),
        fault("EDC", "00094", system = FaultCodeSystem.MAN_MANUFACTURER, title = "MAN 94"),
    )
    private fun ctx(mod: String, variant: String? = null, system: FaultCodeSystem? = null) =
        FaultLookupContext(moduleFamilyCode = mod, moduleVariantId = variant, codeSystem = system)

    @Test fun `same code on different modules resolves to the issuing module only`() {
        assertEquals("FFR 03063 EDC2 timeout", FaultMatcher.match(catalog, ctx("FFR"), "03063", null).exactMatch!!.titleAr)
        assertEquals("ECAS 03063 EEC1", FaultMatcher.match(catalog, ctx("ECAS"), "3063", null).exactMatch!!.titleAr)
        assertEquals("EDC 03063 post-run", FaultMatcher.match(catalog, ctx("EDC"), "03063", null).exactMatch!!.titleAr)
    }

    @Test fun `code known only for other modules is a context mismatch not a borrowed definition`() {
        val r = FaultMatcher.match(catalog, ctx("ZBR"), "03063", null)
        assertEquals(FaultMatchQuality.CONTEXT_MISMATCH, r.quality)
        assertNull(r.exactMatch); assertFalse(r.diagnosticAllowed)
    }

    @Test fun `same code with different FMI picks exact FMI and never falls back to another FMI`() {
        assertEquals("rail high", FaultMatcher.match(catalog, ctx("EDC"), "03776", 0).exactMatch!!.titleAr)
        val r = FaultMatcher.match(catalog, ctx("EDC"), "03776", 5)
        assertEquals(FaultMatchQuality.FMI_MISMATCH, r.quality)
        assertNull(r.exactMatch); assertFalse(r.diagnosticAllowed); assertEquals(2, r.candidates.size)
    }

    @Test fun `no FMI with several FMI definitions is ambiguous`() {
        val r = FaultMatcher.match(catalog, ctx("EDC"), "03776", null)
        assertEquals(FaultMatchQuality.AMBIGUOUS, r.quality); assertFalse(r.diagnosticAllowed)
    }

    @Test fun `different ECU variants are never mixed`() {
        assertEquals("7c32 only", FaultMatcher.match(catalog, ctx("EDC", "EDC7C32"), "03800", null).exactMatch!!.titleAr)
        assertEquals("17cv42 only", FaultMatcher.match(catalog, ctx("EDC", "EDC17CV42"), "03800", null).exactMatch!!.titleAr)
        assertEquals(FaultMatchQuality.AMBIGUOUS, FaultMatcher.match(catalog, ctx("EDC"), "03800", null).quality)
        // EDC7C3 must not borrow EDC7C32 or EDC17 definitions
        assertEquals(FaultMatchQuality.CONTEXT_MISMATCH, FaultMatcher.match(catalog, ctx("EDC", "EDC7C3"), "03800", null).let {
            // variant EDC7C3 differs from both specific entries
            it
        }.quality)
    }

    @Test fun `OEM vs SAE with same number stays separate and unspecified is ambiguous`() {
        assertEquals("SAE 94", FaultMatcher.match(catalog, ctx("EDC", system = FaultCodeSystem.SAE_J1939_SPN), "94", null).exactMatch!!.titleAr)
        assertEquals("MAN 94", FaultMatcher.match(catalog, ctx("EDC", system = FaultCodeSystem.MAN_MANUFACTURER), "00094", null).exactMatch!!.titleAr)
        assertEquals(FaultMatchQuality.AMBIGUOUS, FaultMatcher.match(catalog, ctx("EDC"), "94", null).quality)
    }

    @Test fun `leading zeros and short SPNs are normalised`() {
        assertEquals("3776", FaultMatcher.canonicalCode("03776"))
        assertEquals("32", FaultMatcher.canonicalCode("00032"))
        assertEquals("short spn generic", FaultMatcher.match(catalog, ctx("EDC"), "32", null).exactMatch!!.titleAr)
        assertEquals("0", FaultMatcher.canonicalCode("000"))
    }

    @Test fun `unknown code is not found and unknown ECU variant yields family reference`() {
        assertEquals(FaultMatchQuality.NOT_FOUND, FaultMatcher.match(catalog, ctx("EDC"), "99999", null).quality)
        val r = FaultMatcher.match(catalog, ctx("EDC", "EDC7C32"), "00032", null)
        assertEquals(FaultMatchQuality.FAMILY_REFERENCE_ONLY, r.quality)
        assertTrue(r.warnings.isNotEmpty())
    }

    @Test fun `engine generation and software context filter definitions`() {
        val cat = listOf(fault("EDC", "04000", engine = "D2066/D2676", generation = "TGA/TGX/TGS", sw = "ALL"))
        val ok = FaultLookupContext(moduleFamilyCode = "EDC", engineVariantId = "D2066", vehicleGenerationId = "TGS")
        assertTrue(FaultMatcher.match(cat, ok, "04000", null).diagnosticAllowed)
        val bad = ok.copy(engineVariantId = "D0836")
        assertEquals(FaultMatchQuality.CONTEXT_MISMATCH, FaultMatcher.match(cat, bad, "04000", null).quality)
    }

    @Test fun `manufacturer must match`() {
        val r = FaultMatcher.match(catalog, ctx("EDC").copy(manufacturer = "OTHER"), "03776", 1)
        assertEquals(FaultMatchQuality.CONTEXT_MISMATCH, r.quality); assertFalse(r.diagnosticAllowed)
    }
}
