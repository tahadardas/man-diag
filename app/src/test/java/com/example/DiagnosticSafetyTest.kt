package com.example

import com.example.core.ai.DiagnosticContext
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.diagnostic.RuleBasedDiagnosticProvider
import com.example.core.model.*
import com.example.core.validation.GateContext
import com.example.core.validation.TechnicalSafetyGate
import com.example.core.wiring.CircuitContext
import com.example.core.wiring.SharedCircuitKind
import com.example.core.wiring.WiringGraphTracer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val goodSource = SourceReference(
    sourceId = "S1", sourceTitle = "doc", sourceUrl = "https://example.com/docs/a.pdf",
    documentNumber = "81.0", documentRevision = "6", pageNumber = "305", manufacturer = "MAN",
    verificationStatus = VerificationStatus.VERIFIED_OEM
)

private fun row(module: String, code: String, fmi: Int? = null, status: FaultStatus = FaultStatus.ACTIVE) =
    BatchFaultRow(rowId = "$module$code$fmi$status", serial = 1, moduleCode = module, rawCode = code, fmi = fmi, status = status)

private fun rule(
    condition: DiagnosticRuleCondition,
    confidence: EvidenceConfidence = EvidenceConfidence.STRONG_EVIDENCE,
    specs: List<String> = emptyList()
) = DiagnosticRule(
    ruleId = "R", titleAr = "r", titleEn = "r", category = "FUEL_HP", condition = condition,
    rootCauseAr = "", explanationAr = "", primaryCodes = emptyList(), secondaryConsequenceCodes = emptyList(),
    lowCostChecksFirstAr = listOf("check"), requiredMeasurementsAr = emptyList(), confidence = confidence,
    severity = FaultSeverity.HIGH, supportingSpecIds = specs
)

private fun engine(
    rules: List<DiagnosticRule>,
    catalog: List<FaultCodeEntry> = emptyList(),
    specs: List<MeasurementSpec> = emptyList()
) = RuleBasedDiagnosticProvider(
    { catalog }, { rules }, { emptyList() }, { emptyList() }, { emptyList() },
    sourcesCatalog = { listOf(goodSource) }, specsCatalog = { specs }
)

private fun DiagnosticAnalysisResult.ruleHyp() = hypotheses.firstOrNull { it.matchedRuleId == "R" }

class DiagnosticEngineTest {

    private val twoCodes = DiagnosticRuleCondition(
        requiredModuleCodes = listOf("EDC"), requiredFaultCodes = listOf("3776", "3779"), minMatchingCodes = 2
    )

    @Test
    fun `stored faults do not trigger current fault rules`() {
        val stored = listOf(row("EDC", "03776", status = FaultStatus.STORED), row("EDC", "03779", status = FaultStatus.STORED))
        val result = engine(listOf(rule(twoCodes))).analyze(DiagnosticContext(faults = stored))
        assertNull(result.ruleHyp())
        assertEquals(2, result.storedCount)
    }

    @Test
    fun `a code reported by another module does not satisfy a module condition`() {
        val rows = listOf(row("EDC", "03776"), row("FFR", "03779"))
        assertNull(engine(listOf(rule(twoCodes))).analyze(DiagnosticContext(faults = rows)).ruleHyp())
    }

    @Test
    fun `FMI of one fault never satisfies another fault condition`() {
        val condition = DiagnosticRuleCondition(
            requiredFaults = listOf(
                RequiredFaultCondition(moduleFamily = "EDC", canonicalCode = "3776", acceptedFmis = setOf(1)),
                RequiredFaultCondition(moduleFamily = "EDC", canonicalCode = "3779")
            ),
            matchMode = RuleMatchMode.MATCH_ALL
        )
        val wrong = listOf(row("EDC", "03776", 4), row("EDC", "03779", 1))
        assertNull(engine(listOf(rule(condition))).analyze(DiagnosticContext(faults = wrong)).ruleHyp())
        val right = listOf(row("EDC", "03776", 1), row("EDC", "03779"))
        assertTrue(engine(listOf(rule(condition))).analyze(DiagnosticContext(faults = right)).ruleHyp() != null)
    }

    @Test
    fun `negated notes never raise confidence and only a documented failed measurement does`() {
        val spec = MeasurementSpec(
            id = "M1", titleAr = "t", titleEn = "t", parameter = "Pressure", conditionAr = "idle",
            minExpected = 0.0, maxExpected = 10.0, unit = "bar", referencePointAr = "ref",
            sourceRefs = listOf("S1"), verificationStatus = VerificationStatus.VERIFIED_OEM
        )
        val e = engine(listOf(rule(twoCodes, specs = listOf("M1"))), specs = listOf(spec))
        val faults = listOf(row("EDC", "03776"), row("EDC", "03779"))
        val noted = e.analyze(DiagnosticContext(faults = faults, recordedMeasurements = mapOf("n" to "لا يوجد تسريب 120 18v")))
        assertNotEquals(EvidenceConfidence.STRONG_EVIDENCE, noted.ruleHyp()!!.confidence)

        fun measured(vararg values: Double) = e.analyze(
            DiagnosticContext(faults = faults, measurements = values.map { DiagnosticMeasurement("M1", numericValue = it, unit = "bar") })
        ).ruleHyp()!!.confidence
        assertEquals(EvidenceConfidence.STRONG_EVIDENCE, measured(25.0))
        assertEquals(EvidenceConfidence.NEEDS_VERIFICATION, measured(5.0))
        assertEquals(EvidenceConfidence.NEEDS_VERIFICATION, measured(25.0, 5.0))

        val undocumented = engine(listOf(rule(twoCodes, specs = listOf("M1"))), specs = listOf(spec.copy(sourceRefs = emptyList())))
            .analyze(DiagnosticContext(faults = faults, measurements = listOf(DiagnosticMeasurement("M1", numericValue = 25.0, unit = "bar"))))
        assertNotEquals(EvidenceConfidence.STRONG_EVIDENCE, undocumented.ruleHyp()!!.confidence)
    }

    @Test
    fun `brake faults lead the safety plan even with weaker diagnostic confidence`() {
        val catalog = listOf(entry("EDC", "03000"), entry("EBS", "00789", title = "wheel speed"))
        val result = engine(emptyList(), catalog).analyze(
            DiagnosticContext(faults = listOf(row("EDC", "03000"), row("EBS", "00789", 5)))
        )
        assertTrue(result.safetyPlanAr.first().contains("EBS"))
        assertEquals("EBS", result.hypotheses.first().category)
        assertEquals(result.safetyPlanAr.first(), result.prioritizedActionPlanAr.first())
    }
}

class WorkshopRegressionTest {

    private val workshopReport = """
        EDC: 00190 03746 03751 03776 03779 03789 03802 03847 03929 03938
        FFR: 00647 03118 03284 03300
        ZBR: 00111 01087 01088 02987 03201 03502 04006 04400 04523 05600
        HVAC: 03020 03120 03160 03200
        KSM: 03211
    """.trimIndent()

    @Test
    fun `all workshop codes are kept with their module and nothing is invented`() {
        val parsed = FaultCodeParser.parse(workshopReport, emptyList())
        assertEquals(29, parsed.rows.size)
        assertEquals(
            mapOf("EDC" to 10, "FFR" to 4, "ZBR" to 10, "HVAC" to 4, "KSM" to 1),
            parsed.rows.groupingBy { it.moduleCode }.eachCount()
        )
        assertTrue(parsed.rows.all { it.isUnknown && it.matchedFaultId == null && it.fmi == null && it.status == FaultStatus.UNKNOWN })
        val result = engine(emptyList()).analyze(DiagnosticContext(faults = parsed.rows))
        assertEquals(29, result.unknownCodes.size)
        assertTrue(result.hypotheses.isEmpty())
    }
}

class SafetyGateTest {

    private val unit = ControlUnitVariant(
        id = "ecu_x", code = "EDC7C32", officialNameAr = "", officialNameEn = "", officialNameDe = "", roleAr = "",
        manufacturer = "Bosch", manOemPartNumbers = listOf("51.25803-7592"), supplierPartNumbers = listOf("0281020067"),
        truckLocationAr = "", compatibleTruckGenerations = emptyList(), compatibleEngineIds = emptyList(),
        connectorIds = listOf("c"), protocols = emptyList(), powerSupplyLinesAr = emptyList(), groundLinesAr = emptyList(),
        canLinesAr = emptyList(), connectedSensorIds = emptyList(), connectedActuatorsAr = emptyList(),
        fusesAndRelaysAr = emptyList(), relatedFaultCodes = emptyList(), commonFaultsAr = emptyList(), testSteps = emptyList()
    )
    private val pin = PinSpec(
        id = "p", moduleVariantId = "ecu_x", connectorId = "c", pinNumber = "1", connectorView = ConnectorViewType.MATING_FACE,
        referencePointAr = "sensor ground pin 2", ignitionStateAr = "on", engineStateAr = "off", connectorStateAr = "plugged",
        sourceRefs = listOf("S1"), verificationStatus = VerificationStatus.VERIFIED_OEM
    )
    private val connector = ConnectorSpec(
        id = "c", moduleVariantId = "ecu_x", name = "A", roleAr = "", pinCount = 1, rows = 1, cols = 1,
        lockOrientationAr = "", numberingNoteAr = "", pins = listOf(pin)
    )
    private val ctx = GateContext("ecu_x", "51.25803-7592")

    private fun allowed(p: PinSpec = pin, c: GateContext = ctx, sources: List<SourceReference> = listOf(goodSource)) =
        TechnicalSafetyGate.evaluatePin(p, connector, unit, sources, c).allowed

    @Test
    fun `only a fully documented pin on the confirmed hardware is released`() {
        assertTrue(allowed())
        assertFalse(allowed(c = ctx.copy(hardwarePartNumber = "51.25803-0000")))
        assertFalse(allowed(c = ctx.copy(hardwarePartNumber = null)))
        assertFalse(allowed(c = ctx.copy(ecuVariantId = "ecu_other")))
        assertFalse(allowed(pin.copy(connectorView = null)))
        assertFalse(allowed(pin.copy(referencePointAr = null)))
        assertFalse(allowed(pin.copy(verificationStatus = VerificationStatus.UNVERIFIED)))
        assertFalse(allowed(pin.copy(verificationStatus = VerificationStatus.CONFLICTING)))
        assertFalse(allowed(sources = emptyList()))
        assertFalse(allowed(sources = listOf(goodSource.copy(sourceUrl = "https://www.bosch-mobility.com", pageNumber = "Overview"))))
        assertFalse(TechnicalSafetyGate.evaluateResistanceMeasurement(circuitPowered = true).allowed)
    }
}

class WiringSafetyTest {

    private fun node(id: String, type: WiringNodeType, entity: String? = null) =
        WiringNode(id, id, id, id, type, 0f, 0f, entity)

    private fun edge(id: String, from: String, to: String, toPin: String?, status: VerificationStatus = VerificationStatus.VERIFIED_OEM) =
        WiringEdge(id, from, to, signalTypeAr = "5V", circuitGroupId = "SENSOR_5V", toPinLabel = toPin, verificationStatus = status, sourceRefs = listOf("S1"))

    private fun diagram(edges: List<WiringEdge>) = WiringDiagram(
        id = "d", titleAr = "d", titleEn = "d", categoryAr = "", applicableGenerations = emptyList(),
        applicableEngines = emptyList(), diagramDisclaimerAr = "",
        nodes = listOf(node("ecu", WiringNodeType.MODULE, "ecu_x"), node("a", WiringNodeType.SENSOR, "sa"), node("b", WiringNodeType.SENSOR, "sb")),
        edges = edges
    )

    private fun find(edges: List<WiringEdge>) = WiringGraphTracer().findSharedCircuit(
        listOf(diagram(edges)), setOf("sa", "sb"), CircuitContext(ecuVariantId = "ecu_x"), listOf(goodSource)
    )

    @Test
    fun `sensors share a circuit only through the same ECU pin`() {
        assertEquals(SharedCircuitKind.VERIFIED_SHARED_CIRCUIT, find(listOf(edge("1", "a", "ecu", "A12"), edge("2", "b", "ecu", "A12")))!!.kind)
        assertNull(find(listOf(edge("1", "a", "ecu", "A12"), edge("2", "b", "ecu", "A40"))))
    }

    @Test
    fun `reference or conflicting wires only give a hypothesis`() {
        for (status in listOf(VerificationStatus.REFERENCE_ONLY, VerificationStatus.CONFLICTING, VerificationStatus.VERIFIED_WORKSHOP)) {
            val result = find(listOf(edge("1", "a", "ecu", "A12", status), edge("2", "b", "ecu", "A12")))
            assertEquals(SharedCircuitKind.REFERENCE_CIRCUIT_HYPOTHESIS, result!!.kind)
        }
    }
}
