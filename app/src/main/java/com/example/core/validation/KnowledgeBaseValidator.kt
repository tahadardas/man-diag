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

    fun validateBundle(bundle: KnowledgeBaseBundle): ValidationReport {
        val issues = mutableListOf<ValidationIssue>()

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
