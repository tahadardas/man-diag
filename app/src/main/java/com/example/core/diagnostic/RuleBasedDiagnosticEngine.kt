package com.example.core.diagnostic

import com.example.core.ai.DiagnosticAssistantProvider
import com.example.core.ai.DiagnosticContext
import com.example.core.common.TextNormalizer
import com.example.core.model.BatchFaultRow
import com.example.core.model.CbrSimilarCase
import com.example.core.model.DiagnosticAnalysisResult
import com.example.core.model.DiagnosticHypothesis
import com.example.core.model.DiagnosticMeasurement
import com.example.core.model.DiagnosticRule
import com.example.core.model.EvidenceConfidence
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultIdentity
import com.example.core.model.FaultLookupContext
import com.example.core.model.FaultMatchQuality
import com.example.core.model.FaultSeverity
import com.example.core.model.FaultStatus
import com.example.core.model.MeasurementOutcome
import com.example.core.model.MeasurementSpec
import com.example.core.model.RequiredFaultCondition
import com.example.core.model.RuleMatchMode
import com.example.core.model.SafetyPriority
import com.example.core.model.SensorSpec
import com.example.core.model.WiringDiagram
import com.example.core.model.WorkshopKnowledgeEntry
import com.example.core.wiring.SharedCircuitStatus
import com.example.core.wiring.WiringGraphTracer
import com.example.core.wiring.WiringVehicleContext

/**
 * Deterministic offline rule engine. No AI/LLM calls, no fabricated probabilities.
 * Decisions are made on [FaultIdentity] (module + system + canonical code + FMI), never on bare code numbers.
 * Stored faults never trigger current-fault rules. Evidence strength comes only from structured
 * measurements tied to documented specifications, never from free-text notes.
 */
class RuleBasedDiagnosticProvider(
    private val faultCatalog: () -> List<FaultCodeEntry>,
    private val rulesCatalog: () -> List<DiagnosticRule>,
    private val sensorsCatalog: () -> List<SensorSpec>,
    private val diagramsCatalog: () -> List<WiringDiagram>,
    private val workshopCasesCatalog: () -> List<WorkshopKnowledgeEntry>,
    private val measurementSpecsCatalog: () -> List<MeasurementSpec> = { emptyList() },
    private val verifiableSourceIds: () -> Set<String>? = { null },
    private val wiringTracer: WiringGraphTracer = WiringGraphTracer()
) : DiagnosticAssistantProvider {

    override val providerName: String = "MAN Rule-Based Deterministic Engine v2.0"
    override val isOfflineDeterministic: Boolean = true

    private data class Evaluated(
        val row: BatchFaultRow,
        val family: String,
        val variant: String?,
        val identity: FaultIdentity,
        val entry: FaultCodeEntry?,
        val quality: FaultMatchQuality,
        val warnings: List<String>,
        val allowed: Boolean
    )

    override fun analyze(context: DiagnosticContext): DiagnosticAnalysisResult {
        val startNs = System.nanoTime()
        val catalog = faultCatalog()
        val rules = rulesCatalog()
        val sensors = sensorsCatalog()
        val diagrams = diagramsCatalog()
        val workshopCases = workshopCasesCatalog()
        val specs = measurementSpecsCatalog().associateBy { it.id }
        val index = FaultCatalogIndex(catalog)

        val vehicleSummary = buildString {
            append(context.truckFamily ?: "غير محدد")
            context.engineCode?.takeIf { it.isNotBlank() }?.let { append(" | محرك: $it") }
            context.ecuVariantCode?.takeIf { it.isNotBlank() }?.let { append(" | وحدة: $it") }
        }
        val engineId = context.engineVariantId ?: context.engineCode?.takeIf { it.isNotBlank() }
        val ctxEcu = ModuleAliasRegistry.resolve(context.ecuVariantCode)

        // Step 2: strict context-aware matching
        val evaluated = mutableListOf<Evaluated>()
        val unknownRows = mutableListOf<BatchFaultRow>()
        val matchWarnings = linkedSetOf<String>()
        val seen = mutableSetOf<FaultIdentity>()
        var duplicates = 0

        for (row in context.faults) {
            val canon = FaultMatcher.canonicalCode(row.rawCode)
            if (canon.isBlank()) continue
            val rowRef = ModuleAliasRegistry.resolveOrPreserve(row.moduleVariant ?: row.moduleCode)
            val variant = rowRef.variant ?: ctxEcu?.takeIf { it.family == rowRef.family }?.variant
            val lookup = FaultLookupContext(
                manufacturer = context.manufacturer,
                vehicleGenerationId = context.truckGeneration,
                engineVariantId = engineId,
                moduleFamilyCode = rowRef.family,
                moduleVariantId = variant,
                hardwarePartNumber = context.hardwarePartNumber,
                softwareVersion = context.softwareVersion,
                codeSystem = row.codeSystem,
                vehicleVin = context.vehicleVin
            )
            val match = FaultMatcher.match(index, lookup, row.rawCode, row.fmi)
            val identity = FaultIdentity(
                moduleVariantId = variant ?: rowRef.family,
                codeSystem = match.exactMatch?.key?.codeSystem ?: row.codeSystem ?: FaultCodeSystem.MAN_MANUFACTURER,
                canonicalCode = canon,
                fmi = row.fmi
            )
            if (!seen.add(identity)) duplicates++
            match.warnings.forEach { matchWarnings.add("${rowRef.family} ${row.rawCode}: $it") }
            val ev = Evaluated(row, rowRef.family, variant, identity, match.exactMatch, match.quality, match.warnings, match.diagnosticAllowed)
            evaluated.add(ev)
            if (match.quality == FaultMatchQuality.NOT_FOUND || match.quality == FaultMatchQuality.CONTEXT_MISMATCH ||
                match.quality == FaultMatchQuality.AMBIGUOUS
            ) {
                unknownRows.add(row.copy(isUnknown = true, matchQuality = match.quality))
            }
        }

        val usable = evaluated.filter { it.allowed && it.entry != null }
        // Step: active / stored / intermittent / unknown-status separation
        val currentSet = usable.filter { it.row.status != FaultStatus.STORED }
        val storedSet = usable.filter { it.row.status == FaultStatus.STORED }

        val currentFamilies = currentSet.map { it.family }.toSet()
        val currentIds = currentSet.map { it.identity }.toSet()

        val linkedSensorIds = currentSet.flatMap { it.entry!!.relatedSensorIds }.toSet()
        val wiringCtx = WiringVehicleContext(engineId = engineId, generationId = context.truckGeneration, moduleVariantId = ctxEcu?.variant)
        val sharedFinding = wiringTracer.findSharedCircuit(diagrams, linkedSensorIds, wiringCtx, verifiableSourceIds())
        val verifiedShared = sharedFinding?.takeIf { it.status == SharedCircuitStatus.VERIFIED_SHARED_CIRCUIT }

        val hypotheses = mutableListOf<DiagnosticHypothesis>()
        val coveredIdentities = mutableSetOf<FaultIdentity>()
        val safetyAdvisories = linkedSetOf<String>()
        val missingMeasurements = linkedSetOf<String>()

        if (currentFamilies.any { it in setOf("EBS", "ABS", "ESP") }) {
            safetyAdvisories.add("تنبيه سلامة (EBS/ABS): أنظمة الفرامل حرجة للسلامة؛ يُمنع حقن جهد خارجي أو فصل الحساسات أثناء تشغيل الكونتاك دون تطبيق إجراءات MAN المعتمدة.")
        }
        if (currentSet.any { it.family == "EDC" && it.identity.canonicalCode in setOf("3776", "3779", "94") }) {
            safetyAdvisories.add("تحذير ضغط عالٍ (Common Rail): ضغط مسطرة الوقود يصل إلى 1600-1800 بار؛ لا تفك أي مواسير ضغط عالٍ والمحرك يعمل أو قبل هبوط الضغط بالكامل.")
        }
        if (unknownRows.isNotEmpty()) {
            safetyAdvisories.add("يوجد ${unknownRows.size} كود غير مسجل أو غير محسوم المطابقة في قاعدة المعرفة — لم يتم توليد أي تفسير تخميني لها.")
        }
        evaluated.filter { it.quality == FaultMatchQuality.FMI_MISMATCH }.forEach {
            safetyAdvisories.add("${it.family} ${it.row.rawCode}: FMI المقروء (${it.row.fmi}) لا يطابق التعريف الموثق — لم تُفعّل إجراءات تشخيصية خاصة بـ FMI آخر.")
        }

        // Step 5/6: declarative rules on linked conditions
        for (rule in rules) {
            val conds = conditionsOf(rule)
            val pool = currentSet.filter { it.row.status in (conds.firstOrNull()?.first?.acceptedStatuses ?: DEFAULT_STATUSES) }
            val satisfied = conds.map { (c, fams) ->
                c to pool.filter { satisfies(it, c, fams) }
            }
            val metCount = satisfied.count { it.second.isNotEmpty() }
            val needed = if (rule.condition.matchMode == RuleMatchMode.ALL) conds.size
            else rule.condition.minMatchingCodes.coerceAtLeast(1)
            if (conds.isEmpty() || metCount < needed) continue

            if (rule.condition.requiresVerifiedSharedCircuit) {
                val proven = verifiedShared != null &&
                    (rule.condition.sharedCircuitId == null || verifiedShared.circuitGroupId == rule.condition.sharedCircuitId)
                if (!proven) continue
            }

            val contributing = satisfied.flatMap { it.second }.distinctBy { it.identity }
            val matchingCodes = contributing.map { it.row.rawCode }.distinct()
            val (confidence, measurementTrace) = adjustConfidence(rule, contributing, context.structuredMeasurements, specs)
            val trace = mutableListOf(
                "تطابق ${contributing.size} عطل مرتبط بالقاعدة (${rule.ruleId}): ${contributing.joinToString(", ") { "${it.family} ${it.row.rawCode}" + (it.row.fmi?.let { f -> "/FMI$f" } ?: "") }}",
                "فئة التحليل: ${rule.category}"
            )
            if (rule.condition.requiresVerifiedSharedCircuit && verifiedShared != null) {
                trace.add("تم إثبات دائرة مشتركة (${verifiedShared.circuitGroupId}) على مستوى الأطراف من المخطط الموثق: ${verifiedShared.diagram.titleAr}")
            }
            trace.addAll(measurementTrace)
            val secondaryFound = rule.secondaryConsequenceCodes.mapNotNull { sec ->
                val canon = FaultMatcher.canonicalCode(sec)
                currentSet.firstOrNull { it.identity.canonicalCode == canon && it !in contributing }
            }
            if (secondaryFound.isNotEmpty()) {
                trace.add("أكواد تابعة محتملة: ${secondaryFound.joinToString(", ") { it.row.rawCode }}")
            }
            val priority = contributing.map { SafetyClassifier.classify(it.entry!!) }.minByOrNull { it.ordinal } ?: SafetyPriority.NORMAL
            hypotheses.add(
                DiagnosticHypothesis(
                    id = "hyp_${rule.ruleId}",
                    titleAr = rule.titleAr,
                    category = rule.category,
                    confidence = confidence,
                    severity = rule.severity,
                    rootCauseExplanationAr = rule.explanationAr,
                    primaryCodes = matchingCodes,
                    secondaryCodes = secondaryFound.map { it.row.rawCode },
                    matchedRuleId = rule.ruleId,
                    verifiedSharedCircuitId = if (rule.condition.requiresVerifiedSharedCircuit) verifiedShared?.circuitGroupId else null,
                    lowCostChecksFirstAr = rule.lowCostChecksFirstAr,
                    requiredMeasurementsAr = rule.requiredMeasurementsAr,
                    reasoningTraceAr = trace,
                    sourceRefs = rule.sourceRefs,
                    safetyPriority = priority
                )
            )
            coveredIdentities.addAll(contributing.map { it.identity })
            coveredIdentities.addAll(secondaryFound.map { it.identity })
            missingMeasurements.addAll(rule.requiredMeasurementsAr)
        }

        // Shared-circuit hypotheses: verified vs reference-only are different claims.
        if (sharedFinding != null && linkedSensorIds.size >= 2 && hypotheses.none { it.verifiedSharedCircuitId == sharedFinding.circuitGroupId }) {
            val names = sensors.filter { it.id in sharedFinding.connectedEntityIds }.map { it.nameAr }
            val verified = sharedFinding.status == SharedCircuitStatus.VERIFIED_SHARED_CIRCUIT
            hypotheses.add(
                DiagnosticHypothesis(
                    id = "hyp_shared_${sharedFinding.diagram.id}_${sharedFinding.circuitGroupId}",
                    titleAr = if (verified) "احتمال خلل في دائرة مشتركة مثبتة بالمخطط (${sharedFinding.circuitGroupId})"
                    else "فرضية دائرة مرجعية مشتركة (${sharedFinding.circuitGroupId}) — غير مثبتة",
                    category = if (verified) "SHARED_CIRCUIT" else "REFERENCE_CIRCUIT_HYPOTHESIS",
                    confidence = if (verified) EvidenceConfidence.SUPPORTED_HYPOTHESIS else EvidenceConfidence.NEEDS_VERIFICATION,
                    severity = FaultSeverity.HIGH,
                    rootCauseExplanationAr = (if (verified) "تتشارك المكونات " else "قد تتشارك المكونات ") +
                        "(${names.joinToString("، ")}) المسار (${sharedFinding.circuitGroupId}) في المخطط (${sharedFinding.diagram.titleAr}). " +
                        if (verified) "تحقق من التغذية أو الأرضي أو نقطة التوزيع قبل استبدال الحساسات."
                        else "المخطط مرجعي فقط — تحقق من المخطط الأصلي للمركبة قبل افتراض اشتراك الدائرة.",
                    primaryCodes = currentSet.map { it.row.rawCode }.distinct(),
                    secondaryCodes = emptyList(),
                    verifiedSharedCircuitId = if (verified) sharedFinding.circuitGroupId else null,
                    lowCostChecksFirstAr = listOf(
                        "فحص الفيوز والريليه المغذي للدائرة (${sharedFinding.circuitGroupId})",
                        "فحص الفيشة المشتركة والتأكد من عدم وجود تآكل أو تسرب زيت داخل الفيشة",
                        "قياس هبوط الجهد على خط التغذية والأرضي تحت الحمل"
                    ),
                    requiredMeasurementsAr = listOf(
                        "جهد التغذية عند الفيشة المشتركة مع الكونتاك ON",
                        "هبوط الجهد على خط الأرضي (المرجع بحسب المخطط الأصلي)"
                    ),
                    reasoningTraceAr = listOf(
                        if (verified) "تحقق برمجي على مستوى الأطراف من وجود شبكة مشتركة موثقة المصدر."
                        else "REFERENCE_CIRCUIT_HYPOTHESIS: ${sharedFinding.reasonsAr.joinToString(" ")}"
                    ),
                    sourceRefs = sharedFinding.diagram.sourceRefs
                )
            )
        }

        // Step 6b: single-fault hypotheses for uncovered identities
        for (ev in currentSet) {
            if (ev.identity in coveredIdentities) continue
            val entry = ev.entry!!
            val conf = if (ev.row.status == FaultStatus.ACTIVE && ev.quality != FaultMatchQuality.FAMILY_REFERENCE_ONLY)
                EvidenceConfidence.SUPPORTED_HYPOTHESIS else EvidenceConfidence.NEEDS_VERIFICATION
            hypotheses.add(singleHypothesis(ev, conf, "حالة العطل: ${ev.row.status.labelAr()}"))
            missingMeasurements.addAll(entry.expectedValuesAr)
        }
        val historical = mutableListOf<String>()
        for (ev in storedSet) {
            val entry = ev.entry!!
            historical.add("${ev.family} ${ev.row.rawCode}: ${entry.titleAr}")
            hypotheses.add(
                singleHypothesis(ev, EvidenceConfidence.NEEDS_VERIFICATION, "عطل مخزن (تاريخي) — لا يُعامل كعطل حالي ولم يُفعّل قواعد الأعطال الحالية.")
                    .copy(category = "HISTORICAL")
            )
        }

        // Step 7: rank — safety priority first, then evidence strength, then severity
        val ranked = hypotheses.sortedWith(
            compareBy<DiagnosticHypothesis> { it.safetyPriority.ordinal }
                .thenBy { it.confidence.ordinal }
                .thenBy { it.severity.ordinal }
                .thenByDescending { it.primaryCodes.size }
        )

        val actionPlan = linkedSetOf<String>()
        ranked.filter { it.safetyPriority == SafetyPriority.CRITICAL_SAFETY }.take(2).forEach { h ->
            actionPlan.add("⚠ أولوية سلامة: ${h.titleAr} — عالج هذا البند أو اعزل الخطر قبل أي فحص آخر.")
        }
        if (currentSet.size > 1) {
            actionPlan.add("افحص الأعطال الحالية وأكواد التغذية والاتصال CAN قبل مسح الذاكرة أو تبديل أي قطعة.")
        }
        ranked.filter { it.category != "HISTORICAL" }.take(4).forEach { h -> h.lowCostChecksFirstAr.forEach { actionPlan.add(it) } }
        if (actionPlan.isEmpty() && unknownRows.isNotEmpty()) {
            actionPlan.add("الكود المدخل غير موجود في القاعدة الحالية — استورد حزمة بيانات رسمية أو أضف ملاحظة خبرة ورشة.")
        }

        val similarCases = findSimilarWorkshopCases(workshopCases, evaluated, engineId, context.symptoms)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        return DiagnosticAnalysisResult(
            vehicleContextSummaryAr = vehicleSummary,
            totalCodesAnalyzed = context.faults.count { it.rawCode.isNotBlank() },
            matchedKnownCodesCount = usable.size,
            unknownCodes = unknownRows,
            duplicateCodesCount = duplicates,
            hypotheses = ranked,
            prioritizedActionPlanAr = actionPlan.toList(),
            missingMeasurementsToRequestAr = missingMeasurements.take(6).toList(),
            safetyAdvisoriesAr = safetyAdvisories.toList(),
            similarWorkshopCases = similarCases,
            executionTimeMs = elapsedMs,
            historicalFaultsAr = historical,
            matchWarningsAr = matchWarnings.toList()
        )
    }

    private fun singleHypothesis(ev: Evaluated, conf: EvidenceConfidence, statusNote: String): DiagnosticHypothesis {
        val entry = ev.entry!!
        return DiagnosticHypothesis(
            id = "hyp_single_${entry.id}_${ev.row.rowId}",
            titleAr = "${ev.family} ${ev.row.rawCode}: ${entry.titleAr}",
            category = ev.family,
            confidence = conf,
            severity = entry.severity,
            rootCauseExplanationAr = entry.descriptionAr,
            primaryCodes = listOf(ev.row.rawCode),
            secondaryCodes = emptyList(),
            lowCostChecksFirstAr = entry.diagnosticStepsAr.take(3),
            requiredMeasurementsAr = entry.expectedValuesAr,
            reasoningTraceAr = listOf(
                "مطابقة ${ev.quality.labelAr()} للكود ${ev.row.rawCode} على ${ev.family}. $statusNote",
                "درجة التوثيق: ${entry.verificationStatus.labelAr()}"
            ) + ev.warnings,
            sourceRefs = entry.sourceRefs,
            safetyPriority = SafetyClassifier.classify(entry)
        )
    }

    // ---- rule conditions -------------------------------------------------------------

    private val DEFAULT_STATUSES = setOf(FaultStatus.ACTIVE, FaultStatus.INTERMITTENT, FaultStatus.UNKNOWN)

    private fun conditionsOf(rule: DiagnosticRule): List<Pair<RequiredFaultCondition, Set<String>>> {
        val c = rule.condition
        if (c.requiredConditions.isNotEmpty()) {
            return c.requiredConditions.map { it to emptySet() }
        }
        val families = c.requiredModuleCodes.map { ModuleAliasRegistry.resolveOrPreserve(it).family }.toSet()
        val fmis = c.requiredFmis.toSet()
        return c.requiredFaultCodes.map { code ->
            RequiredFaultCondition(
                canonicalCode = FaultMatcher.canonicalCode(code),
                acceptedFmis = fmis
            ) to families
        }
    }

    private fun satisfies(ev: Evaluated, c: RequiredFaultCondition, families: Set<String>): Boolean {
        val id = ev.identity
        if (c.canonicalCode != id.canonicalCode) return false
        if (families.isNotEmpty() && ev.family !in families) return false
        if (c.moduleFamily != null && !c.moduleFamily.equals(ev.family, true)) return false
        if (c.moduleVariantId != null && ev.variant != null && !c.moduleVariantId.equals(ev.variant, true)) return false
        if (c.codeSystem != null && c.codeSystem != id.codeSystem) return false
        // FMI is checked against THIS fault only.
        if (c.acceptedFmis.isNotEmpty() && (id.fmi == null || id.fmi !in c.acceptedFmis)) return false
        return ev.row.status in c.acceptedStatuses
    }

    // ---- evidence strength ---------------------------------------------------------------

    private fun adjustConfidence(
        rule: DiagnosticRule,
        contributing: List<Evaluated>,
        measurements: List<DiagnosticMeasurement>,
        specs: Map<String, MeasurementSpec>
    ): Pair<EvidenceConfidence, List<String>> {
        val trace = mutableListOf<String>()
        var level = rule.confidence.ordinal
        // Codes alone never reach STRONG_EVIDENCE.
        if (level == EvidenceConfidence.STRONG_EVIDENCE.ordinal) level = EvidenceConfidence.SUPPORTED_HYPOTHESIS.ordinal
        if (contributing.any { it.quality == FaultMatchQuality.FAMILY_REFERENCE_ONLY }) {
            level = maxOf(level, EvidenceConfidence.SUPPORTED_HYPOTHESIS.ordinal)
        }
        if (contributing.any { it.row.status != FaultStatus.ACTIVE }) {
            level = maxOf(level, EvidenceConfidence.NEEDS_VERIFICATION.ordinal)
            trace.add("حالة بعض الأعطال غير مؤكدة كنشطة — تم خفض درجة الثقة.")
        }
        var confirmed = false
        for (specId in rule.condition.confirmingMeasurementSpecIds) {
            val spec = specs[specId]
            val m = measurements.filter { it.specificationId == specId }.maxByOrNull { it.recordedAtMillis } ?: continue
            if (spec == null || !spec.verificationStatus.isSafeForPinMeasurement()) {
                trace.add("قياس على مواصفة غير موثقة ($specId) — لم يُستخدم كدليل قوي.")
                continue
            }
            when (effectiveOutcome(m, spec)) {
                MeasurementOutcome.FAIL -> if (m.conditionId != null) {
                    confirmed = true
                    trace.add("قياس موثق فاشل (${spec.titleAr}) بشروط مسجلة.")
                } else trace.add("قياس فاشل بدون شروط قياس مسجلة — لا يُعد دليلاً قوياً.")
                MeasurementOutcome.PASS -> {
                    level = maxOf(level, EvidenceConfidence.NEEDS_VERIFICATION.ordinal)
                    trace.add("قياس موثق ناجح (${spec.titleAr}) يضعف هذه الفرضية.")
                }
                else -> trace.add("قياس غير حاسم (${spec.titleAr}).")
            }
        }
        if (confirmed && contributing.all { it.row.status == FaultStatus.ACTIVE }) level = EvidenceConfidence.STRONG_EVIDENCE.ordinal
        return EvidenceConfidence.values()[level] to trace
    }

    /** Numeric value vs documented range wins over the stated outcome; contradictions are inconclusive. */
    internal fun effectiveOutcome(m: DiagnosticMeasurement, spec: MeasurementSpec): MeasurementOutcome {
        val v = m.numericValue
        val unitOk = m.unit == null || m.unit.equals(spec.unit, true)
        if (v != null && unitOk && (spec.minExpected != null || spec.maxExpected != null)) {
            val inRange = (spec.minExpected == null || v >= spec.minExpected) && (spec.maxExpected == null || v <= spec.maxExpected)
            val computed = if (inRange) MeasurementOutcome.PASS else MeasurementOutcome.FAIL
            if ((m.outcome == MeasurementOutcome.PASS || m.outcome == MeasurementOutcome.FAIL) && m.outcome != computed) {
                return MeasurementOutcome.INCONCLUSIVE
            }
            return computed
        }
        if (!unitOk) return MeasurementOutcome.INCONCLUSIVE
        return m.outcome
    }

    // ---- case based reasoning ---------------------------------------------------------------

    private fun findSimilarWorkshopCases(
        workshopCases: List<WorkshopKnowledgeEntry>,
        evaluated: List<Evaluated>,
        engineId: String?,
        symptoms: List<String>
    ): List<CbrSimilarCase> {
        if (workshopCases.isEmpty()) return emptyList()
        val normSymptoms = symptoms.map { TextNormalizer.normalizeForSearch(it) }.filter { it.isNotBlank() }
        return workshopCases.mapNotNull { entry ->
            if (!engineId.isNullOrBlank() && entry.engineCode.isNotBlank() && !entry.engineCode.equals(engineId, true)) return@mapNotNull null
            val entryFamily = entry.moduleCode.takeIf { it.isNotBlank() }?.let { ModuleAliasRegistry.resolveOrPreserve(it).family }
            val notes = mutableListOf<String>()
            val matched = mutableListOf<String>()
            var score = 0
            for (raw in entry.faultCodes) {
                val m = Regex("""^\s*([A-Za-z0-9]+)\s*[-/]\s*(\d{1,2})\s*$""").matchEntire(raw)
                val code = FaultMatcher.canonicalCode(m?.groupValues?.get(1) ?: raw)
                val entryFmi = m?.groupValues?.get(2)?.toIntOrNull()
                val hit = evaluated.firstOrNull { ev ->
                    ev.identity.canonicalCode == code &&
                        entryFamily != null && ev.family == entryFamily &&
                        (entryFmi == null || ev.row.fmi == null || ev.row.fmi == entryFmi)
                }
                if (hit != null) {
                    matched.add(raw); score += 3
                    if (entryFmi != null && hit.row.fmi == entryFmi) score += 1
                }
            }
            val symptomHits = entry.symptoms.count { s ->
                val ns = TextNormalizer.normalizeForSearch(s)
                normSymptoms.any { ns.contains(it) || it.contains(ns) }
            }
            score += symptomHits
            if (entryFamily == null) notes.add("الحالة بلا وحدة محددة — لم تُطابق الأكواد.")
            if (engineId.isNullOrBlank()) notes.add("محرك المركبة غير محدد — المطابقة غير مؤكدة.")
            if (score > 0) {
                CbrSimilarCase(
                    workshopEntryId = entry.id, title = entry.title, overlapScore = score, matchedCodes = matched,
                    rootCauseFound = entry.rootCauseFound, repairApplied = entry.repairApplied,
                    truckFamily = entry.truckFamily, engineCode = entry.engineCode,
                    confirmedEvidence = false, matchNotesAr = notes + "خبرة ورشة — دليل إرشادي وليس تأكيداً لهذه المركبة."
                )
            } else null
        }.sortedByDescending { it.overlapScore }.take(5)
    }
}
