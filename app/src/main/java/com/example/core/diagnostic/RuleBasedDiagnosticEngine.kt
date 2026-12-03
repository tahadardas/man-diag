package com.example.core.diagnostic

import com.example.core.ai.DiagnosticAssistantProvider
import com.example.core.ai.DiagnosticContext
import com.example.core.common.TextNormalizer
import com.example.core.diagnostic.FaultCodeParser.forRow
import com.example.core.model.FaultIdentity
import com.example.core.model.FaultMatchResult
import com.example.core.model.MeasurementSpec
import com.example.core.model.SourceReference
import com.example.core.model.UnresolvedFault
import com.example.core.wiring.CircuitContext
import com.example.core.wiring.SharedCircuitKind
import com.example.core.model.BatchFaultRow
import com.example.core.model.DiagnosticAnalysisResult
import com.example.core.model.DiagnosticHypothesis
import com.example.core.model.DiagnosticRule
import com.example.core.model.EvidenceConfidence
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultSeverity
import com.example.core.model.FaultStatus
import com.example.core.model.SensorSpec
import com.example.core.model.WiringDiagram
import com.example.core.model.WorkshopKnowledgeEntry
import com.example.core.wiring.WiringGraphTracer

/**
 * Section 17 & 30: Production Offline Kotlin Rule-Based Diagnostic Engine.
 * Executes deterministic 12-step fault correlation with ZERO AI/LLM calls,
 * ZERO fabricated probability percentages, and strict diagram verification for shared circuits.
 */
class RuleBasedDiagnosticProvider(
    private val faultCatalog: () -> List<FaultCodeEntry>,
    private val rulesCatalog: () -> List<DiagnosticRule>,
    private val sensorsCatalog: () -> List<SensorSpec>,
    private val diagramsCatalog: () -> List<WiringDiagram>,
    private val workshopCasesCatalog: () -> List<WorkshopKnowledgeEntry>,
    private val wiringTracer: WiringGraphTracer = WiringGraphTracer(),
    private val sourcesCatalog: () -> List<SourceReference> = { emptyList() },
    private val specsCatalog: () -> List<MeasurementSpec> = { emptyList() },
    private val indexProvider: (List<FaultCodeEntry>) -> FaultCatalogIndex = { FaultCatalogIndex(it) }
) : DiagnosticAssistantProvider {

    override val providerName: String = "MAN Rule-Based Deterministic Engine v2.0"
    override val isOfflineDeterministic: Boolean = true

    private class Evaluated(val row: BatchFaultRow, val match: FaultMatchResult) {
        val entry: FaultCodeEntry? get() = match.displayEntry
        val identity: FaultIdentity = entry?.let { FaultCatalogIndex.identityOf(it, row.moduleCode, row.fmi) }
            ?: rowIdentity(row)
        val safety: Int = SafetyPriority.of(row, entry)
    }

    override fun analyze(context: DiagnosticContext): DiagnosticAnalysisResult {
        val startNs = System.nanoTime()
        val catalog = faultCatalog()
        val index = indexProvider(catalog)
        val sensors = sensorsCatalog()
        val sources = sourcesCatalog()
        val evaluator = MeasurementEvaluator(specsCatalog(), sources)

        val vehicleSummary = buildString {
            append(context.truckFamily ?: "غير محدد")
            context.engineCode?.takeIf { it.isNotBlank() }?.let { append(" | محرك: $it") }
            context.ecuVariantCode?.takeIf { it.isNotBlank() }?.let { append(" | وحدة: $it") }
        }
        val lookup = context.lookup.copy(
            truckFamilyId = context.lookup.truckFamilyId ?: context.truckFamily,
            vehicleGenerationId = context.lookup.vehicleGenerationId ?: context.truckGeneration ?: context.truckFamily,
            engineVariantId = context.lookup.engineVariantId ?: context.engineCode,
            moduleVariantId = context.lookup.moduleVariantId ?: context.ecuVariantCode
        )

        // Step 1: identify every reported fault; unknown codes are preserved, never interpreted.
        val evaluated = mutableListOf<Evaluated>()
        val seen = mutableSetOf<FaultIdentity>()
        var duplicates = 0
        for (row in context.faults) {
            if (row.rawCode.isBlank()) continue
            if (!seen.add(rowIdentity(row))) {
                duplicates++
                continue
            }
            evaluated.add(Evaluated(row, index.lookup(row.rawCode, row.fmi, lookup.forRow(row.moduleCode, row.codeSystem))))
        }
        val unknownRows = evaluated.filter { it.match.candidates.isEmpty() }.map { it.row.copy(isUnknown = true) }
        val known = evaluated.filter { it.entry != null }
        val unresolved = evaluated.filter { it.match.candidates.isNotEmpty() && !it.match.diagnosticAllowed }
            .map { UnresolvedFault(it.row, it.match.quality, it.match.warnings) }
        val rows = evaluated.map { it.row }
        val historical = rows.filter { it.status == FaultStatus.STORED }

        // Step 2: safety plan, ordered by danger only.
        val safetyPlan = evaluated.filter { it.safety <= 2 }.sortedBy { it.safety }
            .map { SafetyPriority.adviceAr(it.row, it.entry) }
        val safetyAdvisories = linkedSetOf<String>()
        if (rows.any { ModuleRegistry.resolve(it.moduleCode)?.family in setOf("EBS", "EBS5", "ABS") }) {
            safetyAdvisories.add("تنبيه سلامة (EBS/ABS): أنظمة الفرامل حرجة للسلامة؛ يُمنع حقن جهد خارجي أو فصل الحساسات أثناء تشغيل الكونتاك دون تطبيق إجراءات MAN المعتمدة.")
        }
        if (rows.any { isHighPressureFuel(it) }) {
            safetyAdvisories.add("تحذير ضغط عالٍ (Common Rail): لا تفك أي مواسير ضغط عالٍ والمحرك يعمل أو قبل هبوط الضغط بالكامل حسب إجراء MAN.")
        }
        if (unknownRows.isNotEmpty()) {
            safetyAdvisories.add("يوجد ${unknownRows.size} كود غير مسجل في قاعدة المعرفة الحالية — لم يتم توليد أي تفسير تخميني لها.")
        }
        if (unresolved.isNotEmpty()) {
            safetyAdvisories.add("${unresolved.size} كود يحتاج تحديد الوحدة/الإصدار/FMI قبل تفعيل إجراءات التشخيص الخاصة به.")
        }

        // Step 3: shared circuit, proven at pin level or explicitly labelled as a hypothesis.
        val linkedSensorIds = known.filter { it.row.status != FaultStatus.STORED && it.match.diagnosticAllowed }
            .flatMap { it.entry!!.relatedSensorIds }.toSet()
        val circuit = wiringTracer.findSharedCircuit(
            diagramsCatalog(), linkedSensorIds,
            CircuitContext(lookup.engineVariantId, lookup.vehicleGenerationId, ecuId(lookup.moduleVariantId)),
            sources
        )
        val verifiedCircuit = circuit?.takeIf { it.kind == SharedCircuitKind.VERIFIED_SHARED_CIRCUIT }

        val hypotheses = mutableListOf<DiagnosticHypothesis>()
        val missingMeasurements = linkedSetOf<String>()
        val covered = mutableSetOf<FaultIdentity>()

        // Step 4: declarative rules, driven by current (non-stored) faults only.
        for (rule in rulesCatalog()) {
            val outcome = RuleConditionEvaluator.evaluate(rule, rows)
            if (!outcome.satisfied) continue
            val cond = rule.condition
            if (cond.requiresVerifiedSharedCircuit &&
                (verifiedCircuit == null || (cond.sharedCircuitId != null && verifiedCircuit.circuitGroupId != cond.sharedCircuitId))
            ) continue

            val matched = evaluated.filter { it.row in outcome.matchedRows }
            val trace = mutableListOf(
                "تطابق ${matched.size} عطل مع القاعدة (${rule.ruleId}): ${matched.joinToString { label(it.row) }}",
                "فئة التحليل: ${rule.category}",
                "توثيق القاعدة: ${rule.verificationStatus.labelAr()}"
            )
            val confidence = evaluator.confidence(
                rule, context.measurements, matched.any { it.row.status == FaultStatus.ACTIVE }, trace
            )
            if (outcome.historicalRows.isNotEmpty()) {
                trace.add("دليل تاريخي منفصل (مخزن): ${outcome.historicalRows.joinToString { label(it) }}")
            }
            if (cond.requiresVerifiedSharedCircuit && verifiedCircuit != null) {
                trace.add("دائرة مشتركة مثبتة (${verifiedCircuit.circuitGroupId}) من المخطط: ${verifiedCircuit.diagram.titleAr}")
            }
            val secondary = evaluated.filter { e ->
                e.row.status != FaultStatus.STORED && e !in matched &&
                    rule.secondaryConsequenceCodes.any { sameCode(it, e.row) } &&
                    (cond.requiredModuleCodes.isEmpty() || cond.requiredModuleCodes.any { sameFamily(it, e.row) })
            }
            val primary = matched.filterNot { m -> rule.secondaryConsequenceCodes.any { sameCode(it, m.row) } && matched.size > 1 }
                .ifEmpty { matched }
            val consequences = (secondary + (matched - primary.toSet()))
            if (consequences.isNotEmpty()) trace.add("أكواد تابعة محتملة: ${consequences.joinToString { label(it.row) }}")

            covered.addAll((matched + secondary).map { it.identity })
            val safety = (matched + secondary).minOfOrNull { it.safety } ?: 9
            hypotheses.add(
                DiagnosticHypothesis(
                    id = "hyp_${rule.ruleId}",
                    titleAr = rule.titleAr,
                    category = rule.category,
                    confidence = confidence,
                    severity = rule.severity,
                    rootCauseExplanationAr = rule.explanationAr,
                    primaryCodes = primary.map { it.row.rawCode },
                    secondaryCodes = consequences.map { it.row.rawCode },
                    matchedRuleId = rule.ruleId,
                    verifiedSharedCircuitId = verifiedCircuit?.circuitGroupId?.takeIf { cond.requiresVerifiedSharedCircuit },
                    lowCostChecksFirstAr = rule.lowCostChecksFirstAr,
                    requiredMeasurementsAr = rule.requiredMeasurementsAr,
                    reasoningTraceAr = trace,
                    sourceRefs = rule.sourceRefs,
                    safetyPriority = safety
                )
            )
            missingMeasurements.addAll(rule.requiredMeasurementsAr)
        }

        if (circuit != null && hypotheses.none { it.verifiedSharedCircuitId == circuit.circuitGroupId }) {
            val proven = circuit.kind == SharedCircuitKind.VERIFIED_SHARED_CIRCUIT
            val names = sensors.filter { it.id in linkedSensorIds }.map { it.nameAr }
            val related = known.filter { e -> e.entry!!.relatedSensorIds.any { it in linkedSensorIds } }
            hypotheses.add(
                DiagnosticHypothesis(
                    id = "hyp_shared_${circuit.diagram.id}_${circuit.circuitGroupId}",
                    titleAr = if (proven) "احتمال خلل في دائرة مشتركة مثبتة (${circuit.circuitGroupId})"
                    else "فرضية دائرة مشتركة من مخطط مرجعي (${circuit.circuitGroupId})",
                    category = circuit.kind.name,
                    confidence = if (proven) EvidenceConfidence.SUPPORTED_HYPOTHESIS else EvidenceConfidence.NEEDS_VERIFICATION,
                    severity = FaultSeverity.HIGH,
                    rootCauseExplanationAr = "قد تتشارك المكونات (${names.joinToString("، ")}) مساراً في المخطط (${circuit.diagram.titleAr}). تحقق من المخطط الأصلي للمركبة قبل استبدال أي قطعة.",
                    primaryCodes = related.map { it.row.rawCode },
                    secondaryCodes = emptyList(),
                    verifiedSharedCircuitId = circuit.circuitGroupId.takeIf { proven },
                    lowCostChecksFirstAr = listOf("فحص الفيشة المشتركة بصرياً (تآكل، زيت، أطراف مرتخية)"),
                    requiredMeasurementsAr = listOf("فحص التغذية والأرضي المشترك وفق مخطط المركبة الموثق"),
                    reasoningTraceAr = listOf("مسار متصل على مستوى الأطراف في (${circuit.diagram.titleAr}).") + circuit.limitationsAr,
                    sourceRefs = circuit.diagram.sourceRefs,
                    safetyPriority = related.minOfOrNull { it.safety } ?: 9
                )
            )
        }

        // Step 5: one hypothesis per fault not explained by a rule. Procedures only when the match allows it.
        for (e in known) {
            if (e.identity in covered) continue
            val entry = e.entry!!
            val allowed = e.match.diagnosticAllowed
            val confidence = when {
                !allowed -> EvidenceConfidence.INSUFFICIENT_INFO
                e.row.status == FaultStatus.ACTIVE -> EvidenceConfidence.SUPPORTED_HYPOTHESIS
                else -> EvidenceConfidence.NEEDS_VERIFICATION
            }
            hypotheses.add(
                DiagnosticHypothesis(
                    id = "hyp_single_${entry.id}_${e.row.fmi ?: "x"}",
                    titleAr = "${e.row.moduleCode} ${e.row.rawCode}: ${entry.titleAr}",
                    category = if (e.row.status == FaultStatus.STORED) "HISTORY" else entry.issuingModuleCode,
                    confidence = confidence,
                    severity = entry.severity,
                    rootCauseExplanationAr = if (allowed) entry.descriptionAr
                    else "تعريف المكوّن للمرجعية فقط: ${e.match.warnings.joinToString(" ")}",
                    primaryCodes = listOf(e.row.rawCode),
                    secondaryCodes = emptyList(),
                    lowCostChecksFirstAr = if (allowed) entry.diagnosticStepsAr.take(3) else emptyList(),
                    requiredMeasurementsAr = if (allowed) entry.expectedValuesAr else emptyList(),
                    reasoningTraceAr = listOf(
                        "جودة المطابقة: ${e.match.quality.labelAr()} — الحالة (${e.row.status.labelAr()}).",
                        "درجة التوثيق: ${entry.verificationStatus.labelAr()}"
                    ) + e.match.warnings,
                    sourceRefs = entry.sourceRefs,
                    safetyPriority = e.safety
                )
            )
            if (allowed) missingMeasurements.addAll(entry.expectedValuesAr)
        }

        // Safety critical first, then certainty, then severity. Repair priority records that order.
        val ranked = hypotheses.sortedWith(
            compareBy<DiagnosticHypothesis> { if (it.safetyPriority == 0) 0 else 1 }
                .thenBy { it.confidence.ordinal }
                .thenBy { it.safetyPriority }
                .thenBy { it.severity.ordinal }
                .thenByDescending { it.primaryCodes.size }
        ).mapIndexed { i, h -> h.copy(repairPriority = i + 1) }

        val actionPlan = linkedSetOf<String>()
        actionPlan.addAll(safetyPlan)
        if (known.size > 1) {
            actionPlan.add("افحص الأعطال النشطة وأكواد التغذية والاتصال CAN قبل مسح الذاكرة أو تبديل أي قطعة.")
        }
        ranked.filter { it.category != "HISTORY" }.take(4).forEach { actionPlan.addAll(it.lowCostChecksFirstAr) }
        if (actionPlan.isEmpty() && unknownRows.isNotEmpty()) {
            actionPlan.add("الكود المدخل غير موجود في القاعدة الحالية — استورد حزمة بيانات مصرح بها أو أضف ملاحظة خبرة ورشة.")
        }
        if (historical.isNotEmpty()) {
            actionPlan.add("الأعطال المخزنة (${historical.joinToString { label(it) }}) دليل تاريخي؛ لا تُعالج كأعطال حالية قبل تأكيد عودتها.")
        }

        return DiagnosticAnalysisResult(
            vehicleContextSummaryAr = vehicleSummary,
            totalCodesAnalyzed = context.faults.count { it.rawCode.isNotBlank() },
            matchedKnownCodesCount = known.size,
            unknownCodes = unknownRows,
            duplicateCodesCount = duplicates,
            hypotheses = ranked,
            prioritizedActionPlanAr = actionPlan.toList(),
            missingMeasurementsToRequestAr = missingMeasurements.take(6).toList(),
            safetyAdvisoriesAr = safetyAdvisories.toList(),
            similarWorkshopCases = WorkshopCaseMatcher.find(workshopCasesCatalog(), rows, context),
            unresolvedFaults = unresolved,
            activeCount = rows.count { it.status == FaultStatus.ACTIVE },
            storedCount = historical.size,
            intermittentCount = rows.count { it.status == FaultStatus.INTERMITTENT },
            unknownStatusCount = rows.count { it.status == FaultStatus.UNKNOWN },
            safetyPlanAr = safetyPlan,
            executionTimeMs = (System.nanoTime() - startNs) / 1_000_000L
        )
    }

    private fun ecuId(variant: String?): String? =
        ModuleRegistry.resolve(variant)?.takeIf { it.isSpecificVariant }?.let { "ecu_" + it.code.lowercase() }

    private fun label(row: BatchFaultRow) = "${row.moduleCode} ${row.rawCode}${row.fmi?.let { "-$it" }.orEmpty()}"

    private fun sameCode(code: String, row: BatchFaultRow) =
        FaultCatalogIndex.canonicalCode(code) == FaultCatalogIndex.canonicalCode(row.rawCode)

    private fun sameFamily(module: String, row: BatchFaultRow) =
        ModuleRegistry.resolve(module)?.family == ModuleRegistry.resolve(row.moduleCode)?.family

    private fun isHighPressureFuel(row: BatchFaultRow) =
        ModuleRegistry.resolve(row.moduleCode)?.family == "EDC" &&
            FaultCatalogIndex.canonicalCode(row.rawCode) in setOf("3776", "3779", "94")

    private companion object {
        fun rowIdentity(row: BatchFaultRow): FaultIdentity {
            val code = FaultCatalogIndex.canonicalCode(row.rawCode)
            return FaultIdentity(
                moduleVariantId = ModuleRegistry.resolve(row.moduleCode)?.code,
                codeSystem = row.codeSystem ?: FaultCatalogIndex.systemHint(code, false) ?: FaultCodeSystem.MAN_MANUFACTURER,
                canonicalCode = code,
                fmi = row.fmi
            )
        }
    }
}
