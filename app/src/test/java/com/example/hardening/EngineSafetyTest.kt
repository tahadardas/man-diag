package com.example.hardening

import com.example.core.ai.DiagnosticContext
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.diagnostic.RuleBasedDiagnosticProvider
import com.example.core.model.*
import com.example.core.validation.*
import com.example.core.wiring.*
import org.junit.Assert.*
import org.junit.Test

class EngineSafetyTest {
    private fun row(mod: String, code: String, fmi: Int? = null, status: FaultStatus = FaultStatus.ACTIVE, notes: String = "") =
        BatchFaultRow(rowId = "$mod$code${fmi}$status", serial = 1, moduleCode = mod, rawCode = code, fmi = fmi, status = status, notes = notes)

    private fun rule(codes: List<String>, fmis: List<Int> = emptyList(), min: Int = 2, mode: RuleMatchMode = RuleMatchMode.ANY,
                     conf: EvidenceConfidence = EvidenceConfidence.STRONG_EVIDENCE, confirming: List<String> = emptyList(), modules: List<String> = listOf("EDC"),
                     category: String = "FUEL_HP") = DiagnosticRule(
        ruleId = "r_" + codes.joinToString("_"), titleAr = "rule", titleEn = "rule", category = category,
        condition = DiagnosticRuleCondition(requiredModuleCodes = modules, requiredFaultCodes = codes, minMatchingCodes = min, requiredFmis = fmis, matchMode = mode, confirmingMeasurementSpecIds = confirming),
        rootCauseAr = "rc", explanationAr = "ex", primaryCodes = codes, secondaryConsequenceCodes = emptyList(),
        lowCostChecksFirstAr = listOf("cheap"), requiredMeasurementsAr = listOf("m"), confidence = conf, severity = FaultSeverity.HIGH
    )

    private val catalog = listOf(
        fault("EDC", "03776", 1, severity = FaultSeverity.HIGH), fault("EDC", "03779", 10, severity = FaultSeverity.HIGH),
        fault("EDC", "00190", severity = FaultSeverity.LOW), fault("EBS", "01234", severity = FaultSeverity.MEDIUM),
        fault("EDC", "03929", severity = FaultSeverity.MEDIUM)
    )
    private fun engine(rules: List<DiagnosticRule> = emptyList(), specs: List<MeasurementSpec> = emptyList(), cases: List<WorkshopKnowledgeEntry> = emptyList(),
                       diagrams: List<WiringDiagram> = emptyList(), sensors: List<SensorSpec> = emptyList()) =
        RuleBasedDiagnosticProvider({ catalog }, { rules }, { sensors }, { diagrams }, { cases }, { specs })

    @Test fun `stored faults do not trigger current fault rules and are reported as history`() {
        val e = engine(listOf(rule(listOf("03776", "03779"))))
        val r = e.analyze(DiagnosticContext(faults = listOf(row("EDC", "03776", 1, FaultStatus.STORED), row("EDC", "03779", 10, FaultStatus.STORED))))
        assertTrue(r.hypotheses.none { it.matchedRuleId != null })
        assertEquals(2, r.historicalFaultsAr.size)
        assertTrue(r.hypotheses.all { it.category == "HISTORICAL" })
    }

    @Test fun `active faults trigger rule but unknown status caps confidence and codes alone never reach STRONG`() {
        val e = engine(listOf(rule(listOf("03776", "03779"))))
        val active = e.analyze(DiagnosticContext(faults = listOf(row("EDC", "03776", 1), row("EDC", "03779", 10))))
        val h = active.hypotheses.single { it.matchedRuleId != null }
        assertEquals(EvidenceConfidence.SUPPORTED_HYPOTHESIS, h.confidence)
        val unknown = e.analyze(DiagnosticContext(faults = listOf(row("EDC", "03776", 1, FaultStatus.UNKNOWN), row("EDC", "03779", 10, FaultStatus.UNKNOWN))))
        assertEquals(EvidenceConfidence.NEEDS_VERIFICATION, unknown.hypotheses.single { it.matchedRuleId != null }.confidence)
    }

    @Test fun `FMI condition is evaluated against the same fault so another faults FMI cannot satisfy it`() {
        val e = engine(listOf(rule(listOf("03776", "03779"), fmis = listOf(10), min = 2)))
        // 03776 has FMI 1, only 03779 has FMI 10 -> 03776 must NOT count.
        val r = e.analyze(DiagnosticContext(faults = listOf(row("EDC", "03776", 1), row("EDC", "03779", 10))))
        assertTrue(r.hypotheses.none { it.matchedRuleId != null })
        val one = e.analyze(DiagnosticContext(faults = listOf(row("EDC", "03779", 10))))
        assertTrue(one.hypotheses.none { it.matchedRuleId != null }) // only 1 of 2 satisfied
    }

    @Test fun `match all requires every condition`() {
        val e = engine(listOf(rule(listOf("03776", "03779"), mode = RuleMatchMode.ALL)))
        assertTrue(e.analyze(DiagnosticContext(faults = listOf(row("EDC", "03776", 1)))).hypotheses.none { it.matchedRuleId != null })
        assertTrue(e.analyze(DiagnosticContext(faults = listOf(row("EDC", "03776", 1), row("EDC", "03779", 10)))).hypotheses.any { it.matchedRuleId != null })
    }

    @Test fun `negated or free text notes never raise confidence`() {
        val e = engine(listOf(rule(listOf("03776", "03779"))))
        val ctx = DiagnosticContext(
            faults = listOf(row("EDC", "03776", 1), row("EDC", "03779", 10)),
            recordedMeasurements = mapOf("leak" to "لا يوجد تسريب — راجع سليم 120 مفتوح leak 18v")
        )
        assertEquals(EvidenceConfidence.SUPPORTED_HYPOTHESIS, e.analyze(ctx).hypotheses.single { it.matchedRuleId != null }.confidence)
    }

    private val spec = MeasurementSpec("ms_rail", "Rail", "Rail", "Pressure", "Idle", 480.0, 540.0, "bar", "rail", null, emptyList(), emptyList(), listOf("src"), VerificationStatus.VERIFIED_OEM)
    private fun m(value: Double?, outcome: MeasurementOutcome, cond: String? = "idle", id: String = "ms_rail", unit: String? = "bar") =
        DiagnosticMeasurement(id, null, null, value, unit, outcome, cond, 1L, null)

    @Test fun `documented failing structured measurement upgrades to STRONG only with conditions and active faults`() {
        val e = engine(listOf(rule(listOf("03776", "03779"), confirming = listOf("ms_rail"))), listOf(spec))
        val faults = listOf(row("EDC", "03776", 1), row("EDC", "03779", 10))
        fun conf(vararg ms: DiagnosticMeasurement) = e.analyze(DiagnosticContext(faults = faults, structuredMeasurements = ms.toList())).hypotheses.single { it.matchedRuleId != null }.confidence
        assertEquals(EvidenceConfidence.STRONG_EVIDENCE, conf(m(300.0, MeasurementOutcome.FAIL)))
        assertEquals(EvidenceConfidence.SUPPORTED_HYPOTHESIS, conf(m(300.0, MeasurementOutcome.FAIL, cond = null)))
        assertEquals(EvidenceConfidence.SUPPORTED_HYPOTHESIS, conf(m(300.0, MeasurementOutcome.FAIL, unit = "psi")))
        assertEquals(EvidenceConfidence.SUPPORTED_HYPOTHESIS, conf(m(510.0, MeasurementOutcome.FAIL))) // contradicts numeric range -> inconclusive
        assertEquals(EvidenceConfidence.NEEDS_VERIFICATION, conf(m(510.0, MeasurementOutcome.PASS)))
        assertEquals(EvidenceConfidence.SUPPORTED_HYPOTHESIS, conf(m(300.0, MeasurementOutcome.FAIL, id = "ms_unknown")))
    }

    @Test fun `unverified measurement spec never gives strong evidence`() {
        val e = engine(listOf(rule(listOf("03776", "03779"), confirming = listOf("ms_rail"))), listOf(spec.copy(verificationStatus = VerificationStatus.REFERENCE_ONLY)))
        val r = e.analyze(DiagnosticContext(faults = listOf(row("EDC", "03776", 1), row("EDC", "03779", 10)), structuredMeasurements = listOf(m(300.0, MeasurementOutcome.FAIL))))
        assertEquals(EvidenceConfidence.SUPPORTED_HYPOTHESIS, r.hypotheses.single { it.matchedRuleId != null }.confidence)
    }

    @Test fun `safety critical brake fault leads plan even with weaker confidence`() {
        val e = engine()
        val r = e.analyze(DiagnosticContext(faults = listOf(row("EDC", "00190", null), row("EBS", "01234", null, FaultStatus.UNKNOWN))))
        assertEquals("EBS", r.hypotheses.first().category)
        assertEquals(SafetyPriority.CRITICAL_SAFETY, r.hypotheses.first().safetyPriority)
        assertTrue(r.prioritizedActionPlanAr.first().contains("سلامة"))
    }

    @Test fun `same code on another module is not diagnosed`() {
        val e = engine()
        val r = e.analyze(DiagnosticContext(faults = listOf(row("FFR", "03776", 1))))
        assertEquals(0, r.matchedKnownCodesCount); assertEquals(1, r.unknownCodes.size)
    }

    @Test fun `fmi mismatch is not diagnostic and is flagged`() {
        val r = engine().analyze(DiagnosticContext(faults = listOf(row("EDC", "03776", 7))))
        assertTrue(r.hypotheses.isEmpty()); assertTrue(r.safetyAdvisoriesAr.any { it.contains("FMI") })
    }

    @Test fun `workshop case with another engine is excluded and codes only match on same module`() {
        val wk = WorkshopKnowledgeEntry("w1", WorkshopNoteCategory.REPAIR_EXPERIENCE, "t", "TGX", "D2066", "EDC", listOf("03776"), emptyList(), "", "rc", "rep")
        val ctxFaults = listOf(row("EDC", "03776", 1))
        assertEquals(1, engine(cases = listOf(wk)).analyze(DiagnosticContext(engineCode = "D2066", faults = ctxFaults)).similarWorkshopCases.size)
        assertEquals(0, engine(cases = listOf(wk)).analyze(DiagnosticContext(engineCode = "D0836", faults = ctxFaults)).similarWorkshopCases.size)
        assertEquals(0, engine(cases = listOf(wk)).analyze(DiagnosticContext(engineCode = "D2066", faults = listOf(row("FFR", "03776", 1)))).similarWorkshopCases.size)
        assertFalse(engine(cases = listOf(wk)).analyze(DiagnosticContext(engineCode = "D2066", faults = ctxFaults)).similarWorkshopCases.single().confirmedEvidence)
    }

    // ---------------- wiring ----------------
    private fun node(id: String, type: WiringNodeType, entity: String? = null) = WiringNode(id, id, id, id, type, 0f, 0f, entity)
    private fun edge(id: String, a: String, b: String, ap: String?, bp: String?, group: String, st: VerificationStatus = VerificationStatus.VERIFIED_SUPPLIER, refs: List<String> = listOf("S1")) =
        WiringEdge(id, a, b, null, null, "#000", false, "sig", group, ap, bp, st, refs)
    private fun diagram(edges: List<WiringEdge>, nodes: List<WiringNode>, status: VerificationStatus = VerificationStatus.VERIFIED_SUPPLIER, engines: List<String> = emptyList(), refs: List<String> = listOf("S1")) =
        WiringDiagram("d", "d", "d", "c", emptyList(), engines, true, "", nodes, edges, refs, status)
    private val nodes5v = listOf(node("ecu", WiringNodeType.MODULE, "ecu1"), node("sa", WiringNodeType.SENSOR, "sa"), node("sb", WiringNodeType.SENSOR, "sb"))
    private val tracer = WiringGraphTracer()

    @Test fun `verified shared circuit requires same pin, verified edges and real sources`() {
        val good = diagram(listOf(edge("e1", "ecu", "sa", "5V", "1", "SENSOR_5V"), edge("e2", "ecu", "sb", "5V", "1", "SENSOR_5V")), nodes5v)
        assertEquals(SharedCircuitStatus.VERIFIED_SHARED_CIRCUIT, tracer.findSharedCircuit(listOf(good), setOf("sa", "sb"), verifiableSourceIds = setOf("S1"))!!.status)
        // source not verifiable -> reference only
        assertEquals(SharedCircuitStatus.REFERENCE_CIRCUIT_HYPOTHESIS, tracer.findSharedCircuit(listOf(good), setOf("sa", "sb"), verifiableSourceIds = setOf("OTHER"))!!.status)
        // no sources at all
        val noSrc = diagram(good.edges.map { it.copy(sourceRefs = emptyList()) }, nodes5v, refs = emptyList())
        assertEquals(SharedCircuitStatus.REFERENCE_CIRCUIT_HYPOTHESIS, tracer.findSharedCircuit(listOf(noSrc), setOf("sa", "sb"))!!.status)
        assertNull(tracer.findVerifiedSharedCircuit(listOf(noSrc), setOf("sa", "sb")))
    }
    @Test fun `different ecu pins are not one net even with the same circuit group id`() {
        val d = diagram(listOf(edge("e1", "ecu", "sa", "A1", "1", "SENSOR_5V"), edge("e2", "ecu", "sb", "A2", "1", "SENSOR_5V")), nodes5v)
        assertNull(tracer.findSharedCircuit(listOf(d), setOf("sa", "sb")))
        val unknownPins = diagram(listOf(edge("e1", "ecu", "sa", null, null, "SENSOR_5V"), edge("e2", "ecu", "sb", null, null, "SENSOR_5V")), nodes5v)
        assertNull(tracer.findSharedCircuit(listOf(unknownPins), setOf("sa", "sb")))
    }
    @Test fun `reference or conflicting edges never prove a verified circuit`() {
        for (st in listOf(VerificationStatus.REFERENCE_ONLY, VerificationStatus.CONFLICTING, VerificationStatus.VERIFIED_WORKSHOP)) {
            val d = diagram(listOf(edge("e1", "ecu", "sa", "5V", "1", "SENSOR_5V", st), edge("e2", "ecu", "sb", "5V", "1", "SENSOR_5V", st)), nodes5v)
            val f = tracer.findSharedCircuit(listOf(d), setOf("sa", "sb"))
            assertTrue("$st", f == null || f.status == SharedCircuitStatus.REFERENCE_CIRCUIT_HYPOTHESIS)
        }
    }
    @Test fun `vehicle engine context must match and mixed net classes are not merged`() {
        val d = diagram(listOf(edge("e1", "ecu", "sa", "5V", "1", "SENSOR_5V"), edge("e2", "ecu", "sb", "5V", "1", "SENSOR_5V")), nodes5v, engines = listOf("D2066"))
        assertNull(tracer.findSharedCircuit(listOf(d), setOf("sa", "sb"), WiringVehicleContext(engineId = "D0836")))
        assertEquals(SharedCircuitStatus.REFERENCE_CIRCUIT_HYPOTHESIS, tracer.findSharedCircuit(listOf(d), setOf("sa", "sb"), WiringVehicleContext(engineId = null))!!.status)
        val mixed = diagram(listOf(edge("e1", "ecu", "sa", "P", "1", "SENSOR_5V"), edge("e2", "ecu", "sb", "P", "1", "TERM_31_GND")), nodes5v)
        assertNull(tracer.findSharedCircuit(listOf(mixed), setOf("sa", "sb")))
    }
    @Test fun `trace does not pass through an ECU node between unrelated pins`() {
        val d = diagram(listOf(edge("e1", "sa", "ecu", "1", "A1", "S1"), edge("e2", "ecu", "sb", "A2", "1", "S2")), nodes5v)
        val t = tracer.traceFromNode(d, "sa")
        assertTrue("ecu" in t.visitedNodeIds); assertFalse("sb" in t.visitedNodeIds)
    }

    // ---------------- safety gate ----------------
    @Test fun `gate shows reference only until everything is documented and never defaults battery ground`() {
        val partial = PinMeasurementRequest(partNumber = "0281020067", ecuVariantId = "EDC7C32", connectorName = "A", pinNumber = "A01")
        val d = TechnicalSafetyGate.evaluate(partial)
        assertTrue(d is GateDecision.ReferenceOnly); assertTrue((d as GateDecision.ReferenceOnly).missing.contains(GateRequirement.REFERENCE_POINT))
        val full = partial.copy(viewDirection = ConnectorViewType.MATING_FACE, measurementReference = "T31 A03", keyState = KeyState.IGNITION_ON,
            engineState = EngineState.STOPPED, connectorState = ConnectorState.CONNECTED, sourceRefs = listOf("S1"), verificationStatus = VerificationStatus.VERIFIED_SUPPLIER)
        assertTrue(TechnicalSafetyGate.evaluate(full, setOf("S1")) is GateDecision.Allowed)
        assertTrue(TechnicalSafetyGate.evaluate(full, setOf("X")) is GateDecision.ReferenceOnly)
        assertTrue(TechnicalSafetyGate.evaluate(full.copy(verificationStatus = VerificationStatus.CONFLICTING)) is GateDecision.ReferenceOnly)
        assertNull(TechnicalSafetyGate.resolveReferencePoint(PinSpec(id = "p", referencePointAr = null)))
        assertNull(TechnicalSafetyGate.resolveReferencePoint(PinSpec(id = "p", referencePointAr = "  ")))
    }
    @Test fun `gate blocks resistance on energised circuits and voltage injection`() {
        val r = PinMeasurementRequest(mode = MeasurementMode.RESISTANCE, keyState = KeyState.IGNITION_ON)
        assertTrue(TechnicalSafetyGate.evaluate(r) is GateDecision.Blocked)
        assertTrue(TechnicalSafetyGate.evaluate(PinMeasurementRequest(mode = MeasurementMode.CONTINUITY, circuitEnergised = true)) is GateDecision.Blocked)
        assertTrue(TechnicalSafetyGate.evaluate(PinMeasurementRequest(mode = MeasurementMode.EXTERNAL_VOLTAGE_INJECTION)) is GateDecision.Blocked)
    }
    @Test fun `gate rejects procedures that disable brakes or emissions and ecu failure needs full evidence`() {
        assertTrue(TechnicalSafetyGate.containsForbiddenProcedure("قم بتعطيل نظام ABS لتجاوز العطل"))
        assertTrue(TechnicalSafetyGate.containsForbiddenProcedure("bypass the DPF sensor"))
        assertTrue(TechnicalSafetyGate.containsForbiddenProcedure("AdBlue delete"))
        assertFalse(TechnicalSafetyGate.containsForbiddenProcedure("افحص حساس ABS بالأفوميتر"))
        assertFalse(TechnicalSafetyGate.ecuFailureConclusionAllowed(setOf(TechnicalSafetyGate.EcuEvidence.SUPPLY_OK, TechnicalSafetyGate.EcuEvidence.COMMUNICATION_OK)))
        assertTrue(TechnicalSafetyGate.ecuFailureConclusionAllowed(TechnicalSafetyGate.EcuEvidence.values().toSet()))
    }
    @Test fun `pin instructions need documented module connector reference and source`() {
        val ok = PinSpec(id = "p", moduleVariantId = "e", connectorId = "c", pinNumber = "1", referencePointAr = "T31", sourceRefs = listOf("S"), verificationStatus = VerificationStatus.VERIFIED_OEM)
        assertTrue(TechnicalSafetyGate.pinInstructionsApproved(ok))
        assertFalse(TechnicalSafetyGate.pinInstructionsApproved(ok.copy(referencePointAr = null)))
        assertFalse(TechnicalSafetyGate.pinInstructionsApproved(ok.copy(verificationStatus = VerificationStatus.REFERENCE_ONLY)))
        assertFalse(TechnicalSafetyGate.pinInstructionsApproved(ok.copy(sourceRefs = emptyList())))
    }
}
