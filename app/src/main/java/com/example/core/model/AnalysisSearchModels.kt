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
    /** Independent axes: how dangerous the fault is vs how sure we are about the cause. */
    val safetyPriority: SafetyPriority = SafetyPriority.NORMAL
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
    /** Workshop experience is a lead, never confirmed evidence for this vehicle. */
    val confirmedEvidence: Boolean = false,
    val matchNotesAr: List<String> = emptyList()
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
    val executionTimeMs: Long = 0L,
    val historicalFaultsAr: List<String> = emptyList(),
    val matchWarningsAr: List<String> = emptyList()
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
