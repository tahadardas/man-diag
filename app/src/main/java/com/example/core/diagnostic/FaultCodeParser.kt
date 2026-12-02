package com.example.core.diagnostic

import com.example.core.common.TextNormalizer
import com.example.core.model.BatchFaultRow
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultStatus
import java.util.UUID

/**
 * Pure Kotlin parser for pasted text and ML Kit OCR text from Launch / MAN-cats / Dashboard screens.
 * Supports Arabic & English digits, preserves leading zeros, detects duplicates, and NEVER discards unknown codes.
 */
object FaultCodeParser {

    private val knownModules = setOf(
        "EDC", "EDC7", "EDC7C32", "EDC17", "EDC17CV42",
        "FFR", "PTM", "ZBR", "ZBR2", "EBS", "ABS", "ECAS",
        "TCU", "GS", "INST", "IC", "ICUC", "SCR", "DCU",
        "RET", "RETARDER", "TBM", "KSM", "TPM", "DOOR", "HVAC", "ADAS", "OBD"
    )

    // Matches patterns like:
    // "EDC 03776-01", "EDC 03776 FMI 01", "SPN 00094 / FMI 1", "FFR 03063-04 Active x3", "P0087", "03779-10"
    private val linePattern = Regex(
        pattern = """(?i)(?:(?<mod>EDC17CV42|EDC7C32|EDC17|EDC7|EDC|FFR|PTM|ZBR2|ZBR|EBS|ABS|ECAS|TCU|GS|INST|ICUC|SCR|DCU|RETARDER|RET|KSM|TBM|TPM|ADAS)\s*[:/\-\s]*)?(?:SPN\s*[:#\-]?\s*)?(?<code>P[0-9A-F]{4}|U[0-9A-F]{4}|B[0-9A-F]{4}|C[0-9A-F]{4}|0x[0-9A-F]{4,6}|[0-9]{3,6})(?:\s*(?:FMI\s*[:#\-]?|[-/])\s*(?<fmi>[0-9]{1,2}))?(?:.*?(?:x|count|occ|تكرار)\s*[:=]?\s*(?<occ>[0-9]{1,3}))?"""
    )

    fun parseTextToBatchRows(
        rawText: String,
        faultCatalog: List<FaultCodeEntry>,
        defaultModule: String = "EDC",
        startSerial: Int = 1
    ): List<BatchFaultRow> {
        val normalizedInput = TextNormalizer.normalizeDigits(rawText)
        val lines = normalizedInput
            .split(Regex("[\r\n,;]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val parsed = mutableListOf<BatchFaultRow>()
        val seenKeys = mutableSetOf<String>()
        var serial = startSerial

        for (line in lines) {
            val matches = linePattern.findAll(line).toList()
            if (matches.isEmpty()) continue

            for (match in matches) {
                val modRaw = match.groups["mod"]?.value?.uppercase()
                val moduleCode = normalizeModulePrefix(modRaw ?: inferModuleFromLine(line) ?: defaultModule)
                val rawCode = TextNormalizer.normalizeFaultCodePreserveLeadingZeros(
                    match.groups["code"]?.value ?: continue
                )
                if (rawCode.length < 3) continue
                // Skip standalone years like 2018-2026 unless preceded by module or SPN
                if (modRaw == null && !line.contains("SPN", ignoreCase = true) && rawCode.length == 4 && rawCode.startsWith("20") && (rawCode.toIntOrNull() in 2000..2030)) {
                    continue
                }

                val fmi = match.groups["fmi"]?.value?.toIntOrNull()?.takeIf { it in 0..31 }
                val occ = match.groups["occ"]?.value?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val status = inferStatusFromLine(line)

                val matchedEntry = findBestCatalogMatch(faultCatalog, moduleCode, rawCode, fmi)
                val dedupKey = "$moduleCode|$rawCode|${fmi ?: -1}"
                val isDuplicate = !seenKeys.add(dedupKey)

                parsed.add(
                    BatchFaultRow(
                        rowId = UUID.randomUUID().toString(),
                        serial = serial++,
                        moduleCode = matchedEntry?.issuingModuleCode ?: moduleCode,
                        rawCode = rawCode,
                        fmi = fmi,
                        occurrenceCount = occ,
                        status = status,
                        autoDescriptionAr = matchedEntry?.titleAr
                            ?: "كود غير موجود في قاعدة المعرفة الحالية — يرجى التحقق من الكتالوج أو استيراد حزمة بيانات",
                        severity = matchedEntry?.severity,
                        matchedFaultId = matchedEntry?.id,
                        isUnknown = matchedEntry == null,
                        isDuplicate = isDuplicate,
                        notes = if (matchedEntry == null) "غير موثق في القاعدة الحالية" else ""
                    )
                )
            }
        }
        return parsed
    }

    fun findBestCatalogMatch(
        catalog: List<FaultCodeEntry>,
        moduleCode: String,
        rawCode: String,
        fmi: Int?
    ): FaultCodeEntry? {
        val codeNorm = TextNormalizer.normalizeFaultCodePreserveLeadingZeros(rawCode)
        val modNorm = normalizeModulePrefix(moduleCode)
        val numericTarget = codeNorm.toIntOrNull()

        // 1. Strict exact match: module + exact code string (leading zeros preserved) + exact FMI
        val exactAll = catalog.firstOrNull { entry ->
            moduleMatches(entry.issuingModuleCode, modNorm) &&
                entry.key.code.equals(codeNorm, ignoreCase = true) &&
                (fmi == null || entry.key.fmi == null || entry.key.fmi == fmi)
        }
        if (exactAll != null) return exactAll

        // 2. Module + exact SPN match (scanner may report another FMI for the same known MAN SPN)
        val exactModuleAndCode = catalog.firstOrNull { entry ->
            moduleMatches(entry.issuingModuleCode, modNorm) &&
                entry.key.code.equals(codeNorm, ignoreCase = true)
        }
        if (exactModuleAndCode != null) return exactModuleAndCode

        // 3. Module + numeric SPN match (e.g. user typed "94" or "00094" for SPN 00094)
        if (numericTarget != null) {
            val moduleNumericExactFmi = catalog.firstOrNull { entry ->
                moduleMatches(entry.issuingModuleCode, modNorm) &&
                    entry.key.code.toIntOrNull() == numericTarget &&
                    (fmi == null || entry.key.fmi == null || entry.key.fmi == fmi)
            }
            if (moduleNumericExactFmi != null) return moduleNumericExactFmi

            val moduleNumericAnyFmi = catalog.firstOrNull { entry ->
                moduleMatches(entry.issuingModuleCode, modNorm) &&
                    entry.key.code.toIntOrNull() == numericTarget
            }
            if (moduleNumericAnyFmi != null) return moduleNumericAnyFmi
        }

        // 4. Exact code match across modules ONLY if the user didn't restrict to a conflicting module
        val exactCodeAny = catalog.firstOrNull { entry ->
            entry.key.code.equals(codeNorm, ignoreCase = true) &&
                (fmi == null || entry.key.fmi == null || entry.key.fmi == fmi)
        }
        if (exactCodeAny != null && modNorm == "ALL") return exactCodeAny

        return null
    }

    private fun moduleMatches(catalogModule: String, inputModule: String): Boolean {
        if (inputModule == "ALL") return true
        val c = catalogModule.uppercase()
        val i = inputModule.uppercase()
        return c == i ||
            (c.startsWith("EDC") && i.startsWith("EDC")) ||
            (c.startsWith("ZBR") && i.startsWith("ZBR"))
    }

    private fun normalizeModulePrefix(mod: String): String = when (mod.uppercase()) {
        "EDC7", "EDC7C32", "EDC17", "EDC17CV42" -> "EDC"
        "ZBR2" -> "ZBR"
        "IC", "ICUC" -> "INST"
        "RET" -> "RETARDER"
        else -> mod.uppercase()
    }

    private fun inferModuleFromLine(line: String): String? {
        val upper = line.uppercase()
        return knownModules.firstOrNull { upper.contains(it) }
    }

    private fun inferStatusFromLine(line: String): FaultStatus {
        val lower = line.lowercase()
        return when {
            lower.contains("active") || lower.contains("نشط") || lower.contains("حالي") || lower.contains("aktuell") -> FaultStatus.ACTIVE
            lower.contains("stored") || lower.contains("passive") || lower.contains("مخزن") || lower.contains("سابق") || lower.contains("gespeichert") -> FaultStatus.STORED
            lower.contains("intermittent") || lower.contains("متقطع") -> FaultStatus.INTERMITTENT
            else -> FaultStatus.ACTIVE
        }
    }
}
