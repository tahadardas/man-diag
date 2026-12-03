package com.example.core.model

import kotlinx.serialization.Serializable

/** Everything known about the vehicle and ECU that may restrict which definition applies. */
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
        EXACT_VARIANT_AND_FMI -> "مطابقة تامة (الوحدة + FMI)"
        EXACT_VARIANT_GENERIC_FMI -> "تعريف عام للكود (بدون FMI)"
        FAMILY_REFERENCE_ONLY -> "مرجع على مستوى عائلة الوحدة"
        AMBIGUOUS -> "ملتبس — يلزم تحديد الوحدة/الإصدار/FMI"
        FMI_MISMATCH -> "FMI غير مطابق — تعريف المكوّن فقط"
        CONTEXT_MISMATCH -> "لا ينطبق على هذه المركبة/الوحدة"
        NOT_FOUND -> "غير موجود في القاعدة"
    }
}

data class FaultMatchResult(
    val quality: FaultMatchQuality,
    /** Non-null only when a single definition may be treated as describing this fault. */
    val exactMatch: FaultCodeEntry?,
    val candidates: List<FaultCodeEntry>,
    val warnings: List<String>,
    /** True only when FMI-specific diagnostic procedures of [exactMatch] may be activated. */
    val diagnosticAllowed: Boolean
) {
    /** A definition that can be shown as a title: the match, or the only candidate. */
    val displayEntry: FaultCodeEntry?
        get() = exactMatch ?: candidates.singleOrNull()?.takeIf { quality != FaultMatchQuality.CONTEXT_MISMATCH }

    companion object {
        val NOT_FOUND = FaultMatchResult(FaultMatchQuality.NOT_FOUND, null, emptyList(), emptyList(), false)
    }
}

/** Composite identity used for every diagnostic decision; a bare code number is never enough. */
data class FaultIdentity(
    val moduleVariantId: String?,
    val codeSystem: FaultCodeSystem,
    val canonicalCode: String,
    val fmi: Int?
)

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
enum class RuleMatchMode { MATCH_ANY, MATCH_ALL }

@Serializable
enum class MeasurementOutcome {
    PASS,
    FAIL,
    NOT_TESTED,
    INCONCLUSIVE
}

/** A structured field measurement. Outcomes are never inferred from free-text notes. */
@Serializable
data class DiagnosticMeasurement(
    val specificationId: String,
    val componentId: String? = null,
    val moduleVariantId: String? = null,
    val numericValue: Double? = null,
    val unit: String? = null,
    val outcome: MeasurementOutcome = MeasurementOutcome.INCONCLUSIVE,
    val conditionId: String? = null,
    val recordedAtMillis: Long = 0L,
    val technicianNotes: String? = null
)

/** A token that may be a fault code or a measurement/date/etc; the technician decides. */
data class NeedsReviewItem(val lineNumber: Int, val token: String, val line: String, val reasonAr: String)

/** A line the parser could not interpret; kept so that nothing pasted is silently lost. */
data class UnparsedInput(val lineNumber: Int, val line: String)

data class ParseResult(
    val rows: List<BatchFaultRow>,
    val needsReview: List<NeedsReviewItem>,
    val unparsed: List<UnparsedInput>
)
