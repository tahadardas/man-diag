package com.example.core.model

import kotlinx.serialization.Serializable

@Serializable
data class DiagnosticHypothesis(
    val id: String,
    val titleAr: String,
    val category: String,
    val confidence: EvidenceConfidence,
    val severity: FaultSeverity,
    val rootCauseExplanationAr: String,
    val primaryCodes: List<String>,
    val secondaryCodes: List<String>,
    val matchedRuleId: String? = null,
    val verifiedSharedCircuitId: String? = null,
    val lowCostChecksFirstAr: List<String>,
    val requiredMeasurementsAr: List<String>,
    val reasoningTraceAr: List<String>,
    val sourceRefs: List<String> = emptyList(),
    /** Lower is more urgent; independent of how certain the cause is. 0 = safety critical. */
    val safetyPriority: Int = 9,
    val repairPriority: Int = 9
)

@Serializable
data class CbrSimilarCase(
    val workshopEntryId: String,
    val title: String,
    val overlapScore: Int,
    val matchedCodes: List<String>,
    val rootCauseFound: String,
    val repairApplied: String,
    val truckFamily: String,
    val engineCode: String,
    val isSameEngine: Boolean = false,
    val cautionsAr: List<String> = emptyList()
)

@Serializable
data class UnresolvedFault(
    val row: BatchFaultRow,
    val quality: FaultMatchQuality,
    val warningsAr: List<String>
)

@Serializable
data class DiagnosticAnalysisResult(
    val vehicleContextSummaryAr: String,
    val totalCodesAnalyzed: Int,
    val matchedKnownCodesCount: Int,
    val unknownCodes: List<BatchFaultRow>,
    val duplicateCodesCount: Int,
    val hypotheses: List<DiagnosticHypothesis>,
    val prioritizedActionPlanAr: List<String>,
    val missingMeasurementsToRequestAr: List<String>,
    val safetyAdvisoriesAr: List<String>,
    val similarWorkshopCases: List<CbrSimilarCase> = emptyList(),
    val unresolvedFaults: List<UnresolvedFault> = emptyList(),
    val activeCount: Int = 0,
    val storedCount: Int = 0,
    val intermittentCount: Int = 0,
    val unknownStatusCount: Int = 0,
    /** Ordered by danger only, independently of diagnostic confidence. */
    val safetyPlanAr: List<String> = emptyList(),
    val executionTimeMs: Long = 0L
)

enum class SearchResultType {
    FAULT_CODE,
    SENSOR,
    CONTROL_UNIT,
    PIN,
    TRUCK,
    ENGINE,
    SYMPTOM,
    DIAGRAM,
    WORKSHOP_NOTE;

    fun labelAr(): String = when (this) {
        FAULT_CODE -> "كود عطل"
        SENSOR -> "حساس"
        CONTROL_UNIT -> "وحدة إلكترونية"
        PIN -> "طرف كهربائي (Pin)"
        TRUCK -> "طراز شاحنة"
        ENGINE -> "محرك"
        SYMPTOM -> "تشخيص بالأعراض"
        DIAGRAM -> "مخطط كهربائي"
        WORKSHOP_NOTE -> "خبرة ورشة"
    }
}

data class SearchResultItem(
    val id: String,
    val type: SearchResultType,
    val titleAr: String,
    val subtitleAr: String,
    val badgeText: String,
    val isExactMatch: Boolean,
    val isApproximateWarning: Boolean = false,
    val verificationStatus: VerificationStatus,
    val score: Int
)

data class DataCoverageSummary(
    val trucksCount: Int,
    val enginesCount: Int,
    val controlUnitsCount: Int,
    val connectorsCount: Int,
    val verifiedPinsCount: Int,
    val unverifiedOrMissingPinsCount: Int,
    val sensorsCount: Int,
    val faultCodesCount: Int,
    val testProceduresCount: Int,
    val diagramsCount: Int,
    val symptomsCount: Int,
    val diagnosticTreesCount: Int,
    val diagnosticRulesCount: Int,
    val assetsCount: Int,
    val conflictingRecordsCount: Int,
    val missingFieldsCount: Int
)
