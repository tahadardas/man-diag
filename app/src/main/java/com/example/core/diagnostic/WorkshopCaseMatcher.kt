package com.example.core.diagnostic

import com.example.core.ai.DiagnosticContext
import com.example.core.common.TextNormalizer
import com.example.core.model.BatchFaultRow
import com.example.core.model.CbrSimilarCase
import com.example.core.model.WorkshopKnowledgeEntry

/** Case-based lookup over workshop notes. A case from another engine is never presented as proof. */
object WorkshopCaseMatcher {

    private val enginePattern = Regex("D\\d{4}")
    private val generationPattern = Regex("TG[ASXLM]|NTG|F2000|M2000|L2000|F90")

    fun find(cases: List<WorkshopKnowledgeEntry>, rows: List<BatchFaultRow>, context: DiagnosticContext): List<CbrSimilarCase> {
        if (cases.isEmpty()) return emptyList()
        val symptoms = context.symptoms.map { TextNormalizer.normalizeForSearch(it) }.filter { it.isNotBlank() }
        val engine = family(enginePattern, context.engineCode)
        val generation = family(generationPattern, context.truckGeneration ?: context.truckFamily)

        return cases.mapNotNull { case ->
            val caseModule = ModuleRegistry.resolve(case.moduleCode)
            val codes = case.faultCodes.map { FaultCatalogIndex.canonicalCode(it.substringBefore('-')) }
            val sameCode = rows.filter { FaultCatalogIndex.canonicalCode(it.rawCode) in codes }
            val sameUnit = sameCode.filter { row ->
                caseModule == null || ModuleRegistry.resolve(row.moduleCode)?.family == caseModule.family
            }
            val symptomHits = case.symptoms.count { s ->
                val n = TextNormalizer.normalizeForSearch(s)
                n.isNotBlank() && symptoms.any { n.contains(it) || it.contains(n) }
            }
            if (sameUnit.isEmpty() && symptomHits == 0) return@mapNotNull null

            val cautions = mutableListOf<String>()
            var score = sameUnit.size * 3 + symptomHits
            val caseEngine = family(enginePattern, case.engineCode)
            val sameEngine = engine != null && engine == caseEngine
            if (sameEngine) score += 3 else cautions.add("محرك مختلف أو غير محدد — ليست دليلاً مؤكداً.")
            val caseGeneration = family(generationPattern, case.truckFamily)
            if (generation != null && caseGeneration == generation) score += 1
            else cautions.add("جيل المركبة غير مطابق أو غير محدد.")
            if (case.fmis.isNotEmpty()) {
                val shared = sameUnit.count { it.fmi in case.fmis }
                score += shared * 2
                if (shared == 0) cautions.add("FMI مختلف عن الحالة المسجلة.")
            }
            when (case.repairSuccessful) {
                true -> score += 2
                false -> cautions.add("الإصلاح في هذه الحالة لم ينجح.")
                null -> cautions.add("نجاح الإصلاح غير مؤكد.")
            }
            if (case.fieldMeasurements.isNotBlank()) cautions.add("قياسات الحالة: ${case.fieldMeasurements} (تُقارن يدوياً).")

            CbrSimilarCase(
                workshopEntryId = case.id,
                title = case.title,
                overlapScore = score,
                matchedCodes = sameUnit.map { it.rawCode }.distinct(),
                rootCauseFound = case.rootCauseFound,
                repairApplied = case.repairApplied,
                truckFamily = case.truckFamily,
                engineCode = case.engineCode,
                isSameEngine = sameEngine,
                cautionsAr = cautions
            )
        }.sortedWith(compareByDescending<CbrSimilarCase> { it.isSameEngine }.thenByDescending { it.overlapScore }).take(5)
    }

    private fun family(pattern: Regex, text: String?): String? = text?.uppercase()?.let { pattern.find(it)?.value }
}
