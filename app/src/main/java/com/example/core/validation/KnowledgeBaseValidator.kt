package com.example.core.validation

import com.example.core.model.DataCoverageSummary
import com.example.core.model.DiagnosticInputType
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.SourceReference
import com.example.core.model.VerificationStatus

data class ValidationIssue(
    val severity: String, // ERROR, WARNING
    val entityType: String,
    val entityId: String,
    val messageAr: String
)

data class ValidationReport(
    val isValid: Boolean,
    val issues: List<ValidationIssue>,
    val coverage: DataCoverageSummary
)

/**
 * Pure Kotlin Knowledge Base integrity & security validator.
 * Checks:
 * - Referential integrity (Module <-> Connector <-> Pin <-> Sensor)
 * - Pinout mismatch prevention (connector.moduleVariantId must match existing ControlUnitVariant)
 * - Zip Slip / path traversal rejection for Knowledge Pack imports
 * - Declarative diagnostic rule safety (no executable script markers)
 */
object KnowledgeBaseValidator {

    private val dangerousScriptMarkers = listOf(
        "eval(", "Runtime.getRuntime", "ProcessBuilder", "Class.forName", "<script", "javascript:", ".dex", ".jar", ".so"
    )

    /** Result of provenance sanitisation: records downgraded because no verifiable source backs them. */
    data class SanitizeResult(val bundle: KnowledgeBaseBundle, val downgrades: List<ValidationIssue>)

    /**
     * A source can back a VERIFIED_OEM / VERIFIED_SUPPLIER claim only when it identifies a concrete
     * document: a document number and a page. A vendor home page or portal index is not evidence of a value.
     */
    private val pageRegex = Regex("""\d+(\s*[-–,]\s*\d+)*""")

    fun isVerifiableSource(s: SourceReference): Boolean =
        !s.documentNumber.isNullOrBlank() && s.pageNumber != null && pageRegex.matches(s.pageNumber.trim())

    fun verifiableSourceIds(bundle: KnowledgeBaseBundle): Set<String> =
        bundle.sources.filter { isVerifiableSource(it) }.map { it.sourceId }.toSet()

    private fun needsDowngrade(status: VerificationStatus, refs: List<String>, ok: Set<String>): Boolean =
        status.isSafeForPinMeasurement() && refs.none { it in ok }

    /**
     * Rejects forged / unbacked VERIFIED_* classifications: they are downgraded to REFERENCE_ONLY so they can
     * never enable approved measurement procedures. Applied when a bundle or pack is activated.
     */
    fun sanitizeProvenance(bundle: KnowledgeBaseBundle): SanitizeResult {
        val ok = verifiableSourceIds(bundle)
        val log = mutableListOf<ValidationIssue>()
        fun note(type: String, id: String, from: VerificationStatus) {
            log.add(ValidationIssue("WARNING", type, id, "تم خفض التصنيف من ${from.name} إلى REFERENCE_ONLY: لا يوجد مصدر قابل للتحقق (رقم وثيقة + رقم صفحة فعلي)."))
        }
        val R = VerificationStatus.REFERENCE_ONLY
        val sanitized = bundle.copy(
            faultCodes = bundle.faultCodes.map { if (needsDowngrade(it.verificationStatus, it.sourceRefs, ok)) { note("FaultCode", it.id, it.verificationStatus); it.copy(verificationStatus = R) } else it },
            sensors = bundle.sensors.map { if (needsDowngrade(it.verificationStatus, it.sourceRefs, ok)) { note("Sensor", it.id, it.verificationStatus); it.copy(verificationStatus = R) } else it },
            controlUnits = bundle.controlUnits.map { if (needsDowngrade(it.verificationStatus, it.sourceRefs, ok)) { note("ControlUnit", it.id, it.verificationStatus); it.copy(verificationStatus = R) } else it },
            connectors = bundle.connectors.map { c ->
                val pins = c.pins.map { p -> if (needsDowngrade(p.verificationStatus, p.sourceRefs, ok)) { note("Pin", p.id, p.verificationStatus); p.copy(verificationStatus = R) } else p }
                val cs = if (needsDowngrade(c.verificationStatus, c.sourceRefs, ok)) { note("Connector", c.id, c.verificationStatus); R } else c.verificationStatus
                c.copy(pins = pins, verificationStatus = cs)
            },
            diagrams = bundle.diagrams.map { d ->
                val edges = d.edges.map { e ->
                    val refs = e.sourceRefs.ifEmpty { d.sourceRefs }
                    if (needsDowngrade(e.verificationStatus, refs, ok)) { note("WiringEdge", e.id, e.verificationStatus); e.copy(verificationStatus = R) } else e
                }
                val ds = if (needsDowngrade(d.verificationStatus, d.sourceRefs, ok)) { note("Diagram", d.id, d.verificationStatus); R } else d.verificationStatus
                d.copy(edges = edges, verificationStatus = ds)
            },
            measurementSpecs = bundle.measurementSpecs.map { if (needsDowngrade(it.verificationStatus, it.sourceRefs, ok)) { note("MeasurementSpec", it.id, it.verificationStatus); it.copy(verificationStatus = R) } else it },
            diagnosticRules = bundle.diagnosticRules.map { if (needsDowngrade(it.verificationStatus, it.sourceRefs, ok)) { note("DiagnosticRule", it.ruleId, it.verificationStatus); it.copy(verificationStatus = R) } else it },
            diagnosticTrees = bundle.diagnosticTrees.map { if (needsDowngrade(it.verificationStatus, it.sourceRefs, ok)) { note("DiagnosticTree", it.treeId, it.verificationStatus); it.copy(verificationStatus = R) } else it }
        )
        return SanitizeResult(sanitized, log)
    }

    private val supportedSchemaMajors = setOf("1", "2")

    fun validateBundle(bundle: KnowledgeBaseBundle): ValidationReport {
        val issues = mutableListOf<ValidationIssue>()
        issues.addAll(structuralIssues(bundle))

        val sourceIds = bundle.sources.map { it.sourceId }.toSet()
        val ecuIds = bundle.controlUnits.map { it.id }.toSet()
        val engineIds = bundle.engines.map { it.id }.toSet()
        val connectorIds = bundle.connectors.map { it.id }.toSet()

        // 1. Validate Connectors <-> Control Units & Pinout integrity
        for (conn in bundle.connectors) {
            if (conn.moduleVariantId !in ecuIds) {
                issues.add(
                    ValidationIssue(
                        severity = "ERROR",
                        entityType = "Connector",
                        entityId = conn.id,
                        messageAr = "الفيشة ${conn.name} مرتبطة بوحدة تحكم غير موجودة (${conn.moduleVariantId}) — يُمنع مطابقة Pinout مع إصدار ECU غير صحيح."
                    )
                )
            }
            for (pin in conn.pins) {
                if (pin.moduleVariantId != null && pin.moduleVariantId != conn.moduleVariantId) {
                    issues.add(
                        ValidationIssue(
                            severity = "ERROR",
                            entityType = "Pin",
                            entityId = pin.id,
                            messageAr = "تعارض إصدار ECU للطرف ${pin.pinNumber}: الفيشة تتبع ${conn.moduleVariantId} بينما الطرف يشير إلى ${pin.moduleVariantId}."
                        )
                    )
                }
                if (pin.verificationStatus == VerificationStatus.VERIFIED_OEM && pin.sourceRefs.isEmpty()) {
                    issues.add(
                        ValidationIssue(
                            severity = "WARNING",
                            entityType = "Pin",
                            entityId = pin.id,
                            messageAr = "الطرف ${pin.pinNumber} مصنف VERIFIED_OEM بدون مرجع sourceRef."
                        )
                    )
                }
            }
        }

        // 2. Validate ControlUnit references
        for (ecu in bundle.controlUnits) {
            for (cid in ecu.connectorIds) {
                if (cid !in connectorIds) {
                    issues.add(
                        ValidationIssue("WARNING", "ControlUnit", ecu.id, "فيشة غير موجودة في الفهرس: $cid")
                    )
                }
            }
        }

        // 3. Validate Truck <-> Engine references
        for (truck in bundle.trucks) {
            for (eid in truck.compatibleEngineIds) {
                if (eid !in engineIds) {
                    issues.add(
                        ValidationIssue("WARNING", "Truck", truck.id, "محرك غير موجود في المكتبة: $eid")
                    )
                }
            }
        }

        // 4. Validate Declarative Diagnostic Rules contain ZERO executable code
        for (rule in bundle.diagnosticRules) {
            val combined = "${rule.titleAr} ${rule.rootCauseAr} ${rule.explanationAr}"
            if (dangerousScriptMarkers.any { combined.contains(it, ignoreCase = true) }) {
                issues.add(
                    ValidationIssue("ERROR", "DiagnosticRule", rule.ruleId, "تم رفض القاعدة لاحتوائها على نصوص غير آمنة؛ قواعد الحزم يجب أن تكون Declarative فقط.")
                )
            }
        }

        // 5. Validate Source references exist
        val allRefs = bundle.faultCodes.flatMap { it.sourceRefs } + bundle.sensors.flatMap { it.sourceRefs }
        for (ref in allRefs.distinct()) {
            if (ref !in sourceIds) {
                issues.add(ValidationIssue("WARNING", "SourceRef", ref, "مرجع غير معرف في قائمة المصادر: $ref"))
            }
        }

        val coverage = computeCoverage(bundle)
        val hasErrors = issues.any { it.severity == "ERROR" }
        return ValidationReport(isValid = !hasErrors, issues = issues, coverage = coverage)
    }

    private fun err(type: String, id: String, msg: String) = ValidationIssue("ERROR", type, id, msg)

    /** Structural integrity: uniqueness, references, ranges, tree/graph integrity, schema version. */
    fun structuralIssues(b: KnowledgeBaseBundle): List<ValidationIssue> {
        val out = mutableListOf<ValidationIssue>()
        fun dupes(type: String, ids: List<String>) {
            ids.groupingBy { it }.eachCount().filter { it.value > 1 }.keys.forEach { out.add(err(type, it, "معرّف مكرر: $it")) }
        }
        dupes("Truck", b.trucks.map { it.id }); dupes("Engine", b.engines.map { it.id })
        dupes("Sensor", b.sensors.map { it.id }); dupes("ControlUnit", b.controlUnits.map { it.id })
        dupes("Connector", b.connectors.map { it.id }); dupes("FaultCode", b.faultCodes.map { it.id })
        dupes("DiagnosticRule", b.diagnosticRules.map { it.ruleId }); dupes("DiagnosticTree", b.diagnosticTrees.map { it.treeId })
        dupes("Symptom", b.symptoms.map { it.id }); dupes("Diagram", b.diagrams.map { it.id })
        dupes("MeasurementSpec", b.measurementSpecs.map { it.id }); dupes("Asset", b.assets.map { it.assetId })
        dupes("Source", b.sources.map { it.sourceId })
        dupes("Pin", b.connectors.flatMap { c -> c.pins.map { it.id } })

        b.faultCodes.groupBy { it.key }.filter { it.value.size > 1 }.forEach { (k, v) ->
            out.add(err("FaultCode", v.first().id, "مفتاح عطل مركب مكرر: ${k.moduleVariant}/${k.codeSystem}/${k.code}/FMI${k.fmi}"))
        }
        for (f in b.faultCodes) {
            f.key.fmi?.let { if (it !in 0..31) out.add(err("FaultCode", f.id, "FMI خارج المدى 0..31: $it")) }
        }
        val ecuIds = b.controlUnits.map { it.id }.toSet()
        val connectorIds = b.connectors.map { it.id }.toSet()
        val sensorIds = b.sensors.map { it.id }.toSet()
        val engineIds = b.engines.map { it.id }.toSet()
        for (c in b.connectors) {
            c.pins.groupBy { it.pinNumber }.filter { it.key != null && it.value.size > 1 }.keys.forEach {
                out.add(err("Pin", c.id, "رقم طرف مكرر داخل الفيشة ${c.name}: $it"))
            }
            for (p in c.pins) {
                if (p.connectorId != null && p.connectorId != c.id) out.add(err("Pin", p.id, "الطرف يتبع فيشة أخرى (${p.connectorId}) غير ${c.id}"))
            }
        }
        for (e in b.controlUnits) {
            for (cid in e.connectedSensorIds) if (cid !in sensorIds) out.add(ValidationIssue("WARNING", "ControlUnit", e.id, "حساس مرتبط غير موجود: $cid"))
        }
        for (s in b.sensors) {
            for (eid in s.compatibleEngineIds) if (eid !in engineIds) out.add(ValidationIssue("WARNING", "Sensor", s.id, "محرك متوافق غير معرّف: $eid"))
        }
        // wiring graphs
        for (d in b.diagrams) {
            val nodeIds = d.nodes.map { it.id }
            dupes("WiringNode", nodeIds)
            val nodeSet = nodeIds.toSet()
            dupes("WiringEdge", d.edges.map { it.id })
            for (e in d.edges) {
                if (e.fromNodeId !in nodeSet || e.toNodeId !in nodeSet) out.add(err("WiringEdge", e.id, "الوصلة تشير إلى عقدة غير موجودة في المخطط ${d.id}"))
                if (e.circuitGroupId != null && e.circuitGroupId.isBlank()) out.add(err("WiringEdge", e.id, "circuitGroupId فارغ"))
            }
            for (n in d.nodes) {
                val ref = n.linkedEntityId
                if (ref != null && ref !in sensorIds && ref !in ecuIds) {
                    out.add(ValidationIssue("WARNING", "WiringNode", n.id, "linkedEntityId غير معرّف: $ref"))
                }
            }
        }
        // diagnostic trees
        for (t in b.diagnosticTrees) {
            val nodeIds = t.nodes.map { it.nodeId }
            dupes("TreeNode", nodeIds)
            val set = nodeIds.toSet()
            if (t.rootNodeId !in set) out.add(err("DiagnosticTree", t.treeId, "عقدة الجذر ${t.rootNodeId} غير موجودة"))
            for (n in t.nodes) {
                for (br in n.branches) {
                    if (br.nextNodeId != null && br.nextNodeId !in set) out.add(err("DiagnosticTree", t.treeId, "فرع ${br.id} يشير إلى عقدة غير موجودة ${br.nextNodeId}"))
                    val lo = br.minThreshold; val hi = br.maxThreshold
                    if (lo != null && hi != null && lo > hi) out.add(err("DiagnosticTree", t.treeId, "حدود رقمية معكوسة في الفرع ${br.id}"))
                }
                if (!n.isTerminal && n.branches.isEmpty() && n.inputType != DiagnosticInputType.NOT_TESTED) {
                    out.add(ValidationIssue("WARNING", "DiagnosticTree", t.treeId, "العقدة ${n.nodeId} غير نهائية وبلا فروع"))
                }
            }
        }
        // measurement specs
        val specIds = b.measurementSpecs.map { it.id }.toSet()
        for (m in b.measurementSpecs) {
            val lo = m.minExpected; val hi = m.maxExpected
            if (lo != null && hi != null && lo > hi) out.add(err("MeasurementSpec", m.id, "min أكبر من max"))
            if (m.unit.isBlank()) out.add(err("MeasurementSpec", m.id, "الوحدة مفقودة"))
        }
        for (c in b.connectors) for (p in c.pins) for (sid in p.measurementSpecIds) {
            if (sid !in specIds) out.add(ValidationIssue("WARNING", "Pin", p.id, "مواصفة قياس غير موجودة: $sid"))
        }
        // rules reference existing codes? (declarative only) + sources
        val faultCodesCanon = b.faultCodes.map { it.key.code.trimStart('0') }.toSet()
        for (r in b.diagnosticRules) for (code in r.condition.requiredFaultCodes) {
            if (code.trimStart('0') !in faultCodesCanon) out.add(ValidationIssue("WARNING", "DiagnosticRule", r.ruleId, "الكود $code غير موجود في فهرس الأعطال"))
        }
        // sources: revision / page presence for sources that claim verification
        for (s in b.sources) {
            if (s.verificationStatus.isSafeForPinMeasurement() && !isVerifiableSource(s)) {
                out.add(ValidationIssue("WARNING", "Source", s.sourceId, "المصدر مصنف ${s.verificationStatus.name} لكنه بلا رقم وثيقة/صفحة — لن يُعتمد كدليل على قيمة فنية."))
            }
        }
        // schema version
        val major = b.manifest.schemaVersion.substringBefore('.')
        if (major !in supportedSchemaMajors) out.add(err("Manifest", b.manifest.packId, "إصدار المخطط غير مدعوم: ${b.manifest.schemaVersion}"))
        // provenance claims without verifiable sources (rejected at activation via sanitizeProvenance)
        val ok = verifiableSourceIds(b)
        var forged = 0
        b.faultCodes.forEach { if (needsDowngrade(it.verificationStatus, it.sourceRefs, ok)) forged++ }
        b.connectors.flatMap { it.pins }.forEach { if (needsDowngrade(it.verificationStatus, it.sourceRefs, ok)) forged++ }
        if (forged > 0) out.add(ValidationIssue("WARNING", "Provenance", "bundle", "$forged سجل مصنف VERIFIED بدون مصدر قابل للتحقق — يُخفّض إلى REFERENCE_ONLY عند التفعيل."))
        return out
    }

    fun isSafeArchiveEntryPath(entryName: String): Boolean {
        if (entryName.isBlank()) return false
        if (entryName.startsWith("/") || entryName.startsWith("\\")) return false
        if (entryName.contains("..")) return false
        if (entryName.contains(":")) return false
        val lower = entryName.lowercase()
        val forbiddenExtensions = listOf(".dex", ".jar", ".so", ".apk", ".sh", ".exe", ".bat", ".class")
        if (forbiddenExtensions.any { lower.endsWith(it) }) return false
        return true
    }

    fun computeCoverage(bundle: KnowledgeBaseBundle): DataCoverageSummary {
        val allPins = bundle.connectors.flatMap { it.pins }
        val verifiedPins = allPins.count { it.verificationStatus.isSafeForPinMeasurement() }
        val unverifiedPins = allPins.size - verifiedPins
        val testStepsCount = bundle.controlUnits.sumOf { it.testSteps.size }
        val conflicting = allPins.count { it.verificationStatus == VerificationStatus.CONFLICTING } +
            bundle.faultCodes.count { it.verificationStatus == VerificationStatus.CONFLICTING } +
            bundle.sensors.count { it.verificationStatus == VerificationStatus.CONFLICTING }
        val missing = allPins.count { it.verificationStatus == VerificationStatus.MISSING || it.functionAr == null } +
            bundle.sensors.count { it.normalRangeAr == null || it.supplyVoltageAr == null }

        return DataCoverageSummary(
            trucksCount = bundle.trucks.size,
            enginesCount = bundle.engines.size,
            controlUnitsCount = bundle.controlUnits.size,
            connectorsCount = bundle.connectors.size,
            verifiedPinsCount = verifiedPins,
            unverifiedOrMissingPinsCount = unverifiedPins,
            sensorsCount = bundle.sensors.size,
            faultCodesCount = bundle.faultCodes.size,
            testProceduresCount = testStepsCount,
            diagramsCount = bundle.diagrams.size,
            symptomsCount = bundle.symptoms.size,
            diagnosticTreesCount = bundle.diagnosticTrees.size,
            diagnosticRulesCount = bundle.diagnosticRules.size,
            assetsCount = bundle.assets.size,
            conflictingRecordsCount = conflicting,
            missingFieldsCount = missing
        )
    }
}
