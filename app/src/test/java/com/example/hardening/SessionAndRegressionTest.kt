package com.example.hardening

import com.example.core.ai.DiagnosticContext
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.diagnostic.RuleBasedDiagnosticProvider
import com.example.core.model.*
import com.example.core.session.*
import com.example.core.validation.KnowledgeBaseValidator
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class SessionAndRegressionTest {
    private val ids = AtomicInteger()
    private fun coord() = DiagnosticSessionCoordinator(InMemorySessionStore()) { "s${ids.incrementAndGet()}" }
    private fun r(code: String) = BatchFaultRow("r$code", 1, "EDC", code)
    private fun meas() = DiagnosticMeasurement("ms", null, null, 1.0, "bar", MeasurementOutcome.PASS, "c", 1, null)

    @Test fun `draft autosave restore including measurements and notes`() {
        val c = coord(); val d = c.openDraft("T1")
        val ok = c.update(d.sessionId, d.revision) { it.copy(rows = listOf(r("03776")), measurements = listOf(meas()), notes = "n", selectedEcu = "EDC7C32", symptoms = listOf("x")) } as SessionUpdate.Ok
        val restored = c.openDraft("T1")
        assertEquals(d.sessionId, restored.sessionId); assertEquals(ok.snapshot, restored)
        assertEquals(1, restored.measurements.size); assertEquals("n", restored.notes)
    }
    @Test fun `deleting the last code persists an empty table`() {
        val c = coord(); val d = c.openDraft("T1")
        val a = c.update(d.sessionId, 0) { it.copy(rows = listOf(r("1"))) } as SessionUpdate.Ok
        c.update(d.sessionId, a.snapshot.revision) { it.copy(rows = emptyList()) }
        assertTrue(c.openDraft("T1").rows.isEmpty())
    }
    @Test fun `switching truck isolates drafts and truck id is immutable`() {
        val c = coord(); val a = c.openDraft("A"); c.update(a.sessionId, 0) { it.copy(rows = listOf(r("1"))) }
        val b = c.switchTruck("B")
        assertNotEquals(a.sessionId, b.sessionId); assertTrue(b.rows.isEmpty())
        assertEquals(1, c.switchTruck("A").rows.size)
        assertTrue(c.update(a.sessionId, 1) { it.copy(truckId = "B") } is SessionUpdate.Rejected)
    }
    @Test fun `commit freezes the session and the next draft gets a new id`() {
        val c = coord(); val d = c.openDraft("T")
        val committed = c.commit(d.sessionId) as SessionUpdate.Ok
        assertEquals(SessionState.COMMITTED, committed.snapshot.state)
        assertTrue(c.update(d.sessionId, committed.snapshot.revision) { it.copy(notes = "x") } is SessionUpdate.Rejected)
        assertNotEquals(d.sessionId, c.openDraft("T").sessionId)
    }
    @Test fun `stale writers get a conflict and stale analysis tickets expire`() {
        val c = coord(); val d = c.openDraft("T")
        val t = c.ticketFor(d)
        c.update(d.sessionId, 0) { it.copy(notes = "a") }
        assertTrue(c.update(d.sessionId, 0) { it.copy(notes = "b") } is SessionUpdate.Conflict)
        assertFalse(c.isCurrent(t))
    }
    @Test fun `concurrent writers never lose revisions`() {
        val c = coord(); val d = c.openDraft("T"); val pool = Executors.newFixedThreadPool(8)
        val okCount = AtomicInteger()
        repeat(200) { i -> pool.submit {
            while (true) {
                val cur = (c.openDraft("T"))
                val res = c.update(d.sessionId, cur.revision) { it.copy(rows = it.rows + r("$i")) }
                if (res is SessionUpdate.Ok) { okCount.incrementAndGet(); break }
            }
        } }
        pool.shutdown(); assertTrue(pool.awaitTermination(30, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(200, c.openDraft("T").rows.size); assertEquals(200, c.openDraft("T").revision)
    }

    // ---------- real workshop regression (MAN TGS 2009, D2066, EDC7C32 0281020067 / 51.25803-7592) ----------
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val bundle: KnowledgeBaseBundle by lazy {
        val f = listOf(File("app/src/main/assets/knowledge-base/man_kb_bundle.json"), File("src/main/assets/knowledge-base/man_kb_bundle.json")).first { it.exists() }
        json.decodeFromString(f.readText())
    }
    private val report = """
        EDC: 00190 03746 03751 03776 03779 03789 03802 03847 03929 03938
        FFR: 00647 03118 03284 03300
        ZBR: 00111 01087 01088 02987 03201 03502 04006 04400 04523 05600
        HVAC: 03020 03120 03160 03200
        KSM: 03211
    """.trimIndent()

    @Test fun `all 29 workshop codes are accepted batched with their issuing module and none is invented`() {
        val res = FaultCodeParser.parseDetailed(report, bundle.faultCodes, "EDC")
        assertEquals(29, res.rows.size)
        assertEquals(mapOf("EDC" to 10, "FFR" to 4, "ZBR" to 10, "HVAC" to 4, "KSM" to 1), res.rows.groupingBy { it.moduleCode }.eachCount())
        assertEquals(setOf("00190", "05600", "03211"), setOf(res.rows.first().rawCode, res.rows[23].rawCode, res.rows.last().rawCode))
        assertTrue(res.rows.all { it.status == FaultStatus.UNKNOWN })
        // Every row is retained; undocumented ones are flagged unknown with NO fabricated definition.
        res.rows.filter { it.isUnknown }.forEach {
            assertNull(it.matchedFaultId); assertTrue(it.autoDescriptionAr.contains("غير موجود"))
        }
        // The same number on another module must not borrow the wrong definition (03200 on HVAC)
        val hvac03200 = res.rows.first { it.moduleCode == "HVAC" && it.rawCode == "03200" }
        assertTrue(hvac03200.isUnknown)
    }

    @Test fun `fmi supplied by the technician is preserved and never assumed otherwise`() {
        val res = FaultCodeParser.parseDetailed("EDC 03776-04\nEDC 03779", bundle.faultCodes, "EDC").rows
        assertEquals(4, res[0].fmi); assertNull(res[1].fmi)
    }

    @Test fun `high fuel consumption case yields hypotheses and tests not a verdict on injector 6 or the pump`() {
        val rows = FaultCodeParser.parseDetailed("EDC: 03776 03779", bundle.faultCodes, "EDC").rows
        val engine = RuleBasedDiagnosticProvider({ bundle.faultCodes }, { bundle.diagnosticRules }, { bundle.sensors }, { bundle.diagrams }, { emptyList() }, { bundle.measurementSpecs },
            { KnowledgeBaseValidator.verifiableSourceIds(bundle) })
        val ms = listOf(
            DiagnosticMeasurement("rail_target_idle", null, "EDC7C32", 510.0, "bar", MeasurementOutcome.PASS, "idle", 1, null),
            DiagnosticMeasurement("rail_actual_idle", null, "EDC7C32", 516.0, "bar", MeasurementOutcome.PASS, "idle", 2, null),
            DiagnosticMeasurement("cyl6_correction", "injector_6", "EDC7C32", 5.2, "mg/stroke", MeasurementOutcome.INCONCLUSIVE, "idle", 3, null),
            DiagnosticMeasurement("coolant_temp", null, null, 57.44, "C", MeasurementOutcome.INCONCLUSIVE, "idle", 4, null)
        )
        val res = engine.analyze(DiagnosticContext(truckFamily = "TGS", truckGeneration = null, engineCode = "D2066", ecuVariantCode = "EDC7C32", faults = rows,
            symptoms = listOf("ارتفاع صرفية المازوت 50 إلى 80 لتر / 140 كم"), structuredMeasurements = ms))
        assertTrue(res.hypotheses.isNotEmpty())
        assertTrue("no verdict without documented measurements", res.hypotheses.none { it.confidence == EvidenceConfidence.STRONG_EVIDENCE })
        assertTrue(res.hypotheses.none { it.titleAr.contains("البخاخ 6") || it.titleAr.contains("مضخة الضغط العالي") && it.confidence == EvidenceConfidence.STRONG_EVIDENCE })
        assertTrue(res.prioritizedActionPlanAr.isNotEmpty() || res.missingMeasurementsToRequestAr.isNotEmpty())
        assertTrue(res.safetyAdvisoriesAr.any { it.contains("ضغط") })
    }

    @Test fun `provenance sanitiser downgrades forged verified claims and keeps structural validity`() {
        // shipped data is already honest: nothing may claim VERIFIED without a verifiable source
        assertTrue(bundle.faultCodes.none { it.verificationStatus.isSafeForPinMeasurement() })
        assertTrue(bundle.connectors.flatMap { it.pins }.none { it.verificationStatus.isSafeForPinMeasurement() })
        val c0 = bundle.connectors[0]
        val forgedBundle = bundle.copy(
            faultCodes = bundle.faultCodes.map { it.copy(verificationStatus = VerificationStatus.VERIFIED_OEM, sourceRefs = listOf("SRC_MAN_PORTAL")) },
            connectors = listOf(c0.copy(pins = c0.pins.map { it.copy(verificationStatus = VerificationStatus.VERIFIED_SUPPLIER) })) + bundle.connectors.drop(1)
        )
        val s = KnowledgeBaseValidator.sanitizeProvenance(forgedBundle)
        assertTrue(s.bundle.faultCodes.none { it.verificationStatus.isSafeForPinMeasurement() })
        assertTrue(s.bundle.connectors.flatMap { it.pins }.none { it.verificationStatus.isSafeForPinMeasurement() })
        assertTrue(KnowledgeBaseValidator.validateBundle(s.bundle).isValid)
        assertTrue(s.downgrades.size >= bundle.faultCodes.size)
        // a source with document number + page keeps its claim
        val good = SourceReference("SRC_GOOD", "t", null, "81.99596-4772", "2006", "41", "MAN", VerificationStatus.VERIFIED_OEM)
        val b2 = bundle.copy(sources = bundle.sources + good, faultCodes = bundle.faultCodes.map { if (it.id == bundle.faultCodes[0].id) it.copy(sourceRefs = listOf("SRC_GOOD"), verificationStatus = VerificationStatus.VERIFIED_OEM) else it })
        assertEquals(VerificationStatus.VERIFIED_OEM, KnowledgeBaseValidator.sanitizeProvenance(b2).bundle.faultCodes[0].verificationStatus)
    }

    @Test fun `structural validator catches duplicates broken edges and bad tree links`() {
        val dupFault = bundle.copy(faultCodes = bundle.faultCodes + bundle.faultCodes[0])
        assertTrue(KnowledgeBaseValidator.validateBundle(dupFault).issues.any { it.severity == "ERROR" && it.entityType == "FaultCode" })
        val d = bundle.diagrams[0]; val brokenEdge = d.edges[0].copy(toNodeId = "nope")
        assertFalse(KnowledgeBaseValidator.validateBundle(bundle.copy(diagrams = listOf(d.copy(edges = listOf(brokenEdge) + d.edges.drop(1))) + bundle.diagrams.drop(1))).isValid)
        val t = bundle.diagnosticTrees[0].copy(rootNodeId = "missing")
        assertFalse(KnowledgeBaseValidator.validateBundle(bundle.copy(diagnosticTrees = listOf(t) + bundle.diagnosticTrees.drop(1))).isValid)
        val badFmi = bundle.faultCodes[0].let { it.copy(id = "x_bad", key = it.key.copy(code = "99999", fmi = 77)) }
        assertFalse(KnowledgeBaseValidator.validateBundle(bundle.copy(faultCodes = bundle.faultCodes + badFmi)).isValid)
        val c = bundle.connectors[0]; val dupPin = c.pins[0].copy(id = "dup_pin_id")
        assertFalse(KnowledgeBaseValidator.validateBundle(bundle.copy(connectors = listOf(c.copy(pins = c.pins + dupPin)) + bundle.connectors.drop(1))).isValid)
        assertFalse(KnowledgeBaseValidator.validateBundle(bundle.copy(manifest = bundle.manifest.copy(schemaVersion = "7.0"))).isValid)
    }

    @Test fun `same MAN number resolves to a different definition per module (SD812a corrections)`() {
        fun title(mod: String, code: String) = FaultCodeParser.parseDetailed("$mod $code", bundle.faultCodes, "EDC").rows.single().autoDescriptionAr
        assertTrue(title("EDC", "03063").contains("التشغيل اللاحق"))
        assertTrue(title("FFR", "03063").contains("EDC2"))
        assertTrue(title("ECAS", "03063").contains("EEC1"))
        assertTrue(title("ECAS", "03200").contains("صمامات"))
        assertTrue(title("FFR", "03200").contains("ETC1"))
        assertTrue(title("EBS", "03200").contains("المحور الخلفي"))
        assertTrue(title("ZBR2", "03201").contains("الفلتر"))
        assertTrue(title("EBS", "03201").contains("حساس عجلة"))
        assertTrue(title("ECAS", "03201").contains("التعليق"))
        assertTrue(title("FFR", "03201").contains("ETC1"))
        assertTrue(title("EHLA", "03201").contains("صمام"))
        assertTrue(title("OBDU", "03201").contains("الشحن"))
        assertTrue(title("EDC", "03929").contains("Lambda"))
        // ZBR (family) 03201 must not silently borrow another module's text: ZBR2-specific record is a variant of ZBR.
        assertTrue(bundle.faultCodes.filter { it.key.code == "03063" }.map { it.key.moduleVariant }.toSet().size == 3)
        // none of the corrected records claims verification
        assertTrue(bundle.faultCodes.filter { it.key.code in setOf("03063", "03200", "03201", "03929", "03779") }.none { it.verificationStatus.isSafeForPinMeasurement() })
    }
}
