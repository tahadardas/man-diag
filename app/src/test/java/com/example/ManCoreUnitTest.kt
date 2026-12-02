package com.example

import com.example.core.ai.DiagnosticContext
import com.example.core.common.TextNormalizer
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.diagnostic.MultimeterCalculators
import com.example.core.diagnostic.RuleBasedDiagnosticProvider
import com.example.core.model.CalibrationPoint
import com.example.core.model.ConnectorSpec
import com.example.core.model.ConnectorViewType
import com.example.core.model.DiagnosticRule
import com.example.core.model.DiagnosticRuleCondition
import com.example.core.model.EvidenceConfidence
import com.example.core.model.FaultSeverity
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.PinSpec
import com.example.core.model.VerificationStatus
import com.example.core.model.WorkshopKnowledgeEntry
import com.example.core.model.WorkshopNoteCategory
import com.example.core.search.GlobalSearchEngine
import com.example.core.validation.KnowledgeBaseValidator
import com.example.core.wiring.WiringGraphTracer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * Pure JVM JUnit 4 test suite verifying the KMP-ready pure Kotlin core:
 * KnowledgeBaseValidator, FaultCodeParser, RuleBasedDiagnosticProvider,
 * GlobalSearchEngine, WiringGraphTracer, ConnectorViewType mirroring, and MultimeterCalculators.
 */
class ManCoreUnitTest {

    private lateinit var bundle: KnowledgeBaseBundle

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Before
    fun setUp() {
        val candidates = listOf(
            File("src/main/assets/knowledge-base/man_kb_bundle.json"),
            File("app/src/main/assets/knowledge-base/man_kb_bundle.json")
        )
        val bundleFile = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate man_kb_bundle.json in ${candidates.map { it.absolutePath }}")
        bundle = json.decodeFromString<KnowledgeBaseBundle>(bundleFile.readText(Charsets.UTF_8))
    }

    @Test
    fun `bundled knowledge base passes integrity validation and meets coverage targets`() {
        val report = KnowledgeBaseValidator.validateBundle(bundle)
        assertTrue("Bundle must pass validation without errors: ${report.issues}", report.isValid)
        assertTrue(report.coverage.trucksCount >= 10)
        assertTrue(report.coverage.enginesCount >= 12)
        assertTrue(report.coverage.controlUnitsCount >= 12)
        assertTrue("Expected >= 45 sensors, got ${report.coverage.sensorsCount}", report.coverage.sensorsCount >= 45)
        assertTrue("Expected >= 13 connectors, got ${report.coverage.connectorsCount}", report.coverage.connectorsCount >= 13)
        val totalPins = bundle.connectors.sumOf { it.pins.size }
        assertTrue("Expected >= 110 pins, got $totalPins", totalPins >= 110)
        assertTrue(report.coverage.faultCodesCount >= 20)
        assertTrue(report.coverage.symptomsCount >= 25)
        assertTrue("Expected >= 9 diagrams, got ${report.coverage.diagramsCount}", report.coverage.diagramsCount >= 9)

        // Every sensor must have an interactive studio image assetId and pin definitions
        bundle.sensors.forEach { sensor ->
            assertNotNull("Sensor ${sensor.id} must have assetId", sensor.assetId)
            assertTrue("Sensor ${sensor.id} must have interactive pins", sensor.pins.isNotEmpty())
        }

        // Core MAN ECUs (EDC7C32, EDC17CV42, FFR, PTM, ZBR2, EBS5, ECAS, TCU, SCR) must expose interactive connectors
        val requiredEcusWithPinouts = listOf(
            "ecu_edc7c32", "ecu_edc17cv42", "ecu_ffr", "ecu_ptm",
            "ecu_zbr2", "ecu_ebs5", "ecu_ecas", "ecu_tcu", "ecu_scr"
        )
        requiredEcusWithPinouts.forEach { ecuId ->
            val ecuConnectors = bundle.connectors.filter { it.moduleVariantId == ecuId }
            assertTrue("ECU $ecuId must have at least one interactive connector", ecuConnectors.isNotEmpty())
            assertTrue("ECU $ecuId connectors must have mapped pins", ecuConnectors.sumOf { it.pins.size } >= 6)
        }
    }

    @Test
    fun `validator rejects pinout mismatch with wrong ECU variant and executable script rules`() {
        val badConnector = ConnectorSpec(
            id = "conn_mismatch",
            moduleVariantId = "non_existent_ecu",
            name = "Invalid Plug",
            roleAr = "اختبار",
            pinCount = 2,
            rows = 1,
            cols = 2,
            lockOrientationAr = "أعلى",
            numberingNoteAr = "1..2",
            pins = listOf(PinSpec(id = "p_bad", moduleVariantId = "other_ecu", pinNumber = "1"))
        )
        val badRule = DiagnosticRule(
            ruleId = "rule_unsafe",
            titleAr = "غير آمن",
            titleEn = "Unsafe",
            category = "POWER",
            condition = DiagnosticRuleCondition(),
            rootCauseAr = "eval(malicious)",
            explanationAr = "Runtime.getRuntime().exec('sh')",
            primaryCodes = emptyList(),
            secondaryConsequenceCodes = emptyList(),
            lowCostChecksFirstAr = emptyList(),
            requiredMeasurementsAr = emptyList(),
            confidence = EvidenceConfidence.INSUFFICIENT_INFO,
            severity = FaultSeverity.LOW
        )
        val corrupted = bundle.copy(
            connectors = bundle.connectors + badConnector,
            diagnosticRules = bundle.diagnosticRules + badRule
        )
        val report = KnowledgeBaseValidator.validateBundle(corrupted)
        assertFalse(report.isValid)
        assertTrue(report.issues.any { it.entityType == "Connector" && it.severity == "ERROR" })
        assertTrue(report.issues.any { it.entityType == "DiagnosticRule" && it.severity == "ERROR" })
    }

    @Test
    fun `validator blocks Zip Slip path traversal and executable file extensions`() {
        assertFalse(KnowledgeBaseValidator.isSafeArchiveEntryPath("../evil.json"))
        assertFalse(KnowledgeBaseValidator.isSafeArchiveEntryPath("/etc/passwd"))
        assertFalse(KnowledgeBaseValidator.isSafeArchiveEntryPath("payload/classes.dex"))
        assertFalse(KnowledgeBaseValidator.isSafeArchiveEntryPath("lib/hack.jar"))
        assertTrue(KnowledgeBaseValidator.isSafeArchiveEntryPath("knowledge-base/man_kb_bundle.json"))
    }

    @Test
    fun `FaultCodeParser normalizes Arabic digits preserves leading zeros and parses 100 codes under 1000ms`() {
        assertEquals("03776", TextNormalizer.normalizeFaultCodePreserveLeadingZeros("٠٣٧٧٦"))
        val sampleLines = buildString {
            appendLine("EDC ٠٣٧٧٦ FMI 2")
            appendLine("EDC 00094-01")
            appendLine("EDC 99999")
            repeat(97) { idx ->
                appendLine("EDC ${String.format("%05d", 100 + idx)} FMI 3")
            }
        }
        val t0 = System.nanoTime()
        val parsed = FaultCodeParser.parseTextToBatchRows(sampleLines, bundle.faultCodes, "EDC")
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L

        assertEquals(100, parsed.size)
        assertEquals("03776", parsed[0].rawCode)
        assertEquals(2, parsed[0].fmi)
        assertFalse(parsed[0].isUnknown)
        assertEquals("99999", parsed[2].rawCode)
        assertTrue("Unknown code 99999 must be preserved and flagged", parsed[2].isUnknown)
        assertTrue("Bulk 100-code parse took ${elapsedMs}ms (limit < 1000ms)", elapsedMs < 1000L)
    }

    @Test
    fun `RuleBasedDiagnosticProvider correlates HP fuel faults respects unknown codes and integrates workshop CBR`() {
        val workshopCases = listOf(
            WorkshopKnowledgeEntry(
                id = "wk_1",
                category = WorkshopNoteCategory.REPAIR_EXPERIENCE,
                title = "تلف صمام DBV يسبب 03776 و 03779",
                truckFamily = "TGX",
                engineCode = "D2066",
                moduleCode = "EDC",
                faultCodes = listOf("03776", "03779"),
                symptoms = listOf("تأخير تشغيل"),
                fieldMeasurements = "راجع DBV مفتوح على السلانسيه",
                rootCauseFound = "صمام تحديد الضغط DBV مسرّب",
                repairApplied = "استبدال صمام DBV أصلي Bosch",
                verificationStatus = VerificationStatus.VERIFIED_WORKSHOP
            )
        )
        val engine = RuleBasedDiagnosticProvider(
            faultCatalog = { bundle.faultCodes },
            rulesCatalog = { bundle.diagnosticRules },
            sensorsCatalog = { bundle.sensors },
            diagramsCatalog = { bundle.diagrams },
            workshopCasesCatalog = { workshopCases }
        )

        val rows = FaultCodeParser.parseTextToBatchRows(
            "EDC 00094\nEDC 03776\nEDC 03779\nEBS 88888",
            bundle.faultCodes,
            "EDC"
        )
        val result = engine.analyze(
            DiagnosticContext(
                truckFamily = "MAN TGX 18.440",
                engineCode = "D2066",
                ecuVariantCode = "EDC7C32",
                faults = rows
            )
        )

        assertEquals(4, result.totalCodesAnalyzed)
        assertEquals(1, result.unknownCodes.size)
        assertEquals("88888", result.unknownCodes.first().rawCode)
        assertTrue("Must produce deterministic hypotheses", result.hypotheses.isNotEmpty())
        assertTrue("Must match CBR workshop case for 03776+03779", result.similarWorkshopCases.isNotEmpty())
        assertTrue("Action plan must prioritize low-cost checks first", result.prioritizedActionPlanAr.isNotEmpty())
    }

    @Test
    fun `GlobalSearchEngine ranks exact matches first and suggests ZBR for ZPR without silent substitution`() {
        val search = GlobalSearchEngine({ bundle }, { emptyList() })

        val zprResp = search.searchDetailed("ZPR")
        assertNotNull("Typing ZPR must trigger polite ZBR suggestion", zprResp.aliasSuggestionAr)
        assertTrue(zprResp.aliasSuggestionAr!!.contains("ZBR"))
        assertFalse(zprResp.results.any { it.isExactMatch && it.titleAr.contains("ZBR") })

        val exactResp = search.searchDetailed("03776")
        assertTrue(exactResp.results.isNotEmpty())
        assertTrue("First result for 03776 must be exact match", exactResp.results.first().isExactMatch)
        assertTrue("Search must run fast (< 300ms), was ${exactResp.executionTimeMs}ms", exactResp.executionTimeMs < 300L)
    }

    @Test
    fun `ConnectorViewType mirroring and WiringGraphTracer trace circuits accurately`() {
        assertTrue(ConnectorViewType.WIRE_SIDE.isMirroredRelativeTo(ConnectorViewType.MATING_FACE))
        assertFalse(ConnectorViewType.ECU_SOCKET.isMirroredRelativeTo(ConnectorViewType.MATING_FACE))

        val tracer = WiringGraphTracer()
        val firstDiagram = bundle.diagrams.first()
        val firstNode = firstDiagram.nodes.first()
        val trace = tracer.traceFromNode(firstDiagram, firstNode.id)
        assertTrue(trace.visitedNodeIds.contains(firstNode.id))
        assertTrue(trace.summaryStepsAr.isNotEmpty())
    }

    @Test
    fun `MultimeterCalculators compute exact deterministic engineering values`() {
        val ohm = MultimeterCalculators.calculateOhmsLaw(24.0, null, 60.0)!!
        assertEquals(0.4, ohm.currentA, 0.001)
        assertEquals(9.6, ohm.powerWatt, 0.001)

        val vdPass = MultimeterCalculators.calculateVoltageDrop(24.5, 24.2, isGroundCircuit = false)!!
        assertTrue(vdPass.isAcceptable)

        val vdFail = MultimeterCalculators.calculateVoltageDrop(24.5, 22.0, isGroundCircuit = false)!!
        assertFalse(vdFail.isAcceptable)

        val freq = MultimeterCalculators.calculateFrequency(200.0, null, 50.0)!!
        assertEquals(5.0, freq.periodMs, 0.001)
        assertEquals(2.5, freq.pulseHighMs!!, 0.001)

        val pressure = MultimeterCalculators.convertPressure(10.0, "bar")
        assertEquals(1000.0, pressure["kPa"]!!, 0.1)
        assertEquals(1.0, pressure["MPa"]!!, 0.01)

        val curve = listOf(
            CalibrationPoint(20.0, "°C", 2500.0, "Ω"),
            CalibrationPoint(60.0, "°C", 600.0, "Ω")
        )
        val ntcMid = MultimeterCalculators.interpolateNtcTemperature(1550.0, curve)!!
        assertEquals(40.0, ntcMid, 0.5)
        assertNull("Must return null outside documented curve", MultimeterCalculators.interpolateNtcTemperature(50.0, curve))

        val linP = MultimeterCalculators.convertVoltageToPressureLinear(2.5, 0.5, 4.5, 0.0, 1800.0)!!
        assertEquals(900.0, linP, 0.1)
    }
}
