package com.example.core.validation

import com.example.core.model.ConnectorSpec
import com.example.core.model.ControlUnitVariant
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.MeasurementSpec
import com.example.core.model.PinSpec
import com.example.core.model.SourceReference
import com.example.core.model.VerificationStatus

/** What the technician has actually confirmed about the unit on the bench. */
data class GateContext(
    val ecuVariantId: String? = null,
    val hardwarePartNumber: String? = null,
    val engineVariantId: String? = null
)

data class SafetyDecision(val allowed: Boolean, val missingAr: List<String>) {
    companion object {
        const val REFERENCE_NOTICE_AR =
            "معلومات مرجعية فقط — إجراء القياس المحدد غير مفعّل لعدم اكتمال التوثيق."

        fun of(missing: List<String>) = SafetyDecision(missing.isEmpty(), missing)
    }
}

/**
 * The single place that decides whether technical data may be presented as an approved
 * measurement instruction. UI, reports, diagnostic trees and the rule engine all ask here.
 */
object TechnicalSafetyGate {

    private val pagePattern = Regex("^(?:pp?\\.?\\s*)?[0-9]+(?:\\s*[-–]\\s*[0-9]+)?$", RegexOption.IGNORE_CASE)
    private val sha256Pattern = Regex("^[0-9a-fA-F]{64}$")

    /**
     * A reference can back a specific technical value only if it names a document, a revision and
     * a page, and the document can be retrieved. A vendor home page proves nothing.
     */
    fun isVerifiableSource(source: SourceReference): Boolean {
        if (source.documentNumber.isNullOrBlank() || source.documentRevision.isNullOrBlank()) return false
        if (!pagePattern.matches(source.pageNumber?.trim().orEmpty())) return false
        if (source.documentSha256?.let { sha256Pattern.matches(it) } == true) return true
        val url = source.sourceUrl?.trim().orEmpty()
        val path = url.substringAfter("://", "").substringAfter('/', "").trim('/')
        return url.startsWith("https://") && path.isNotEmpty()
    }

    fun verifiableSourceIds(sources: List<SourceReference>): Set<String> =
        sources.filter { isVerifiableSource(it) && it.verificationStatus.isSafeForPinMeasurement() }
            .map { it.sourceId }.toSet()

    fun hasVerifiedBacking(status: VerificationStatus, refs: List<String>, verifiable: Set<String>): Boolean =
        status.isSafeForPinMeasurement() && refs.any { it in verifiable }

    fun evaluatePin(
        pin: PinSpec,
        connector: ConnectorSpec,
        unit: ControlUnitVariant?,
        sources: List<SourceReference>,
        context: GateContext
    ): SafetyDecision {
        val missing = mutableListOf<String>()
        val verifiable = verifiableSourceIds(sources)

        if (pin.verificationStatus == VerificationStatus.CONFLICTING) missing.add("بيانات الطرف متعارضة بين المصادر.")
        else if (!pin.verificationStatus.isSafeForPinMeasurement()) missing.add("الطرف غير موثق من OEM أو المصنّع.")

        val parts = unit?.let { it.manOemPartNumbers + it.supplierPartNumbers }.orEmpty()
            .map { normalizePart(it) }.filter { isExactPart(it) }.toSet()
        val selected = context.hardwarePartNumber?.let { normalizePart(it) }.orEmpty()
        when {
            parts.isEmpty() -> missing.add("رقم قطعة الوحدة غير موثق.")
            selected.isEmpty() -> missing.add("لم يتم تأكيد رقم قطعة العقل المركّب على الشاحنة.")
            selected !in parts -> missing.add("رقم قطعة العقل المُدخل لا يطابق هذا الإصدار.")
        }
        if (unit == null || connector.moduleVariantId != unit.id ||
            (pin.moduleVariantId != null && pin.moduleVariantId != unit.id) ||
            (context.ecuVariantId != null && context.ecuVariantId != connector.moduleVariantId)
        ) missing.add("إصدار وحدة التحكم غير مطابق.")
        if (connector.name.isBlank() || (pin.connectorId != null && pin.connectorId != connector.id)) missing.add("اسم الفيشة غير محدد.")
        if (pin.pinNumber.isNullOrBlank()) missing.add("رقم الطرف غير محدد.")
        if (pin.connectorView == null) missing.add("اتجاه النظر إلى الفيشة غير موثق.")
        if (pin.referencePointAr.isNullOrBlank()) missing.add("نقطة القياس المرجعية غير موثقة (لا يُفترض أرضي البطارية).")
        if (pin.ignitionStateAr.isNullOrBlank()) missing.add("حالة الكونتاك غير محددة.")
        if (pin.engineStateAr.isNullOrBlank()) missing.add("حالة المحرك غير محددة.")
        if (pin.connectorStateAr.isNullOrBlank()) missing.add("حالة الفيشة (موصولة/مفصولة) غير محددة.")
        if (pin.sourceRefs.none { it in verifiable }) missing.add("لا يوجد مصدر فني يمكن التحقق منه (وثيقة + إصدار + صفحة).")
        return SafetyDecision.of(missing)
    }

    fun evaluateSpec(spec: MeasurementSpec, sources: List<SourceReference>): SafetyDecision {
        val missing = mutableListOf<String>()
        if (!spec.verificationStatus.isSafeForPinMeasurement()) missing.add("المواصفة غير موثقة.")
        if (spec.sourceRefs.none { it in verifiableSourceIds(sources) }) missing.add("لا يوجد مصدر يمكن التحقق منه.")
        if (spec.minExpected == null && spec.maxExpected == null) missing.add("لا توجد حدود رقمية.")
        if (spec.unit.isBlank()) missing.add("وحدة القياس غير محددة.")
        if (spec.conditionAr.isBlank()) missing.add("شروط القياس غير محددة.")
        if (spec.referencePointAr.isNullOrBlank()) missing.add("نقطة القياس المرجعية غير محددة.")
        return SafetyDecision.of(missing)
    }

    fun evaluateResistanceMeasurement(circuitPowered: Boolean): SafetyDecision = SafetyDecision.of(
        if (circuitPowered) listOf("يُمنع قياس المقاومة على دائرة مزودة بالطاقة.") else emptyList()
    )

    private val defeatMarkers = listOf(
        "تعطيل الفرامل", "تعطيل نظام الفرامل", "تعطيل abs", "تعطيل ebs", "الغاء الادبلو", "إلغاء الأدبلو",
        "الغاء الـ scr", "إلغاء نظام scr", "تعطيل scr", "الغاء dpf", "إلغاء فلتر", "الغاء egr", "إلغاء egr",
        "adblue emulator", "scr delete", "dpf delete", "egr delete", "disable abs", "disable ebs", "bypass immobil"
    )

    /** Rejects instructions that defeat braking, emissions or protection systems. */
    fun containsDefeatInstruction(text: String): Boolean {
        val lower = text.lowercase()
        return defeatMarkers.any { lower.contains(it) }
    }

    fun injectionWarningAr(): String =
        "لا تحقن أي جهد خارجي في عقل أو حساس قبل تحديده برقم القطعة ومخططه الموثق."

    fun ecuCondemnationNoticeAr(): String =
        "سلامة التغذية و CAN لا تثبت وحدها تلف العقل؛ يلزم فحص المداخل والمخارج بجهاز متخصص."

    /**
     * Removes unjustified verification claims: OEM / supplier status survives only when the record
     * cites a verifiable source. Applied to every bundle before it is used.
     */
    fun enforceProvenance(bundle: KnowledgeBaseBundle): KnowledgeBaseBundle {
        val ok = verifiableSourceIds(bundle.sources)
        fun fix(status: VerificationStatus, refs: List<String>) =
            if (status.isSafeForPinMeasurement() && refs.none { it in ok }) VerificationStatus.REFERENCE_ONLY else status
        return bundle.copy(
            sources = bundle.sources.map {
                if (it.verificationStatus.isSafeForPinMeasurement() && !isVerifiableSource(it)) {
                    it.copy(verificationStatus = VerificationStatus.REFERENCE_ONLY)
                } else it
            },
            faultCodes = bundle.faultCodes.map { it.copy(verificationStatus = fix(it.verificationStatus, it.sourceRefs)) },
            sensors = bundle.sensors.map { s ->
                s.copy(
                    verificationStatus = fix(s.verificationStatus, s.sourceRefs),
                    pins = s.pins.map { it.copy(verificationStatus = fix(it.verificationStatus, s.sourceRefs)) }
                )
            },
            controlUnits = bundle.controlUnits.map { u ->
                u.copy(
                    verificationStatus = fix(u.verificationStatus, u.sourceRefs),
                    testSteps = u.testSteps.map { it.copy(verificationStatus = fix(it.verificationStatus, u.sourceRefs)) }
                )
            },
            connectors = bundle.connectors.map { c ->
                c.copy(
                    verificationStatus = fix(c.verificationStatus, c.sourceRefs),
                    pins = c.pins.map { it.copy(verificationStatus = fix(it.verificationStatus, it.sourceRefs)) }
                )
            },
            diagnosticRules = bundle.diagnosticRules.map { it.copy(verificationStatus = fix(it.verificationStatus, it.sourceRefs)) },
            diagnosticTrees = bundle.diagnosticTrees.map { t ->
                t.copy(
                    verificationStatus = fix(t.verificationStatus, t.sourceRefs),
                    nodes = t.nodes.map { it.copy(verificationStatus = fix(it.verificationStatus, t.sourceRefs)) }
                )
            },
            symptoms = bundle.symptoms.map { it.copy(verificationStatus = fix(it.verificationStatus, it.sourceRefs)) },
            diagrams = bundle.diagrams.map { d ->
                d.copy(
                    verificationStatus = fix(d.verificationStatus, d.sourceRefs),
                    nodes = d.nodes.map { it.copy(verificationStatus = fix(it.verificationStatus, d.sourceRefs)) },
                    edges = d.edges.map { it.copy(verificationStatus = fix(it.verificationStatus, it.sourceRefs.ifEmpty { d.sourceRefs })) }
                )
            },
            measurementSpecs = bundle.measurementSpecs.map { it.copy(verificationStatus = fix(it.verificationStatus, it.sourceRefs)) }
        )
    }

    private fun normalizePart(part: String) = part.uppercase().replace(Regex("[\\s.\\-]"), "")

    /** "81.25806-7xxx" or free text is a family placeholder, not a part number. */
    private fun isExactPart(normalized: String) =
        normalized.length in 8..14 && !normalized.contains('X') && normalized.all { it.isLetterOrDigit() && it.code < 128 }
}
