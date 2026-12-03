package com.example.core.search

import com.example.core.ai.KnowledgeRetriever
import com.example.core.ai.SemanticSearchProvider
import com.example.core.common.TextNormalizer
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.SearchResultItem
import com.example.core.model.SearchResultType
import com.example.core.model.WorkshopKnowledgeEntry

data class GlobalSearchResponse(
    val query: String,
    val aliasSuggestionAr: String?,
    val results: List<SearchResultItem>,
    val executionTimeMs: Long
)

/**
 * Pure Kotlin indexed offline Global Search Engine (Section 24).
 * - Ranks exact matches strictly ahead of approximate matches.
 * - NEVER treats an approximate match on a Pin or Fault Code as a confirmed result.
 * - Supports Arabic (with Tashkeel & Arabic digit normalization), English, German, and technical synonyms.
 */
class GlobalSearchEngine(
    private val bundleProvider: () -> KnowledgeBaseBundle,
    private val workshopNotesProvider: () -> List<WorkshopKnowledgeEntry>
) : KnowledgeRetriever, SemanticSearchProvider {

    override val providerName: String = "Local Indexed Multilingual Search Engine"

    private class NormalizedFields(val bundle: KnowledgeBaseBundle) {
        val values: MutableMap<Any, String> = java.util.Collections.synchronizedMap(java.util.IdentityHashMap())
    }

    @Volatile
    private var cache: NormalizedFields? = null

    /** Normalizing is the expensive part of a search, so catalog text is normalized once per bundle. */
    private fun fields(bundle: KnowledgeBaseBundle): NormalizedFields =
        cache?.takeIf { it.bundle === bundle } ?: NormalizedFields(bundle).also { cache = it }

    override fun search(query: String, limit: Int): List<SearchResultItem> =
        searchDetailed(query, limit).results

    fun searchDetailed(rawQuery: String, limit: Int = 40, checkCancelled: () -> Unit = {}): GlobalSearchResponse {
        val startNs = System.nanoTime()
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            return GlobalSearchResponse(trimmed, null, emptyList(), 0L)
        }

        val bundle = bundleProvider()
        val notes = workshopNotesProvider()
        val normQuery = TextNormalizer.normalizeForSearch(trimmed)
        val codeQuery = TextNormalizer.normalizeFaultCodePreserveLeadingZeros(trimmed)
        val expandedTerms = TextNormalizer.expandTechnicalSynonyms(normQuery)
        val aliasSuggestion = TextNormalizer.getModuleAliasSuggestion(trimmed)

        val results = mutableListOf<SearchResultItem>()
        val cached = fields(bundle)
        var visited = 0
        fun normalized(owner: Any, text: () -> String): String {
            if (visited++ % 256 == 0) checkCancelled()
            return cached.values.getOrPut(owner) { TextNormalizer.normalizeForSearch(text()) }
        }

        // 1. Fault Codes (strict exact match first; approximate never confirmed!)
        for (fc in bundle.faultCodes) {
            val codeMatchExact = codeQuery.isNotEmpty() &&
                (fc.key.code.equals(codeQuery, ignoreCase = true) ||
                    (codeQuery.toIntOrNull() != null && fc.key.code.toIntOrNull() == codeQuery.toIntOrNull()))
            val textNorm = normalized(fc) {
                "${fc.issuingModuleCode} ${fc.key.code} ${fc.titleAr} ${fc.titleEn} ${fc.descriptionAr}" }
            val textHit = textNorm.contains(normQuery) || expandedTerms.any { it.length >= 3 && textNorm.contains(it) }
            val partialCodeHit = !codeMatchExact && codeQuery.length >= 3 && fc.key.code.contains(codeQuery, ignoreCase = true)

            if (codeMatchExact || textHit || partialCodeHit) {
                val score = when {
                    codeMatchExact -> 1000
                    textNorm.contains(normQuery) -> 600
                    partialCodeHit -> 420
                    else -> 320
                }
                results.add(
                    SearchResultItem(
                        id = fc.id,
                        type = SearchResultType.FAULT_CODE,
                        titleAr = "${fc.issuingModuleCode} ${fc.key.code} — ${fc.titleAr}",
                        subtitleAr = "${fc.titleEn} | ${fc.severity.labelAr()}",
                        badgeText = fc.issuingModuleCode,
                        isExactMatch = codeMatchExact,
                        isApproximateWarning = partialCodeHit,
                        verificationStatus = fc.verificationStatus,
                        score = score
                    )
                )
            }
        }

        // 2. Sensors (AR / EN / DE / OEM Part Numbers / Bosch Part Numbers)
        for (sensor in bundle.sensors) {
            val partExact = sensor.manOemPartNumbers.any { it.replace(Regex("[^A-Za-z0-9]"), "").equals(codeQuery, true) } ||
                sensor.manufacturerPartNumbers.any { it.replace(Regex("[^A-Za-z0-9]"), "").equals(codeQuery, true) }
            val textNorm = normalized(sensor) {
                "${sensor.nameAr} ${sensor.nameEn} ${sensor.nameDe} ${sensor.categoryAr} " +
                    "${sensor.manOemPartNumbers.joinToString(" ")} ${sensor.manufacturerPartNumbers.joinToString(" ")}" }
            val textHit = textNorm.contains(normQuery) || expandedTerms.any { it.length >= 3 && textNorm.contains(it) }
            if (partExact || textHit) {
                results.add(
                    SearchResultItem(
                        id = sensor.id,
                        type = SearchResultType.SENSOR,
                        titleAr = sensor.nameAr,
                        subtitleAr = "${sensor.nameEn} | ${sensor.nameDe}",
                        badgeText = sensor.sensorType.name,
                        isExactMatch = partExact || TextNormalizer.normalizeForSearch(sensor.nameAr) == normQuery,
                        verificationStatus = sensor.verificationStatus,
                        score = if (partExact) 950 else if (textNorm.contains(normQuery)) 650 else 360
                    )
                )
            }
        }

        // 3. Control Units (never auto-match ZPR to ZBR!)
        for (ecu in bundle.controlUnits) {
            val codeExact = ecu.code.equals(trimmed, ignoreCase = true) ||
                ecu.manOemPartNumbers.any { it.replace(Regex("[^A-Za-z0-9]"), "").equals(codeQuery, true) } ||
                ecu.supplierPartNumbers.any { it.replace(Regex("[^A-Za-z0-9]"), "").equals(codeQuery, true) }
            val textNorm = normalized(ecu) {
                "${ecu.code} ${ecu.officialNameAr} ${ecu.officialNameEn} ${ecu.officialNameDe} ${ecu.manufacturer} " +
                    "${ecu.manOemPartNumbers.joinToString(" ")} ${ecu.supplierPartNumbers.joinToString(" ")}" }
            if (codeExact || textNorm.contains(normQuery)) {
                results.add(
                    SearchResultItem(
                        id = ecu.id,
                        type = SearchResultType.CONTROL_UNIT,
                        titleAr = "${ecu.code} — ${ecu.officialNameAr}",
                        subtitleAr = "${ecu.manufacturer} | ${ecu.officialNameEn}",
                        badgeText = ecu.code,
                        isExactMatch = codeExact,
                        verificationStatus = ecu.verificationStatus,
                        score = if (codeExact) 980 else 640
                    )
                )
            }
        }

        // 4. Pins (strict pin number matching — approximate pin numbers flagged!)
        for (connector in bundle.connectors) {
            for (pin in connector.pins) {
                val pinNum = pin.pinNumber ?: continue
                val pinExact = pinNum.equals(trimmed, ignoreCase = true)
                val textNorm = normalized(pin) {
                    "$pinNum ${pin.functionAr.orEmpty()} ${pin.functionEn.orEmpty()} ${pin.wireNumber.orEmpty()} ${connector.name}" }
                if (pinExact || (normQuery.length >= 2 && textNorm.contains(normQuery))) {
                    results.add(
                        SearchResultItem(
                            id = "${connector.id}|${pin.id}",
                            type = SearchResultType.PIN,
                            titleAr = "طرف $pinNum (${connector.name}) — ${pin.functionAr ?: "غير موثق"}",
                            subtitleAr = pin.functionEn ?: "Unverified / Missing",
                            badgeText = "PIN $pinNum",
                            isExactMatch = pinExact,
                            isApproximateWarning = !pinExact,
                            verificationStatus = pin.verificationStatus,
                            score = if (pinExact) 900 else 380
                        )
                    )
                }
            }
        }

        // 5. Trucks & Engines
        for (truck in bundle.trucks) {
            val textNorm = normalized(truck) {"${truck.family} ${truck.nameAr} ${truck.nameEn} ${truck.generation}" }
            if (textNorm.contains(normQuery)) {
                results.add(
                    SearchResultItem(
                        id = truck.id,
                        type = SearchResultType.TRUCK,
                        titleAr = truck.nameAr,
                        subtitleAr = "${truck.generation} (${truck.productionYears})",
                        badgeText = truck.family,
                        isExactMatch = truck.family.equals(trimmed, ignoreCase = true),
                        verificationStatus = truck.verificationStatus,
                        score = if (truck.family.equals(trimmed, ignoreCase = true)) 880 else 550
                    )
                )
            }
        }

        for (engine in bundle.engines) {
            val textNorm = normalized(engine) {"${engine.familyCode} ${engine.fullCode} ${engine.nameAr} ${engine.nameEn}" }
            if (textNorm.contains(normQuery)) {
                results.add(
                    SearchResultItem(
                        id = engine.id,
                        type = SearchResultType.ENGINE,
                        titleAr = "${engine.fullCode} — ${engine.nameAr}",
                        subtitleAr = "${engine.horsepowerRange} | ${engine.torqueNmRange}",
                        badgeText = engine.familyCode,
                        isExactMatch = engine.familyCode.equals(trimmed, ignoreCase = true) || engine.fullCode.equals(trimmed, ignoreCase = true),
                        verificationStatus = engine.verificationStatus,
                        score = if (engine.familyCode.equals(trimmed, ignoreCase = true)) 890 else 560
                    )
                )
            }
        }

        // 6. Symptoms
        for (sym in bundle.symptoms) {
            val textNorm = normalized(sym) {"${sym.titleAr} ${sym.titleEn} ${sym.descriptionAr} ${sym.systemCategoryAr}" }
            if (textNorm.contains(normQuery) || expandedTerms.any { it.length >= 3 && textNorm.contains(it) }) {
                results.add(
                    SearchResultItem(
                        id = sym.id,
                        type = SearchResultType.SYMPTOM,
                        titleAr = sym.titleAr,
                        subtitleAr = sym.systemCategoryAr,
                        badgeText = "أعراض",
                        isExactMatch = false,
                        verificationStatus = sym.verificationStatus,
                        score = if (textNorm.contains(normQuery)) 520 else 310
                    )
                )
            }
        }

        // 7. Diagrams
        for (diag in bundle.diagrams) {
            val textNorm = normalized(diag) {"${diag.titleAr} ${diag.titleEn} ${diag.categoryAr}" }
            if (textNorm.contains(normQuery) || expandedTerms.any { it.length >= 3 && textNorm.contains(it) }) {
                results.add(
                    SearchResultItem(
                        id = diag.id,
                        type = SearchResultType.DIAGRAM,
                        titleAr = diag.titleAr,
                        subtitleAr = diag.categoryAr,
                        badgeText = "مخطط",
                        isExactMatch = false,
                        verificationStatus = diag.verificationStatus,
                        score = 480
                    )
                )
            }
        }

        // 8. Workshop Knowledge Base (clearly distinguished from official data)
        for (note in notes) {
            val textNorm = TextNormalizer.normalizeForSearch(
                "${note.title} ${note.truckFamily} ${note.engineCode} ${note.moduleCode} ${note.faultCodes.joinToString(" ")} ${note.rootCauseFound}"
            )
            if (textNorm.contains(normQuery)) {
                results.add(
                    SearchResultItem(
                        id = note.id,
                        type = SearchResultType.WORKSHOP_NOTE,
                        titleAr = note.title,
                        subtitleAr = "خبرة ورشة | ${note.truckFamily} ${note.engineCode}",
                        badgeText = "ورشة",
                        isExactMatch = false,
                        verificationStatus = note.verificationStatus,
                        score = 450
                    )
                )
            }
        }

        val sorted = results
            .sortedWith(
                compareByDescending<SearchResultItem> { it.isExactMatch }.thenByDescending { it.score }.thenBy { it.id }
            )
            .take(limit)

        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        return GlobalSearchResponse(
            query = trimmed,
            aliasSuggestionAr = aliasSuggestion,
            results = sorted,
            executionTimeMs = elapsedMs
        )
    }

    override fun retrieveByFaultCodes(codes: List<String>, moduleFilter: String?): List<com.example.core.model.FaultCodeEntry> {
        val normCodes = codes.map { TextNormalizer.normalizeFaultCodePreserveLeadingZeros(it) }.toSet()
        return bundleProvider().faultCodes.filter { entry ->
            (moduleFilter == null || entry.issuingModuleCode.equals(moduleFilter, ignoreCase = true)) &&
                (entry.key.code in normCodes || normCodes.any { it.toIntOrNull() != null && it.toIntOrNull() == entry.key.code.toIntOrNull() })
        }
    }

    override fun retrieveByKeywords(query: String, limit: Int): List<SearchResultItem> = search(query, limit)
}
