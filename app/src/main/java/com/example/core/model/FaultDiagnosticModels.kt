package com.example.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class FaultCodeSystem {
    MAN_MANUFACTURER,
    SAE_J1939_SPN,
    OBD_P_CODE,
    ISO_14229_UDS,
    HEX_DTC;

    fun labelAr(): String = when (this) {
        MAN_MANUFACTURER -> "كود MAN المصنعي"
        SAE_J1939_SPN -> "معيار SAE J1939 (SPN/FMI)"
        OBD_P_CODE -> "كود P-Code"
        ISO_14229_UDS -> "كود UDS (ISO 14229)"
        HEX_DTC -> "كود سداسي عشري (Hex)"
    }
}

/**
 * Composite fault lookup key strictly separating MAN OEM codes from generic SAE J1939 definitions.
 */
@Serializable
data class FaultCodeKey(
    val manufacturer: String,
    val vehicleGeneration: String,
    val engineVariant: String,
    val moduleVariant: String,
    val codeSystem: FaultCodeSystem,
    val code: String, // preserves leading zeros e.g. "03776"
    val fmi: Int? = null,
    val softwareApplicability: String = "ALL"
)

@Serializable
data class FmiDefinition(
    val fmi: Int,
    val titleAr: String,
    val titleEn: String,
    val electricalMeaningAr: String
)

@Serializable
data class FaultCodeEntry(
    val id: String,
    val key: FaultCodeKey,
    val issuingModuleCode: String,
    val titleAr: String,
    val titleEn: String,
    val descriptionAr: String,
    val fmiNotesAr: String? = null,
    val severity: FaultSeverity,
    val symptomsAr: List<String>,
    val possibleCausesAr: List<String>,
    val relatedSensorIds: List<String>,
    val relatedComponentNamesAr: List<String>,
    val relatedDiagramIds: List<String>,
    val diagnosticStepsAr: List<String>,
    val expectedValuesAr: List<String>,
    val possibleRepairsAr: List<String>,
    val postRepairVerificationAr: List<String>,
    val relatedFaultCodes: List<String>,
    val sharedCircuitTag: String? = null, // Only populated when backed by a verified wiring diagram
    val diagnosticTreeId: String? = null,
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.UNVERIFIED,
    val hardwareApplicability: List<String> = emptyList(),
    val coverageStatus: CoverageStatus = CoverageStatus.UNSPECIFIED,
    val monitoringStrategyAr: String? = null,
    val faultEffectsAr: List<String> = emptyList(),
    val warningLampAr: String? = null,
    val relatedPinIds: List<String> = emptyList(),
    /** Provenance per technical field ("title", "expectedValues", ...); one source never covers all fields. */
    val fieldProvenance: Map<String, FieldProvenance> = emptyMap()
)

@Serializable
enum class CoverageStatus {
    UNSPECIFIED,
    CODE_DEFINITION_ONLY,
    HAS_DIAGNOSTIC_PLAN,
    FULLY_DOCUMENTED
}

@Serializable
data class FieldProvenance(
    val sourceId: String,
    val sourcePage: String? = null,
    val verificationStatus: VerificationStatus = VerificationStatus.UNVERIFIED
)

@Serializable
enum class FaultStatus {
    ACTIVE,
    STORED,
    INTERMITTENT,
    UNKNOWN;

    fun labelAr(): String = when (this) {
        ACTIVE -> "نشط (Active)"
        STORED -> "مخزن (Stored)"
        INTERMITTENT -> "متقطع"
        UNKNOWN -> "غير محدد"
    }
}

@Serializable
data class BatchFaultRow(
    val rowId: String,
    val serial: Int,
    val moduleCode: String = "EDC",
    val rawCode: String = "",
    val fmi: Int? = null,
    val occurrenceCount: Int = 1,
    val status: FaultStatus = FaultStatus.UNKNOWN,
    val autoDescriptionAr: String = "",
    val severity: FaultSeverity? = null,
    val matchedFaultId: String? = null,
    val isUnknown: Boolean = false,
    val isDuplicate: Boolean = false,
    val notes: String = "",
    val canonicalCode: String = "",
    val codeSystem: FaultCodeSystem? = null,
    val originalText: String = "",
    val matchQuality: FaultMatchQuality? = null,
    val matchWarningsAr: List<String> = emptyList()
)

@Serializable
data class DiagnosticRuleCondition(
    val requiredModuleCodes: List<String> = emptyList(),
    val requiredFaultCodes: List<String> = emptyList(),
    val minMatchingCodes: Int = 1,
    val requiredFmis: List<Int> = emptyList(),
    val requiresVerifiedSharedCircuit: Boolean = false,
    val sharedCircuitId: String? = null,
    /** Linked conditions (module + code + FMI + status). When present they replace the legacy lists. */
    val requiredFaults: List<RequiredFaultCondition> = emptyList(),
    val matchMode: RuleMatchMode = RuleMatchMode.MATCH_ANY
)

/**
 * Purely declarative rule schema (never executable code) for safe Knowledge Pack import.
 */
@Serializable
data class DiagnosticRule(
    val ruleId: String,
    val titleAr: String,
    val titleEn: String,
    val category: String, // POWER, GROUND, CAN, REF_5V, FUEL_HP, BOOST, MECHANICAL, SENSOR
    val condition: DiagnosticRuleCondition,
    val rootCauseAr: String,
    val explanationAr: String,
    val primaryCodes: List<String>,
    val secondaryConsequenceCodes: List<String>,
    val lowCostChecksFirstAr: List<String>,
    val requiredMeasurementsAr: List<String>,
    val confidence: EvidenceConfidence,
    val severity: FaultSeverity,
    /** Documented measurement specs whose failure is direct evidence for this rule. */
    val supportingSpecIds: List<String> = emptyList(),
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.UNVERIFIED
)

@Serializable
enum class DiagnosticInputType {
    NUMERIC_VALUE,
    YES_NO,
    PASS_FAIL,
    NOT_TESTED,
    LAUNCH_SCANNER_READING
}

@Serializable
data class DiagnosticBranch(
    val id: String,
    val labelAr: String,
    val conditionSummaryAr: String,
    val minThreshold: Double? = null,
    val maxThreshold: Double? = null,
    val nextNodeId: String? = null,
    val conclusionAr: String? = null
)

@Serializable
data class DiagnosticNode(
    val nodeId: String,
    val titleAr: String,
    val instructionAr: String,
    val inputType: DiagnosticInputType,
    val expectedRangeAr: String? = null,
    val unit: String? = null,
    val safetyWarningAr: String? = null,
    val relatedPinId: String? = null,
    val branches: List<DiagnosticBranch> = emptyList(),
    val isTerminal: Boolean = false,
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY
)

@Serializable
data class DiagnosticTree(
    val treeId: String,
    val titleAr: String,
    val titleEn: String,
    val relatedFaultCodes: List<String>,
    val relatedModuleCodes: List<String>,
    val rootNodeId: String,
    val nodes: List<DiagnosticNode>,
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY
)

@Serializable
data class SymptomGuide(
    val id: String,
    val titleAr: String,
    val titleEn: String,
    val systemCategoryAr: String,
    val descriptionAr: String,
    val possibleCausesAr: List<String>,
    val relatedFaultCodes: List<String>,
    val requiredToolsAr: List<String>,
    val inspectionStepsAr: List<String>,
    val diagnosticTreeId: String? = null,
    val postRepairVerificationAr: List<String>,
    val safetyNotesAr: List<String> = emptyList(),
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.UNVERIFIED
)
