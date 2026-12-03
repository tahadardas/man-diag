package com.example.core.diagnostic

import com.example.core.common.TextNormalizer
import com.example.core.model.BatchFaultRow
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultLookupContext
import com.example.core.model.FaultMatchQuality
import com.example.core.model.FaultStatus
import com.example.core.model.NeedsReviewItem
import com.example.core.model.ParseResult
import com.example.core.model.UnparsedInput
import java.util.UUID

/**
 * Pure Kotlin parser for pasted text / OCR text from scanners.
 * - Keeps rawCode verbatim, matching uses canonicalCode only.
 * - Never drops a plausible code: ambiguous numbers go to needsReview, leftovers to unparsed.
 * - Status defaults to UNKNOWN (no evidence of ACTIVE).
 * - Module binding: nearest preceding module token (same line), else the last module header, else defaultModule.
 */
object FaultCodeParser {

    private val tokenRegex = Regex(
        "(?<![A-Z0-9])(?<mod>" + ModuleAliasRegistry.tokenAlternation + ")(?![A-Z0-9])" +
            "|(?<spn>(?<![A-Z0-9])SPN\\s*[:#\\-]?\\s*)?" +
            "(?<code>0x[0-9A-F]{4,8}|(?<![A-Z0-9])[PUBC](?=[0-9A-F]*[0-9])[0-9A-F]{4}(?![A-Z0-9])" +
            "|(?<![A-Z0-9.])(?=[0-9OIl]*[0-9])[0-9OIl]{1,6}(?![A-Z0-9]))" +
            "(?:\\s*(?:FMI\\s*[:#\\-]?\\s*|[-/]\\s*)(?<fmi>[0-9]{1,2})(?![0-9]))?" +
            "(?:[^\\n]{0,24}?(?<![A-Z])(?:x|\u00D7|count|occ|\u062A\u0643\u0631\u0627\u0631)\\s*[:=]?\\s*(?<occ>[0-9]{1,3})(?![0-9]))?",
        RegexOption.IGNORE_CASE
    )

    private val activeRe = Regex("""(?i)(?<![A-Z])(active|aktiv|aktuell)(?![A-Z])|نشط|حالي""")
    private val storedRe = Regex("""(?i)(?<![A-Z])(stored|passive|passiv|gespeichert|history|historic)(?![A-Z])|مخزن|سابق""")
    private val intermittentRe = Regex("""(?i)(?<![A-Z])intermittent(?![A-Z])|متقطع""")

    fun parseTextToBatchRows(
        rawText: String,
        faultCatalog: List<FaultCodeEntry>,
        defaultModule: String = "EDC",
        startSerial: Int = 1
    ): List<BatchFaultRow> = parseDetailed(rawText, faultCatalog, defaultModule, startSerial).rows

    fun parseDetailed(
        rawText: String,
        faultCatalog: List<FaultCodeEntry>,
        defaultModule: String = "EDC",
        startSerial: Int = 1,
        context: FaultLookupContext = FaultLookupContext()
    ): ParseResult {
        val normalized = TextNormalizer.normalizeDigits(rawText)
        val index = FaultCatalogIndex(faultCatalog)
        val rows = mutableListOf<BatchFaultRow>()
        val review = mutableListOf<NeedsReviewItem>()
        val unparsed = mutableListOf<UnparsedInput>()
        val seen = mutableSetOf<String>()
        var serial = startSerial
        var carriedModule: String? = null

        for (rawLine in normalized.split(Regex("[\r\n]+"))) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            var lineModule: String? = carriedModule
            var moduleThisLine = false
            var lastModEnd = 0
            val status = inferStatus(line)
            var consumedAny = false
            var lastEnd = 0
            val tokens = tokenRegex.findAll(line).toList()
            val numericTokensOnLine = tokens.count { it.groups["code"] != null }

            for (m in tokens) {
                m.groups["mod"]?.let {
                    lineModule = it.value.uppercase(); carriedModule = lineModule; moduleThisLine = true
                    consumedAny = true; lastEnd = m.range.last + 1; lastModEnd = lastEnd
                    return@let
                }
                val codeRaw = m.groups["code"]?.value ?: continue
                var code = codeRaw.uppercase()
                val hasSpn = m.groups["spn"] != null
                val isHexOrAlpha = code.startsWith("0X") || code[0] in "PUBC" && code.length == 5 && !code.all { it.isDigit() }
                var ocrNote = ""
                if (!isHexOrAlpha && code.any { it in "OIL" } ) {
                    val fixed = code.replace('O', '0').replace('I', '1').replace('L', '1')
                    if (fixed.length >= 4 && fixed.count { it.isDigit() } * 2 >= code.length) {
                        ocrNote = "تم تصحيح OCR: $codeRaw ← $fixed"; code = fixed
                    } else {
                        review.add(NeedsReviewItem(line, "رمز غير رقمي بعد OCR: $codeRaw")); continue
                    }
                }
                val precededByModule = moduleThisLine &&
                    line.substring(lastModEnd.coerceAtMost(m.range.first), m.range.first).matches(Regex("[\\s:/\\-]*"))
                val isNumeric = code.all { it.isDigit() }
                val standalone = line.matches(Regex("""[\s:/\-]*(SPN\s*[:#\-]?\s*)?""" + Regex.escape(codeRaw) + """.*""", RegexOption.IGNORE_CASE)) ||
                    m.range.first == 0
                val fmi = m.groups["fmi"]?.value?.toIntOrNull()?.takeIf { it in 0..31 }
                if (m.groups["fmi"] != null && fmi == null) {
                    review.add(NeedsReviewItem(line, "FMI خارج المدى 0..31: ${m.groups["fmi"]?.value}")); 
                }

                if (isNumeric) {
                    val strong = hasSpn || precededByModule || m.groups["fmi"] != null || code.length == 5
                    val yearLike = code.length == 4 && code.toInt() in 1990..2035
                    val listMember = carriedModule != null && (standalone || numericTokensOnLine > 1 && !yearLike)
                    val accept = when {
                        strong -> true
                        yearLike -> false
                        code.length >= 3 && listMember -> true
                        code.length < 3 -> carriedModule != null && standalone && numericTokensOnLine == 1 && line.length <= 12
                        else -> false
                    }
                    if (!accept) {
                        review.add(NeedsReviewItem(line, "رقم غير مؤكد كونه كود عطل أو قيمة قياس/سنة: $codeRaw"))
                        continue
                    }
                }
                consumedAny = true
                lastEnd = m.range.last + 1
                val moduleToken = lineModule ?: defaultModule
                val ref = ModuleAliasRegistry.resolveOrPreserve(moduleToken)
                val occ = m.groups["occ"]?.value?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val system = FaultMatcher.systemFor(code, hasSpn, lineModule != null)
                val canon = FaultMatcher.canonicalCode(code)
                val rowCtx = context.copy(
                    moduleFamilyCode = ref.family,
                    moduleVariantId = ref.variant ?: context.moduleVariantId?.takeIf {
                        ModuleAliasRegistry.resolve(it)?.family == ref.family
                    },
                    codeSystem = system
                )
                val match = FaultMatcher.match(index, rowCtx, code, fmi)
                val dedupKey = "${ref.family}|${rowCtx.moduleVariantId}|${system}|$canon|${fmi ?: -1}"
                val dup = !seen.add(dedupKey)
                val entry = match.exactMatch
                val defn = entry ?: match.candidates.firstOrNull().takeIf { match.quality == FaultMatchQuality.FMI_MISMATCH }
                val known = match.quality != FaultMatchQuality.NOT_FOUND && match.quality != FaultMatchQuality.CONTEXT_MISMATCH && match.quality != FaultMatchQuality.AMBIGUOUS
                rows.add(
                    BatchFaultRow(
                        rowId = UUID.randomUUID().toString(),
                        serial = serial++,
                        moduleCode = ref.variantOrFamily.let { if (lineModule == null) defaultModule else it },
                        rawCode = TextNormalizer.normalizeFaultCodePreserveLeadingZeros(codeRaw).let { if (ocrNote.isNotEmpty()) code else it },
                        fmi = fmi,
                        occurrenceCount = occ,
                        status = status,
                        moduleVariant = ref.variant,
                        codeSystem = system,
                        canonicalCode = canon,
                        matchQuality = match.quality,
                        autoDescriptionAr = when {
                            entry != null -> entry.titleAr
                            defn != null -> "${defn.titleAr} (تعريف المكون فقط — FMI مختلف)"
                            match.quality == FaultMatchQuality.AMBIGUOUS -> "عدة تعريفات محتملة — حدّد الوحدة/الإصدار/نظام الكود"
                            else -> "كود غير موجود في قاعدة المعرفة الحالية — يرجى التحقق من الكتالوج أو استيراد حزمة بيانات"
                        },
                        severity = entry?.severity,
                        matchedFaultId = entry?.id,
                        isUnknown = !known,
                        isDuplicate = dup,
                        notes = listOfNotNull(
                            ocrNote.takeIf { it.isNotEmpty() },
                            if (lineModule == null) "الوحدة غير مذكورة — افتُرض $defaultModule" else null,
                            match.warnings.takeIf { it.isNotEmpty() }?.joinToString(" | ")
                        ).joinToString(" | ")
                    )
                )
            }
            if (!consumedAny && tokens.isEmpty()) unparsed.add(UnparsedInput(line))
        }
        return ParseResult(rows, review, unparsed)
    }

    /** Back-compat wrapper: returns the entry only when the match is safe to use for diagnostics. */
    fun findBestCatalogMatch(
        catalog: List<FaultCodeEntry>,
        moduleCode: String,
        rawCode: String,
        fmi: Int?
    ): FaultCodeEntry? {
        val ref = ModuleAliasRegistry.resolveOrPreserve(moduleCode)
        val ctx = FaultLookupContext(moduleFamilyCode = ref.family, moduleVariantId = ref.variant)
        return FaultMatcher.match(catalog, ctx, rawCode, fmi).exactMatch
    }

    private fun inferStatus(line: String): FaultStatus {
        val a = activeRe.containsMatchIn(line)
        val s = storedRe.containsMatchIn(line)
        val i = intermittentRe.containsMatchIn(line)
        return when {
            (a && s) || (a && i) || (s && i) -> FaultStatus.UNKNOWN
            a -> FaultStatus.ACTIVE
            s -> FaultStatus.STORED
            i -> FaultStatus.INTERMITTENT
            else -> FaultStatus.UNKNOWN
        }
    }
}
