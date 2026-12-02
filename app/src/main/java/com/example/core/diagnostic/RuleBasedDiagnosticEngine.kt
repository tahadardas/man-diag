package com.example.core.diagnostic

import com.example.core.ai.DiagnosticAssistantProvider
import com.example.core.ai.DiagnosticContext
import com.example.core.common.TextNormalizer
import com.example.core.model.BatchFaultRow
import com.example.core.model.CbrSimilarCase
import com.example.core.model.DiagnosticAnalysisResult
import com.example.core.model.DiagnosticHypothesis
import com.example.core.model.DiagnosticRule
import com.example.core.model.EvidenceConfidence
import com.example.core.model.FaultCodeEntry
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
    private val wiringTracer: WiringGraphTracer = WiringGraphTracer()
) : DiagnosticAssistantProvider {

    override val providerName: String = "MAN Rule-Based Deterministic Engine v1.0"
    override val isOfflineDeterministic: Boolean = true

    override fun analyze(context: DiagnosticContext): DiagnosticAnalysisResult {
        val startNs = System.nanoTime()
        val catalog = faultCatalog()
        val rules = rulesCatalog()
        val sensors = sensorsCatalog()
        val diagrams = diagramsCatalog()
        val workshopCases = workshopCasesCatalog()

        // Step 1: Vehicle / Engine / Module Context
        val vehicleSummary = buildString {
            append(context.truckFamily ?: "غير محدد")
            context.engineCode?.takeIf { it.isNotBlank() }?.let { append(" | محرك: $it") }
            context.ecuVariantCode?.takeIf { it.isNotBlank() }?.let { append(" | وحدة: $it") }
        }

        // Step 2: Match codes strictly by module + code + FMI (preserve unknowns!)
        val matchedEntries = mutableListOf<Pair<BatchFaultRow, FaultCodeEntry>>()
        val unknownRows = mutableListOf<BatchFaultRow>()
        val seenKeys = mutableSetOf<String>()
        var duplicates = 0

        for (row in context.faults) {
            val codeNorm = TextNormalizer.normalizeFaultCodePreserveLeadingZeros(row.rawCode)
            if (codeNorm.isBlank()) continue
            val dedup = "${row.moduleCode.uppercase()}|$codeNorm|${row.fmi ?: -1}"
            if (!seenKeys.add(dedup)) {
                duplicates++
            }
            val match = FaultCodeParser.findBestCatalogMatch(catalog, row.moduleCode, codeNorm, row.fmi)
            if (match != null) {
                matchedEntries.add(row to match)
            } else {
                unknownRows.add(row.copy(isUnknown = true))
            }
        }

        val activeCodeSet = matchedEntries.map { it.second.key.code }.toSet()
        val activeModuleSet = matchedEntries.map { it.second.issuingModuleCode.uppercase() }.toSet()
        val activeFmiSet = matchedEntries.mapNotNull { it.first.fmi }.toSet()

        // Step 3 & 4: Extract linked sensors/components & verify shared circuit from actual diagrams
        val linkedSensorIds = matchedEntries.flatMap { it.second.relatedSensorIds }.toSet()
        val verifiedSharedCircuit = wiringTracer.findVerifiedSharedCircuit(diagrams, linkedSensorIds)

        val hypotheses = mutableListOf<DiagnosticHypothesis>()
        val safetyAdvisories = linkedSetOf<String>()
        val missingMeasurements = linkedSetOf<String>()

        // Safety checks for braking / high-pressure / steering systems
        if (activeModuleSet.any { it in setOf("EBS", "ABS") }) {
            safetyAdvisories.add("تنبيه سلامة (EBS/ABS): أنظمة الفرامل حرجة للسلامة؛ يُمنع حقن جهد خارجي أو فصل الحساسات أثناء تشغيل الكونتاك دون تطبيق إجراءات MAN المعتمدة.")
        }
        if (activeCodeSet.any { it in setOf("03776", "03779", "00094") }) {
            safetyAdvisories.add("تحذير ضغط عالٍ (Common Rail): ضغط مسطرة الوقود يصل إلى 1600-1800 بار؛ لا تفك أي مواسير ضغط عالٍ والمحرك يعمل أو قبل هبوط الضغط بالكامل.")
        }
        if (unknownRows.isNotEmpty()) {
            safetyAdvisories.add("يوجد ${unknownRows.size} كود غير مسجل في قاعدة المعرفة الحالية — لم يتم توليد أي تفسير تخميني لها.")
        }

        // Step 5 & 6: Evaluate Declarative Diagnostic Rules (Primary vs Secondary Consequence)
        for (rule in rules) {
            val cond = rule.condition
            val matchingRuleCodes = cond.requiredFaultCodes.filter { req ->
                activeCodeSet.any { it.equals(req, ignoreCase = true) || it.toIntOrNull() == req.toIntOrNull() }
            }
            if (matchingRuleCodes.size < cond.minMatchingCodes) continue

            if (cond.requiredModuleCodes.isNotEmpty() &&
                cond.requiredModuleCodes.none { reqMod -> activeModuleSet.any { it.equals(reqMod, ignoreCase = true) } }
            ) {
                continue
            }

            if (cond.requiredFmis.isNotEmpty() && activeFmiSet.isNotEmpty() &&
                cond.requiredFmis.none { it in activeFmiSet }
            ) {
                continue
            }

            // CRITICAL GUARDRAIL (Section 17): Never claim shared supply/ground unless proven by diagram!
            if (cond.requiresVerifiedSharedCircuit) {
                val proven = verifiedSharedCircuit != null &&
                    (cond.sharedCircuitId == null || verifiedSharedCircuit.second == cond.sharedCircuitId)
                if (!proven) continue
            }

            // Step 9 & 10: Re-evaluate confidence dynamically based on technician's entered measurements
            val adjustedConfidence = adjustConfidenceFromMeasurements(
                base = rule.confidence,
                category = rule.category,
                recordedMeasurements = context.recordedMeasurements,
                matchingCount = matchingRuleCodes.size,
                hasActiveFault = matchedEntries.any { it.first.status == FaultStatus.ACTIVE && it.second.key.code in matchingRuleCodes }
            )

            val trace = mutableListOf(
                "تطابق ${matchingRuleCodes.size} كود مع القاعدة (${rule.ruleId}): ${matchingRuleCodes.joinToString(", ")}",
                "فئة التحليل: ${rule.category}"
            )
            if (cond.requiresVerifiedSharedCircuit && verifiedSharedCircuit != null) {
                trace.add("تم إثبات وجود دائرة مشتركة (${verifiedSharedCircuit.second}) من المخطط الموثق: ${verifiedSharedCircuit.first.titleAr}")
            }
            if (context.recordedMeasurements.isNotEmpty()) {
                trace.add("تم تحديث الترتيب اعتماداً على ${context.recordedMeasurements.size} قياس ميداني مدخل.")
            }

            val secondaryFound = rule.secondaryConsequenceCodes.filter { sec ->
                activeCodeSet.any { it.equals(sec, ignoreCase = true) || it.toIntOrNull() == sec.toIntOrNull() }
            }
            if (secondaryFound.isNotEmpty()) {
                trace.add("أكواد تابعة محتملة ناتجة عن العطل الأولي: ${secondaryFound.joinToString(", ")}")
            }

            hypotheses.add(
                DiagnosticHypothesis(
                    id = "hyp_${rule.ruleId}",
                    titleAr = rule.titleAr,
                    category = rule.category,
                    confidence = adjustedConfidence,
                    severity = rule.severity,
                    rootCauseExplanationAr = rule.explanationAr,
                    primaryCodes = matchingRuleCodes,
                    secondaryCodes = secondaryFound,
                    matchedRuleId = rule.ruleId,
                    verifiedSharedCircuitId = if (cond.requiresVerifiedSharedCircuit) verifiedSharedCircuit?.second else null,
                    lowCostChecksFirstAr = rule.lowCostChecksFirstAr,
                    requiredMeasurementsAr = rule.requiredMeasurementsAr,
                    reasoningTraceAr = trace,
                    sourceRefs = rule.sourceRefs
                )
            )
            missingMeasurements.addAll(rule.requiredMeasurementsAr)
        }

        // Dynamic verified shared-circuit hypothesis if multiple sensors fail AND diagram proves shared bus/supply
        if (linkedSensorIds.size >= 2 && verifiedSharedCircuit != null &&
            hypotheses.none { it.verifiedSharedCircuitId == verifiedSharedCircuit.second }
        ) {
            val (diagram, groupId) = verifiedSharedCircuit
            val sensorNames = sensors.filter { it.id in linkedSensorIds }.map { it.nameAr }
            hypotheses.add(
                DiagnosticHypothesis(
                    id = "hyp_shared_${diagram.id}_$groupId",
                    titleAr = "احتمال خلل في دائرة مشتركة مثبتة بالمخطط ($groupId)",
                    category = "SHARED_CIRCUIT",
                    confidence = EvidenceConfidence.SUPPORTED_HYPOTHESIS,
                    severity = FaultSeverity.HIGH,
                    rootCauseExplanationAr = "تتشارك المكونات (${sensorNames.joinToString("، ")}) المسار ($groupId) في المخطط (${diagram.titleAr}). تحقق من التغذية أو الأرضي أو نقطة التوزيع قبل استبدال الحساسات.",
                    primaryCodes = activeCodeSet.toList(),
                    secondaryCodes = emptyList(),
                    verifiedSharedCircuitId = groupId,
                    lowCostChecksFirstAr = listOf(
                        "فحص الفيوز والريليه المغذي للدائرة ($groupId)",
                        "فحص الفيشة المشتركة والتأكد من عدم وجود تآكل أو تسرب زيت محرك داخل الفيشة",
                        "قياس هبوط الجهد على خط التغذية والأرضي تحت الحمل"
                    ),
                    requiredMeasurementsAr = listOf(
                        "جهد التغذية عند الفيشة المشتركة مع الكونتاك ON",
                        "هبوط الجهد على خط الأرضي Terminal 31 (< 0.2V)"
                    ),
                    reasoningTraceAr = listOf(
                        "تم التحقق برمجياً من الرسم البياني للمخطط (${diagram.titleAr}) وإثبات الاشتراك الفعلي في المجموعة ($groupId)."
                    ),
                    sourceRefs = diagram.sourceRefs
                )
            )
        }

        // Step 6b: Individual fault fallback hypotheses for matched codes not covered by multi-code rules
        val coveredCodes = hypotheses.flatMap { it.primaryCodes + it.secondaryCodes }.toSet()
        for ((row, entry) in matchedEntries) {
            if (entry.key.code in coveredCodes) continue
            val conf = if (row.status == FaultStatus.ACTIVE) {
                EvidenceConfidence.SUPPORTED_HYPOTHESIS
            } else {
                EvidenceConfidence.NEEDS_VERIFICATION
            }
            hypotheses.add(
                DiagnosticHypothesis(
                    id = "hyp_single_${entry.id}",
                    titleAr = "${entry.issuingModuleCode} ${entry.key.code}: ${entry.titleAr}",
                    category = entry.issuingModuleCode,
                    confidence = conf,
                    severity = entry.severity,
                    rootCauseExplanationAr = entry.descriptionAr,
                    primaryCodes = listOf(entry.key.code),
                    secondaryCodes = emptyList(),
                    lowCostChecksFirstAr = entry.diagnosticStepsAr.take(3),
                    requiredMeasurementsAr = entry.expectedValuesAr,
                    reasoningTraceAr = listOf(
                        "مطابقة مباشرة للكود ${entry.key.code} على وحدة ${entry.issuingModuleCode} بحالة (${row.status.labelAr()}).",
                        "درجة التوثيق: ${entry.verificationStatus.labelAr()}"
                    ),
                    sourceRefs = entry.sourceRefs
                )
            )
            missingMeasurements.addAll(entry.expectedValuesAr)
        }

        // Step 7: Rank hypotheses strictly by EvidenceConfidence then Severity (no fake percentages!)
        val rankedHypotheses = hypotheses.sortedWith(
            compareBy<DiagnosticHypothesis> { it.confidence.ordinal }
                .thenBy { it.severity.ordinal }
                .thenByDescending { it.primaryCodes.size }
        )

        // Step 8 & 11: Build practical lowest-cost-first action plan
        val actionPlan = linkedSetOf<String>()
        if (matchedEntries.size > 1) {
            actionPlan.add("1. افحص الأعطال النشطة (Active) وأكواد التغذية والاتصال CAN قبل مسح الذاكرة أو تبديل أي قطعة.")
        }
        rankedHypotheses.take(4).forEach { hyp ->
            hyp.lowCostChecksFirstAr.forEach { step -> actionPlan.add(step) }
        }
        if (actionPlan.isEmpty() && unknownRows.isNotEmpty()) {
            actionPlan.add("الكود المدخل غير موجود في القاعدة الحالية — استورد حزمة بيانات MAN-cats الرسمية أو أضف ملاحظة خبرة ورشة.")
        }

        // Case-Based Reasoning (CBR) offline lookup against Workshop Knowledge Base
        val similarCases = findSimilarWorkshopCases(
            workshopCases = workshopCases,
            codes = activeCodeSet + unknownRows.map { it.rawCode },
            symptoms = context.symptoms
        )

        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        return DiagnosticAnalysisResult(
            vehicleContextSummaryAr = vehicleSummary,
            totalCodesAnalyzed = context.faults.count { it.rawCode.isNotBlank() },
            matchedKnownCodesCount = matchedEntries.size,
            unknownCodes = unknownRows,
            duplicateCodesCount = duplicates,
            hypotheses = rankedHypotheses,
            prioritizedActionPlanAr = actionPlan.toList(),
            missingMeasurementsToRequestAr = missingMeasurements.take(6).toList(),
            safetyAdvisoriesAr = safetyAdvisories.toList(),
            similarWorkshopCases = similarCases,
            executionTimeMs = elapsedMs
        )
    }

    private fun adjustConfidenceFromMeasurements(
        base: EvidenceConfidence,
        category: String,
        recordedMeasurements: Map<String, String>,
        matchingCount: Int,
        hasActiveFault: Boolean
    ): EvidenceConfidence {
        if (recordedMeasurements.isEmpty()) {
            return if (!hasActiveFault && base == EvidenceConfidence.STRONG_EVIDENCE) {
                EvidenceConfidence.SUPPORTED_HYPOTHESIS
            } else {
                base
            }
        }
        val flatText = recordedMeasurements.values.joinToString(" ").lowercase()
        return when {
            category == "CAN" && (flatText.contains("open") || flatText.contains("120") || flatText.contains("0 ohm") || flatText.contains("مقطوع")) ->
                EvidenceConfidence.STRONG_EVIDENCE
            category == "POWER" && (flatText.contains("0v") || flatText.contains("18v") || flatText.contains("هبوط")) ->
                EvidenceConfidence.STRONG_EVIDENCE
            category == "FUEL_HP" && (flatText.contains("leak") || flatText.contains("تسريب") || flatText.contains("راجع")) ->
                EvidenceConfidence.STRONG_EVIDENCE
            matchingCount >= 2 && hasActiveFault -> base
            else -> base
        }
    }

    private fun findSimilarWorkshopCases(
        workshopCases: List<WorkshopKnowledgeEntry>,
        codes: Set<String>,
        symptoms: List<String>
    ): List<CbrSimilarCase> {
        if (workshopCases.isEmpty()) return emptyList()
        val normCodes = codes.map { TextNormalizer.normalizeFaultCodePreserveLeadingZeros(it) }.toSet()
        val normSymptoms = symptoms.map { TextNormalizer.normalizeForSearch(it) }.filter { it.isNotBlank() }

        return workshopCases.mapNotNull { entry ->
            val entryCodes = entry.faultCodes.map { TextNormalizer.normalizeFaultCodePreserveLeadingZeros(it) }
            val matched = entryCodes.filter { it in normCodes }
            val symptomHits = entry.symptoms.count { s ->
                val ns = TextNormalizer.normalizeForSearch(s)
                normSymptoms.any { ns.contains(it) || it.contains(ns) }
            }
            val score = matched.size * 3 + symptomHits
            if (score > 0) {
                CbrSimilarCase(
                    workshopEntryId = entry.id,
                    title = entry.title,
                    overlapScore = score,
                    matchedCodes = matched,
                    rootCauseFound = entry.rootCauseFound,
                    repairApplied = entry.repairApplied,
                    truckFamily = entry.truckFamily,
                    engineCode = entry.engineCode
                )
            } else null
        }.sortedByDescending { it.overlapScore }.take(5)
    }
}
