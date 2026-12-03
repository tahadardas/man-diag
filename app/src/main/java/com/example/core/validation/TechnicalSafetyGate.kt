package com.example.core.validation

import com.example.core.model.ConnectorViewType
import com.example.core.model.PinSpec
import com.example.core.model.VerificationStatus

enum class KeyState { OFF, IGNITION_ON, CRANKING }
enum class EngineState { STOPPED, IDLE, LOADED }
enum class ConnectorState { CONNECTED, DISCONNECTED }
enum class MeasurementMode { VOLTAGE, RESISTANCE, CONTINUITY, CURRENT, FREQUENCY_DUTY, EXTERNAL_VOLTAGE_INJECTION }

enum class GateRequirement(val labelAr: String) {
    PART_NUMBER("رقم القطعة"),
    ECU_VARIANT("إصدار الوحدة"),
    CONNECTOR_NAME("اسم الفيشة"),
    PIN_NUMBER("رقم الطرف"),
    VIEW_DIRECTION("اتجاه النظر إلى الفيشة"),
    REFERENCE_POINT("نقطة القياس المرجعية"),
    KEY_STATE("حالة الكونتاك"),
    ENGINE_STATE("حالة المحرك"),
    CONNECTOR_STATE("حالة الفيشة (متصلة/مفصولة)"),
    VERIFIABLE_SOURCE("مصدر فني قابل للتحقق")
}

data class PinMeasurementRequest(
    val partNumber: String? = null,
    val ecuVariantId: String? = null,
    val connectorName: String? = null,
    val pinNumber: String? = null,
    val viewDirection: ConnectorViewType? = null,
    val measurementReference: String? = null,
    val keyState: KeyState? = null,
    val engineState: EngineState? = null,
    val connectorState: ConnectorState? = null,
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.MISSING,
    val mode: MeasurementMode = MeasurementMode.VOLTAGE,
    /** True when the circuit is energised (key on / connected to a live supply). */
    val circuitEnergised: Boolean? = null
)

sealed class GateDecision {
    /** Specific measurement instruction may be shown as approved. */
    data class Allowed(val warningsAr: List<String> = emptyList()) : GateDecision()
    /** Show reference information only; do NOT enable the specific measurement step. */
    data class ReferenceOnly(val missing: List<GateRequirement>, val reasonAr: String) : GateDecision()
    /** Never show this action. */
    data class Blocked(val reasonAr: String) : GateDecision()
}

/**
 * Central technical safety gate used by Pinout, Sensor details, ECU tests, Diagnostic trees,
 * Multimeter Academy, Reports, Wiring Explorer and the Rule Engine.
 */
object TechnicalSafetyGate {

    fun evaluate(req: PinMeasurementRequest, verifiableSourceIds: Set<String>? = null): GateDecision {
        if (req.mode == MeasurementMode.EXTERNAL_VOLTAGE_INJECTION) {
            return GateDecision.Blocked("يُمنع حقن أي جهد خارجي في ECU أو حساس أو دائرة غير موثقة.")
        }
        if ((req.mode == MeasurementMode.RESISTANCE || req.mode == MeasurementMode.CONTINUITY) &&
            (req.circuitEnergised == true || req.keyState == KeyState.IGNITION_ON || req.keyState == KeyState.CRANKING)
        ) {
            return GateDecision.Blocked("يُمنع قياس المقاومة/الاستمرارية على دائرة مزودة بالطاقة — أطفئ الكونتاك وافصل البطارية أولاً.")
        }
        val missing = buildList {
            if (req.partNumber.isNullOrBlank()) add(GateRequirement.PART_NUMBER)
            if (req.ecuVariantId.isNullOrBlank()) add(GateRequirement.ECU_VARIANT)
            if (req.connectorName.isNullOrBlank()) add(GateRequirement.CONNECTOR_NAME)
            if (req.pinNumber.isNullOrBlank()) add(GateRequirement.PIN_NUMBER)
            if (req.viewDirection == null) add(GateRequirement.VIEW_DIRECTION)
            if (req.measurementReference.isNullOrBlank()) add(GateRequirement.REFERENCE_POINT)
            if (req.keyState == null) add(GateRequirement.KEY_STATE)
            if (req.engineState == null) add(GateRequirement.ENGINE_STATE)
            if (req.connectorState == null) add(GateRequirement.CONNECTOR_STATE)
            val sourceOk = req.verificationStatus.isSafeForPinMeasurement() && req.sourceRefs.isNotEmpty() &&
                (verifiableSourceIds == null || req.sourceRefs.any { it in verifiableSourceIds })
            if (!sourceOk) add(GateRequirement.VERIFIABLE_SOURCE)
        }
        if (missing.isNotEmpty()) {
            return GateDecision.ReferenceOnly(
                missing,
                "معلومات مرجعية فقط — ينقص: ${missing.joinToString("، ") { it.labelAr }}. لا تُعرض تعليمات قياس معتمدة."
            )
        }
        val warnings = mutableListOf<String>()
        if (req.mode == MeasurementMode.CURRENT) warnings.add("قياس التيار يتطلب توصيلاً تسلسلياً ضمن حدود الأفوميتر؛ لا تقِسه على دوائر الفرامل.")
        return GateDecision.Allowed(warnings)
    }

    /**
     * Reference point for a pin or null. NEVER defaults to "battery ground": many sensor grounds are
     * electronic reference grounds, and measuring against battery ground gives wrong conclusions.
     */
    fun resolveReferencePoint(pin: PinSpec): String? = pin.referencePointAr?.takeIf { it.isNotBlank() }

    /** Pin-specific instructions (expected voltage, multimeter steps) may be shown as approved only if this is true. */
    fun pinInstructionsApproved(pin: PinSpec, verifiableSourceIds: Set<String>? = null): Boolean =
        pin.verificationStatus.isSafeForPinMeasurement() &&
            !pin.pinNumber.isNullOrBlank() &&
            !pin.connectorId.isNullOrBlank() &&
            !pin.moduleVariantId.isNullOrBlank() &&
            resolveReferencePoint(pin) != null &&
            pin.sourceRefs.isNotEmpty() &&
            (verifiableSourceIds == null || pin.sourceRefs.any { it in verifiableSourceIds })

    enum class EcuEvidence { SUPPLY_OK, GROUND_OK, COMMUNICATION_OK, INPUTS_OUTPUTS_VERIFIED, SENSORS_AND_HARNESS_RULED_OUT, MANUFACTURER_TOOL_CONFIRMATION }

    /** An ECU may be called faulty only after power/ground/CAN AND IO/harness AND tool confirmation. */
    fun ecuFailureConclusionAllowed(evidence: Set<EcuEvidence>): Boolean =
        evidence.containsAll(
            setOf(
                EcuEvidence.SUPPLY_OK, EcuEvidence.GROUND_OK, EcuEvidence.COMMUNICATION_OK,
                EcuEvidence.INPUTS_OUTPUTS_VERIFIED, EcuEvidence.SENSORS_AND_HARNESS_RULED_OUT,
                EcuEvidence.MANUFACTURER_TOOL_CONFIRMATION
            )
        )

    private val actionWords = "(تعطيل|ايقاف|إيقاف|الغاء|إلغاء|تجاوز|تخطي|فصل\\s*الحماية|bypass|disable|delete|defeat|remove|override|cheat|emulat)"
    private val targetWords = "(EBS|ABS|ESP|فرامل|مكابح|brake|EGR|DPF|SCR|AdBlue|ادبلو|أدبلو|DEF|انبعاث|emission|NOx|حماية\\s*المحرك|limp|torque\\s*limit|speed\\s*limiter)"
    private val forbiddenRegex = Regex("$actionWords.{0,40}$targetWords|$targetWords.{0,40}$actionWords", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /** True if the text instructs disabling brakes, emissions systems or protections. */
    fun containsForbiddenProcedure(text: String): Boolean = forbiddenRegex.containsMatchIn(text)
}
