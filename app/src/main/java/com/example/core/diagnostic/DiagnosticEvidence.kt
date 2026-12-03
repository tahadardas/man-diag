package com.example.core.diagnostic

import com.example.core.model.BatchFaultRow
import com.example.core.model.DiagnosticMeasurement
import com.example.core.model.DiagnosticRule
import com.example.core.model.EvidenceConfidence
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultSeverity
import com.example.core.model.FaultStatus
import com.example.core.model.MeasurementOutcome
import com.example.core.model.MeasurementSpec
import com.example.core.model.RequiredFaultCondition
import com.example.core.model.RuleMatchMode
import com.example.core.model.SourceReference
import com.example.core.validation.TechnicalSafetyGate

/** Evaluates rule conditions so that module, code, FMI and status are all tested on the same fault. */
object RuleConditionEvaluator {

    data class Outcome(val satisfied: Boolean, val matchedRows: List<BatchFaultRow>, val historicalRows: List<BatchFaultRow>)

    /** One group per required fault; the conditions inside a group are alternatives. */
    fun conditionGroups(rule: DiagnosticRule): List<List<RequiredFaultCondition>> {
        val c = rule.condition
        if (c.requiredFaults.isNotEmpty()) return c.requiredFaults.map { listOf(it) }
        val modules: List<String?> = c.requiredModuleCodes.ifEmpty { listOf(null) }
        return c.requiredFaultCodes.map { code ->
            modules.map { module ->
                val resolved = ModuleRegistry.resolve(module)
                RequiredFaultCondition(
                    moduleVariantId = resolved?.code?.takeIf { resolved.isSpecificVariant },
                    moduleFamily = resolved?.family,
                    canonicalCode = FaultCatalogIndex.canonicalCode(code),
                    acceptedFmis = c.requiredFmis.toSet()
                )
            }
        }
    }

    fun matches(row: BatchFaultRow, condition: RequiredFaultCondition): Boolean {
        val module = ModuleRegistry.resolve(row.moduleCode)
        if (condition.moduleVariantId != null && module?.code != ModuleRegistry.resolve(condition.moduleVariantId)?.code) return false
        if (condition.moduleFamily != null && module?.family != ModuleRegistry.resolve(condition.moduleFamily)?.family) return false
        if (condition.codeSystem != null && row.codeSystem != null && row.codeSystem != condition.codeSystem) return false
        if (FaultCatalogIndex.canonicalCode(row.rawCode) != FaultCatalogIndex.canonicalCode(condition.canonicalCode)) return false
        return condition.acceptedFmis.isEmpty() || row.fmi in condition.acceptedFmis
    }

    fun evaluate(rule: DiagnosticRule, rows: List<BatchFaultRow>): Outcome {
        val groups = conditionGroups(rule)
        val current = linkedSetOf<BatchFaultRow>()
        val historical = linkedSetOf<BatchFaultRow>()
        var satisfiedGroups = 0
        groups.forEach { alternatives ->
            val hits = rows.filter { row -> alternatives.any { matches(row, it) } }
            val eligible = hits.filter { row -> alternatives.any { matches(row, it) && row.status in it.acceptedStatuses } }
            if (eligible.isNotEmpty()) satisfiedGroups++
            current.addAll(eligible)
            historical.addAll(hits - eligible.toSet())
        }
        val needed = when (rule.condition.matchMode) {
            RuleMatchMode.MATCH_ALL -> groups.size
            RuleMatchMode.MATCH_ANY -> rule.condition.minMatchingCodes.coerceAtLeast(1)
        }
        return Outcome(groups.isNotEmpty() && satisfiedGroups >= needed, current.toList(), historical.toList())
    }
}

/** Judges structured measurements against documented specifications. Notes are never parsed. */
class MeasurementEvaluator(specs: List<MeasurementSpec>, private val sources: List<SourceReference>) {

    private val byId = specs.associateBy { it.id }

    data class Verdict(val outcome: MeasurementOutcome, val documented: Boolean, val reasonAr: String)

    fun judge(m: DiagnosticMeasurement): Verdict {
        val spec = byId[m.specificationId]
            ?: return Verdict(m.outcome, false, "لا توجد مواصفة مسجلة (${m.specificationId}).")
        val documented = TechnicalSafetyGate.evaluateSpec(spec, sources).allowed
        if (m.outcome == MeasurementOutcome.NOT_TESTED) return Verdict(m.outcome, documented, "لم يُنفذ القياس.")
        if (spec.conditionId != null && m.conditionId != spec.conditionId) {
            return Verdict(MeasurementOutcome.INCONCLUSIVE, documented, "شروط القياس لا تطابق شروط المواصفة.")
        }
        val value = m.numericValue ?: return Verdict(m.outcome, documented, "نتيجة مسجلة دون قيمة رقمية.")
        if (!value.isFinite() || !m.unit.orEmpty().trim().equals(spec.unit.trim(), ignoreCase = true)) {
            return Verdict(MeasurementOutcome.INCONCLUSIVE, documented, "القيمة أو وحدة القياس غير متوافقة مع المواصفة.")
        }
        if (spec.minExpected == null && spec.maxExpected == null) {
            return Verdict(MeasurementOutcome.INCONCLUSIVE, documented, "المواصفة بلا حدود رقمية.")
        }
        val inside = (spec.minExpected == null || value >= spec.minExpected) &&
            (spec.maxExpected == null || value <= spec.maxExpected)
        return Verdict(
            if (inside) MeasurementOutcome.PASS else MeasurementOutcome.FAIL,
            documented,
            "القيمة $value ${spec.unit} ${if (inside) "ضمن" else "خارج"} المجال."
        )
    }

    fun confidence(
        rule: DiagnosticRule,
        measurements: List<DiagnosticMeasurement>,
        hasActiveFault: Boolean,
        trace: MutableList<String>
    ): EvidenceConfidence {
        // Without a documented failed measurement nothing can exceed "supported".
        var level = if (rule.confidence == EvidenceConfidence.STRONG_EVIDENCE) EvidenceConfidence.SUPPORTED_HYPOTHESIS else rule.confidence
        if (!hasActiveFault && level.ordinal < EvidenceConfidence.NEEDS_VERIFICATION.ordinal) {
            level = EvidenceConfidence.NEEDS_VERIFICATION
            trace.add("لا يوجد عطل بحالة نشطة مؤكدة ضمن هذه القاعدة.")
        }
        val relevant = measurements.filter { it.specificationId in rule.supportingSpecIds }
        if (relevant.isEmpty()) return level
        val verdicts = relevant.map { it to judge(it) }
        verdicts.forEach { (m, v) -> trace.add("قياس ${m.specificationId}: ${v.outcome} — ${v.reasonAr}") }
        val failed = verdicts.filter { it.second.outcome == MeasurementOutcome.FAIL }
        val passed = verdicts.filter { it.second.outcome == MeasurementOutcome.PASS }
        return when {
            failed.isNotEmpty() && passed.isNotEmpty() -> {
                trace.add("أدلة قياس متعارضة؛ أعد القياس.")
                EvidenceConfidence.NEEDS_VERIFICATION
            }
            failed.any { it.second.documented } && hasActiveFault -> EvidenceConfidence.STRONG_EVIDENCE
            failed.isNotEmpty() -> level
            passed.isNotEmpty() -> EvidenceConfidence.NEEDS_VERIFICATION
            else -> level
        }
    }
}

/** Danger of continuing to operate, kept separate from diagnostic confidence. 0 is most urgent. */
object SafetyPriority {

    private val brakeAndSteeringFamilies = setOf("EBS", "EBS5", "ABS", "ESP")
    private val criticalWords = listOf(
        "brake", "steering", "oil pressure", "fuel leak", "leakage", "فرامل", "توجيه", "ضغط الزيت", "تسريب"
    )
    private val advisoryOnly = 9

    fun of(row: BatchFaultRow, entry: FaultCodeEntry?): Int {
        val family = ModuleRegistry.resolve(row.moduleCode)?.family
        val text = "${entry?.titleEn.orEmpty()} ${entry?.titleAr.orEmpty()}".lowercase()
        return when {
            row.status == FaultStatus.STORED -> advisoryOnly - 1
            family in brakeAndSteeringFamilies -> 0
            criticalWords.any { text.contains(it) } -> 0
            entry?.severity == FaultSeverity.CRITICAL -> 1
            entry?.severity == FaultSeverity.HIGH -> 2
            entry != null -> 3
            else -> advisoryOnly
        }
    }

    fun adviceAr(row: BatchFaultRow, entry: FaultCodeEntry?): String {
        val name = "${row.moduleCode} ${row.rawCode}${row.fmi?.let { " FMI $it" }.orEmpty()}"
        val title = entry?.titleAr ?: "تعريف غير متوفر"
        return "أولوية سلامة: $name — $title. تحقق من سلامة تشغيل المركبة قبل متابعة التشخيص."
    }
}
