package com.example.core.model

import kotlinx.serialization.Serializable

/**
 * Pure Kotlin (KMP-ready) provenance and verification domain models.
 * Every technical fact in MAN Diagnostic Pro must carry explicit verification status and source metadata.
 */
@Serializable
enum class VerificationStatus {
    VERIFIED_OEM,
    VERIFIED_SUPPLIER,
    VERIFIED_WORKSHOP,
    REFERENCE_ONLY,
    UNVERIFIED,
    CONFLICTING,
    MISSING;

    fun labelAr(): String = when (this) {
        VERIFIED_OEM -> "موثق OEM (MAN)"
        VERIFIED_SUPPLIER -> "موثق من المصنّع (Bosch/ZF/WABCO)"
        VERIFIED_WORKSHOP -> "خبرة ورشة ميدانية"
        REFERENCE_ONLY -> "مرجعي عام فقط"
        UNVERIFIED -> "غير موثق"
        CONFLICTING -> "بيانات متعارضة"
        MISSING -> "غير متوفر"
    }

    fun labelEn(): String = when (this) {
        VERIFIED_OEM -> "Verified OEM (MAN)"
        VERIFIED_SUPPLIER -> "Verified Supplier"
        VERIFIED_WORKSHOP -> "Workshop Verified"
        REFERENCE_ONLY -> "Reference Only"
        UNVERIFIED -> "Unverified"
        CONFLICTING -> "Conflicting"
        MISSING -> "Missing"
    }

    fun isSafeForPinMeasurement(): Boolean =
        this == VERIFIED_OEM || this == VERIFIED_SUPPLIER
}

@Serializable
data class SourceReference(
    val sourceId: String,
    val sourceTitle: String,
    val sourceUrl: String? = null,
    val documentNumber: String? = null,
    val documentRevision: String? = null,
    val pageNumber: String? = null,
    val manufacturer: String,
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY,
    val applicableVehicleIds: List<String> = emptyList(),
    val applicableEngineIds: List<String> = emptyList(),
    val applicableModuleIds: List<String> = emptyList(),
    val verificationDate: String? = null,
    /** SHA-256 of the locally held document this reference points into. */
    val documentSha256: String? = null
)

@Serializable
enum class EvidenceConfidence {
    STRONG_EVIDENCE,
    SUPPORTED_HYPOTHESIS,
    NEEDS_VERIFICATION,
    INSUFFICIENT_INFO;

    fun labelAr(): String = when (this) {
        STRONG_EVIDENCE -> "دليل قوي"
        SUPPORTED_HYPOTHESIS -> "احتمال مدعوم"
        NEEDS_VERIFICATION -> "احتمال يحتاج إلى فحص"
        INSUFFICIENT_INFO -> "معلومات غير كافية"
    }

    fun labelEn(): String = when (this) {
        STRONG_EVIDENCE -> "Strong Evidence"
        SUPPORTED_HYPOTHESIS -> "Supported Hypothesis"
        NEEDS_VERIFICATION -> "Needs Verification"
        INSUFFICIENT_INFO -> "Insufficient Info"
    }
}

@Serializable
enum class FaultSeverity {
    CRITICAL,
    HIGH,
    MEDIUM,
    LOW,
    INFO;

    fun labelAr(): String = when (this) {
        CRITICAL -> "حرج - إيقاف فوري"
        HIGH -> "مرتفع"
        MEDIUM -> "متوسط"
        LOW -> "منخفض"
        INFO -> "معلوماتي"
    }
}

@Serializable
enum class SensorType {
    NTC,
    PTC,
    HALL_EFFECT,
    INDUCTIVE,
    ANALOG,
    DIGITAL,
    PWM,
    SENT,
    LIN,
    CAN,
    RESISTIVE,
    ACTIVE_SPEED;

    fun labelAr(): String = when (this) {
        NTC -> "مقاومة حرارية سالبة (NTC)"
        PTC -> "مقاومة حرارية موجبة (PTC)"
        HALL_EFFECT -> "تأثير هول (Hall Effect)"
        INDUCTIVE -> "حثي مغناطيسي (Inductive)"
        ANALOG -> "تماثلي (Analog)"
        DIGITAL -> "رقمي (Digital)"
        PWM -> "تعديل عرض النبضة (PWM)"
        SENT -> "إشارة SENT الرقمية"
        LIN -> "شبكة LIN"
        CAN -> "شبكة CAN"
        RESISTIVE -> "مقاومي (Resistive)"
        ACTIVE_SPEED -> "حساس سرعة نشط (Active Speed)"
    }
}

@Serializable
enum class SignalDirection {
    INPUT,
    OUTPUT,
    BIDIRECTIONAL,
    POWER,
    GROUND,
    UNKNOWN;

    fun labelAr(): String = when (this) {
        INPUT -> "دخل (Input)"
        OUTPUT -> "خرج (Output)"
        BIDIRECTIONAL -> "ثنائي الاتجاه (Bidirectional)"
        POWER -> "تغذية كهربائية (Power)"
        GROUND -> "أرضي (Ground)"
        UNKNOWN -> "غير موثق"
    }
}

@Serializable
enum class ConnectorViewType {
    MATING_FACE,
    WIRE_SIDE,
    ECU_SOCKET,
    HARNESS_CONNECTOR;

    fun labelAr(): String = when (this) {
        MATING_FACE -> "وجه التلامس (Mating Face)"
        WIRE_SIDE -> "جهة الأسلاك (Wire Side)"
        ECU_SOCKET -> "مقبس العقل (ECU Socket)"
        HARNESS_CONNECTOR -> "فيشة الضفيرة (Harness Plug)"
    }

    /**
     * Horizontally mirrors column index when viewing from opposite face (e.g., Mating Face vs Wire Side).
     */
    fun isMirroredRelativeTo(base: ConnectorViewType): Boolean {
        val baseFront = base == MATING_FACE || base == ECU_SOCKET
        val targetFront = this == MATING_FACE || this == ECU_SOCKET
        return baseFront != targetFront
    }
}

@Serializable
data class AssetMeta(
    val assetId: String,
    val relativePath: String,
    val partNumber: String? = null,
    val source: String,
    val license: String,
    val descriptionAr: String,
    val descriptionEn: String,
    val viewAngle: String? = null,
    val componentId: String? = null,
    val isIllustrativeDiagram: Boolean = true
)
