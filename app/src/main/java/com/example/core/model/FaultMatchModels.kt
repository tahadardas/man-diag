package com.example.core.model

import kotlinx.serialization.Serializable

/**
 * Everything the matcher knows about the vehicle/ECU the fault was read from.
 * Unknown values are null: the matcher then reports reduced match quality instead of guessing.
 */
data class FaultLookupContext(
    val manufacturer: String = "MAN",
    val truckFamilyId: String? = null,
    val vehicleGenerationId: String? = null,
    val engineVariantId: String? = null,
    val moduleFamilyCode: String? = null,
    val moduleVariantId: String? = null,
    val hardwarePartNumber: String? = null,
    val softwareVersion: String? = null,
    val codeSystem: FaultCodeSystem? = null,
    val vehicleVin: String? = null
)

@Serializable
enum class FaultMatchQuality {
    EXACT_VARIANT_AND_FMI,
    EXACT_VARIANT_GENERIC_FMI,
    FAMILY_REFERENCE_ONLY,
    AMBIGUOUS,
    FMI_MISMATCH,
    CONTEXT_MISMATCH,
    NOT_FOUND;

    fun labelAr(): String = when (this) {
        EXACT_VARIANT_AND_FMI -> "مطابقة دقيقة (وحدة + FMI)"
        EXACT_VARIANT_GENERIC_FMI -> "مطابقة وحدة، FMI عام"
        FAMILY_REFERENCE_ONLY -> "مرجع على مستوى العائلة فقط"
        AMBIGUOUS -> "نتائج متعددة — يلزم تحديد الوحدة/الإصدار"
        FMI_MISMATCH -> "الكود موجود بـ FMI مختلف — تعريف المكون فقط"
        CONTEXT_MISMATCH -> "الكود موجود لكن لوحدة/إصدار مختلف"
        NOT_FOUND -> "غير موجود في القاعدة"
    }
}

data class FaultMatchResult(
    val quality: FaultMatchQuality,
    val exactMatch: FaultCodeEntry?,
    val candidates: List<FaultCodeEntry>,
    val warnings: List<String>,
    val diagnosticAllowed: Boolean
)

/**
 * Composite identity used for every diagnostic decision. A bare code number is never an identity.
 */
data class FaultIdentity(
    val moduleVariantId: String?,
    val codeSystem: FaultCodeSystem,
    val canonicalCode: String,
    val fmi: Int?
)

enum class RuleMatchMode { ANY, ALL }

/**
 * One fault the rule needs. Module, code and FMI are evaluated against the SAME fault,
 * so an FMI reported for another code can never satisfy this condition.
 */
@Serializable
data class RequiredFaultCondition(
    val moduleVariantId: String? = null,
    val moduleFamily: String? = null,
    val codeSystem: FaultCodeSystem? = null,
    val canonicalCode: String,
    val acceptedFmis: Set<Int> = emptySet(),
    val acceptedStatuses: Set<FaultStatus> = setOf(FaultStatus.ACTIVE, FaultStatus.INTERMITTENT, FaultStatus.UNKNOWN)
)

@Serializable
enum class MeasurementOutcome { PASS, FAIL, NOT_TESTED, INCONCLUSIVE }

/** Structured field measurement. Outcome is never inferred from free-text notes. */
@Serializable
data class DiagnosticMeasurement(
    val specificationId: String,
    val componentId: String? = null,
    val moduleVariantId: String? = null,
    val numericValue: Double? = null,
    val unit: String? = null,
    val outcome: MeasurementOutcome,
    val conditionId: String? = null,
    val recordedAtMillis: Long = 0L,
    val technicianNotes: String? = null
)

@Serializable
enum class SafetyPriority { CRITICAL_SAFETY, ELEVATED, NORMAL }

@Serializable
data class NeedsReviewItem(val text: String, val reason: String)

@Serializable
data class UnparsedInput(val text: String)

data class ParseResult(
    val rows: List<BatchFaultRow>,
    val needsReview: List<NeedsReviewItem>,
    val unparsed: List<UnparsedInput>
)
