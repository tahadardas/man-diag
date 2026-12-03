package com.example.core.validation

import com.example.core.model.DataCoverageSummary
import com.example.core.model.KnowledgeBaseBundle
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
 * Knowledge base integrity and security validator. ERROR blocks installation of an imported pack;
 * WARNING is reported but usable. Unjustified verification claims are additionally stripped by
 * [TechnicalSafetyGate.enforceProvenance].
 */
object KnowledgeBaseValidator {

    val SUPPORTED_SCHEMA_MAJOR = setOf("1", "2")

    private val dangerousScriptMarkers = listOf(
        "eval(", "Runtime.getRuntime", "ProcessBuilder", "Class.forName", "<script", "javascript:"
    )

    fun validateBundle(bundle: KnowledgeBaseBundle): ValidationReport {
        val issues = mutableListOf<ValidationIssue>()
        fun error(type: String, id: String, message: String) = issues.add(ValidationIssue("ERROR", type, id, message))
        fun warn(type: String, id: String, message: String) = issues.add(ValidationIssue("WARNING", type, id, message))

        fun <T> unique(type: String, items: List<T>, id: (T) -> String) {
            items.groupingBy(id).eachCount().forEach { (key, count) ->
                if (key.isBlank()) error(type, key, "معرف فارغ.")
                if (count > 1) error(type, key, "$DUPLICATE_ID ($count مرات).")
            }
        }

        if (bundle.manifest.schemaVersion.substringBefore('.') !in SUPPORTED_SCHEMA_MAJOR) {
            error("Manifest", bundle.manifest.packId, "إصدار المخطط غير مدعوم: ${bundle.manifest.schemaVersion}")
        }

        unique("Source", bundle.sources) { it.sourceId }
        unique("Truck", bundle.trucks) { it.id }
        unique("Engine", bundle.engines) { it.id }
        unique("Sensor", bundle.sensors) { it.id }
        unique("ControlUnit", bundle.controlUnits) { it.id }
        unique("Connector", bundle.connectors) { it.id }
        unique("Pin", bundle.connectors.flatMap { it.pins }) { it.id }
        unique("FaultCode", bundle.faultCodes) { it.id }
        unique("DiagnosticRule", bundle.diagnosticRules) { it.ruleId }
        unique("DiagnosticTree", bundle.diagnosticTrees) { it.treeId }
        unique("Symptom", bundle.symptoms) { it.id }
        unique("Diagram", bundle.diagrams) { it.id }
        unique("MeasurementSpec", bundle.measurementSpecs) { it.id }
        unique("Asset", bundle.assets) { it.assetId }

        // Composite fault keys
        bundle.faultCodes.groupBy { it.key.copy(code = it.key.code.trimStart('0')) to it.issuingModuleCode.uppercase() }
            .filterValues { it.size > 1 }
            .forEach { (_, list) -> error("FaultKey", list.first().id, "مفتاح عطل مركب مكرر: ${list.joinToString { it.id }}") }

        val sourceIds = bundle.sources.map { it.sourceId }.toSet()
        val verifiable = TechnicalSafetyGate.verifiableSourceIds(bundle.sources)
        val ecus = bundle.controlUnits.associateBy { it.id }
        val engineIds = bundle.engines.map { it.id }.toSet()
        val truckIds = bundle.trucks.map { it.id }.toSet()
        val connectors = bundle.connectors.associateBy { it.id }
        val sensorIds = bundle.sensors.map { it.id }.toSet()
        val diagramIds = bundle.diagrams.map { it.id }.toSet()
        val specIds = bundle.measurementSpecs.map { it.id }.toSet()
        val assetIds = bundle.assets.map { it.assetId }.toSet()
        val pinIds = bundle.connectors.flatMap { c -> c.pins.map { it.id } }.toSet()

        fun sources(type: String, id: String, refs: List<String>) {
            refs.filter { it !in sourceIds }.forEach { warn(type, id, "مرجع غير معرف: $it") }
        }
        fun claim(type: String, id: String, status: VerificationStatus, refs: List<String>) {
            if (status.isSafeForPinMeasurement() && refs.none { it in verifiable }) {
                error(type, id, "ادعاء توثيق ${status.name} بدون مصدر يمكن التحقق منه (وثيقة + إصدار + صفحة).")
            }
        }

        for (s in bundle.sources) {
            claim("Source", s.sourceId, s.verificationStatus, listOf(s.sourceId))
            if (s.documentRevision.isNullOrBlank()) warn("Source", s.sourceId, "المصدر بلا رقم إصدار.")
            if (s.pageNumber.isNullOrBlank()) warn("Source", s.sourceId, "المصدر بلا رقم صفحة.")
        }

        for (conn in bundle.connectors) {
            if (conn.moduleVariantId !in ecus) {
                error("Connector", conn.id, "الفيشة ${conn.name} مرتبطة بوحدة تحكم غير موجودة (${conn.moduleVariantId}).")
            }
            conn.pins.mapNotNull { it.pinNumber?.trim()?.uppercase() }.groupingBy { it }.eachCount()
                .filterValues { it > 1 }.keys.forEach { error("Connector", conn.id, "رقم طرف مكرر داخل الفيشة: $it") }
            claim("Connector", conn.id, conn.verificationStatus, conn.sourceRefs)
            sources("Connector", conn.id, conn.sourceRefs)
            for (pin in conn.pins) {
                if (pin.moduleVariantId != null && pin.moduleVariantId != conn.moduleVariantId) {
                    error("Pin", pin.id, "تعارض إصدار ECU: الفيشة ${conn.moduleVariantId} والطرف ${pin.moduleVariantId}.")
                }
                if (pin.connectorId != null && pin.connectorId != conn.id) {
                    error("Pin", pin.id, "الطرف يشير إلى فيشة أخرى (${pin.connectorId}).")
                }
                pin.measurementSpecIds.filter { it !in specIds }.forEach { error("Pin", pin.id, "مواصفة قياس غير موجودة: $it") }
                claim("Pin", pin.id, pin.verificationStatus, pin.sourceRefs)
                sources("Pin", pin.id, pin.sourceRefs)
            }
        }

        for (ecu in bundle.controlUnits) {
            ecu.connectorIds.forEach { cid ->
                val c = connectors[cid]
                if (c == null) warn("ControlUnit", ecu.id, "فيشة غير موجودة في الفهرس: $cid")
                else if (c.moduleVariantId != ecu.id) warn("ControlUnit", ecu.id, "الفيشة $cid تتبع وحدة أخرى (${c.moduleVariantId}).")
            }
            ecu.connectedSensorIds.filter { it !in sensorIds }.forEach { warn("ControlUnit", ecu.id, "حساس غير موجود: $it") }
            claim("ControlUnit", ecu.id, ecu.verificationStatus, ecu.sourceRefs)
            sources("ControlUnit", ecu.id, ecu.sourceRefs)
        }

        for (truck in bundle.trucks) {
            truck.compatibleEngineIds.filter { it !in engineIds }.forEach { warn("Truck", truck.id, "محرك غير موجود: $it") }
        }

        for (sensor in bundle.sensors) {
            sensor.compatibleEngineIds.filter { it !in engineIds }.forEach { warn("Sensor", sensor.id, "محرك غير موجود: $it") }
            sensor.compatibleTruckIds.filter { it !in truckIds }.forEach { warn("Sensor", sensor.id, "طراز غير موجود: $it") }
            sensor.correspondingEcuModuleId?.takeIf { it !in ecus }?.let { warn("Sensor", sensor.id, "وحدة غير موجودة: $it") }
            sensor.assetId?.takeIf { assetIds.isNotEmpty() && it !in assetIds }?.let { warn("Sensor", sensor.id, "أصل صوري غير مسجل: $it") }
            if (sensor.connectorPinCount != null && sensor.pins.size > sensor.connectorPinCount) {
                error("Sensor", sensor.id, "عدد الأطراف أكبر من سعة الفيشة.")
            }
            claim("Sensor", sensor.id, sensor.verificationStatus, sensor.sourceRefs)
            sources("Sensor", sensor.id, sensor.sourceRefs)
        }

        for (fault in bundle.faultCodes) {
            fault.key.fmi?.takeIf { it !in 0..31 }?.let { error("FaultCode", fault.id, "FMI خارج المجال 0-31: $it") }
            if (fault.key.code.isBlank()) error("FaultCode", fault.id, "كود فارغ.")
            fault.relatedSensorIds.filter { it !in sensorIds }.forEach { warn("FaultCode", fault.id, "حساس غير موجود: $it") }
            fault.relatedDiagramIds.filter { it !in diagramIds }.forEach { warn("FaultCode", fault.id, "مخطط غير موجود: $it") }
            fault.relatedPinIds.filter { it !in pinIds }.forEach { warn("FaultCode", fault.id, "طرف غير موجود: $it") }
            claim("FaultCode", fault.id, fault.verificationStatus, fault.sourceRefs)
            fault.fieldProvenance.forEach { (field, p) ->
                claim("FaultCode", "${fault.id}.$field", p.verificationStatus, listOf(p.sourceId))
                if (p.verificationStatus.isSafeForPinMeasurement() && p.sourcePage.isNullOrBlank()) {
                    error("FaultCode", "${fault.id}.$field", "حقل موثق بلا رقم صفحة.")
                }
            }
            sources("FaultCode", fault.id, fault.sourceRefs)
        }

        for (spec in bundle.measurementSpecs) {
            val min = spec.minExpected
            val max = spec.maxExpected
            if (listOfNotNull(min, max).any { !it.isFinite() } || (min != null && max != null && min > max)) {
                error("MeasurementSpec", spec.id, "مجال رقمي غير صالح.")
            }
            if (spec.unit.isBlank()) error("MeasurementSpec", spec.id, "وحدة القياس مفقودة.")
            claim("MeasurementSpec", spec.id, spec.verificationStatus, spec.sourceRefs)
            sources("MeasurementSpec", spec.id, spec.sourceRefs)
        }
        for (sensor in bundle.sensors) {
            sensor.calibrationCurve.groupBy { it.inputUnit to it.outputUnit }.let {
                if (it.size > 1) warn("Sensor", sensor.id, "وحدات غير متسقة في منحنى المعايرة.")
            }
        }

        for (tree in bundle.diagnosticTrees) {
            val nodes = tree.nodes.associateBy { it.nodeId }
            if (nodes.size != tree.nodes.size) error("DiagnosticTree", tree.treeId, "عقد مكررة.")
            if (tree.rootNodeId !in nodes) error("DiagnosticTree", tree.treeId, "عقدة البداية غير موجودة.")
            tree.nodes.forEach { n ->
                n.branches.mapNotNull { it.nextNodeId }.filter { it !in nodes }
                    .forEach { error("DiagnosticTree", tree.treeId, "فرع يشير إلى عقدة غير موجودة: $it") }
                n.relatedPinId?.takeIf { it !in pinIds }?.let { warn("DiagnosticTree", tree.treeId, "طرف غير موجود: $it") }
                if (!n.isTerminal && n.branches.isEmpty()) warn("DiagnosticTree", tree.treeId, "عقدة بلا فروع: ${n.nodeId}")
                if (TechnicalSafetyGate.containsDefeatInstruction(n.instructionAr)) {
                    error("DiagnosticTree", tree.treeId, "تعليمات تعطيل أنظمة حماية مرفوضة.")
                }
            }
            claim("DiagnosticTree", tree.treeId, tree.verificationStatus, tree.sourceRefs)
        }

        for (rule in bundle.diagnosticRules) {
            val combined = "${rule.titleAr} ${rule.rootCauseAr} ${rule.explanationAr} ${rule.lowCostChecksFirstAr.joinToString(" ")}"
            if (dangerousScriptMarkers.any { combined.contains(it, ignoreCase = true) }) {
                error("DiagnosticRule", rule.ruleId, "نصوص تنفيذية غير مسموحة؛ القواعد تصريحية فقط.")
            }
            if (TechnicalSafetyGate.containsDefeatInstruction(combined)) {
                error("DiagnosticRule", rule.ruleId, "تعليمات تعطيل أنظمة حماية مرفوضة.")
            }
            rule.supportingSpecIds.filter { it !in specIds }.forEach { error("DiagnosticRule", rule.ruleId, "مواصفة غير موجودة: $it") }
            rule.condition.requiredFaults.forEach { c ->
                c.acceptedFmis.filter { it !in 0..31 }.forEach { error("DiagnosticRule", rule.ruleId, "FMI غير صالح: $it") }
            }
            claim("DiagnosticRule", rule.ruleId, rule.verificationStatus, rule.sourceRefs)
            sources("DiagnosticRule", rule.ruleId, rule.sourceRefs)
        }

        for (diagram in bundle.diagrams) {
            val nodes = diagram.nodes.map { it.id }.toSet()
            if (nodes.size != diagram.nodes.size) error("Diagram", diagram.id, "عقد مكررة.")
            if (diagram.edges.map { it.id }.toSet().size != diagram.edges.size) error("Diagram", diagram.id, "حواف مكررة.")
            diagram.edges.forEach { e ->
                if (e.fromNodeId !in nodes || e.toNodeId !in nodes) error("Diagram", diagram.id, "سلك يشير إلى عقدة غير موجودة: ${e.id}")
                if (e.circuitGroupId != null && e.circuitGroupId.isBlank()) error("Diagram", diagram.id, "مجموعة دائرة فارغة: ${e.id}")
                claim("WiringEdge", e.id, e.verificationStatus, e.sourceRefs.ifEmpty { diagram.sourceRefs })
            }
            claim("Diagram", diagram.id, diagram.verificationStatus, diagram.sourceRefs)
            sources("Diagram", diagram.id, diagram.sourceRefs)
        }

        bundle.assets.forEach { a ->
            if (!isSafeArchiveEntryPath(a.relativePath)) error("Asset", a.assetId, "مسار أصل غير آمن.")
        }

        return ValidationReport(issues.none { it.severity == "ERROR" }, issues, computeCoverage(bundle))
    }

    private const val DUPLICATE_ID = "معرف مكرر"

    fun duplicateIdIssues(bundle: KnowledgeBaseBundle): List<ValidationIssue> =
        validateBundle(bundle).issues.filter { it.messageAr.startsWith(DUPLICATE_ID) }

    fun isSafeArchiveEntryPath(entryName: String): Boolean {
        if (entryName.isBlank() || entryName.length > 240) return false
        if (entryName.startsWith("/") || entryName.contains('\\') || entryName.contains(':') || entryName.contains('\u0000')) return false
        if (entryName.split('/').any { it == ".." || it == "." }) return false
        val lower = entryName.lowercase()
        val forbidden = listOf(".dex", ".jar", ".so", ".apk", ".sh", ".exe", ".bat", ".class")
        return forbidden.none { lower.endsWith(it) }
    }

    fun computeCoverage(bundle: KnowledgeBaseBundle): DataCoverageSummary {
        val allPins = bundle.connectors.flatMap { it.pins }
        val verifiedPins = allPins.count { it.verificationStatus.isSafeForPinMeasurement() }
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
            unverifiedOrMissingPinsCount = allPins.size - verifiedPins,
            sensorsCount = bundle.sensors.size,
            faultCodesCount = bundle.faultCodes.size,
            testProceduresCount = bundle.controlUnits.sumOf { it.testSteps.size },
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
