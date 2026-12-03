package com.example.core.diagnostic

import com.example.core.common.TextNormalizer
import com.example.core.model.BatchFaultRow
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultLookupContext
import com.example.core.model.FaultMatchResult
import com.example.core.model.FaultStatus
import com.example.core.model.NeedsReviewItem
import com.example.core.model.ParseResult
import com.example.core.model.UnparsedInput
import java.util.UUID

/**
 * Offline parser for pasted / OCR text from Launch, MAN-cats and dashboard screens.
 * Nothing is discarded silently: tokens that might be measurements go to [ParseResult.needsReview]
 * and lines that cannot be interpreted go to [ParseResult.unparsed].
 */
object FaultCodeParser {

    private val moduleAlternation = ModuleRegistry.spellings.joinToString("|") { Regex.escape(it) }

    private val tokenPattern = Regex(
        "(?<date>(?<![0-9])(?:[0-9]{4}[-/.][0-9]{1,2}[-/.][0-9]{1,2}|[0-9]{1,2}[-/.][0-9]{1,2}[-/.][0-9]{4})(?![0-9]))" +
            "|(?<time>(?<![0-9])[0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?(?![0-9]))" +
            "|(?<count>(?<![A-Z])(?:OCCURRENCES|COUNT|OCC|تكرار|عدد|X|×)\\s*[:=]?\\s*(?<countValue>[0-9]{1,3})(?![0-9A-Z]))" +
            "|(?<measure>(?<![A-Z0-9.])[+\\-]?[0-9]+(?:\\.[0-9]+)?\\s*(?:KM/H|KM|VDC|MV|V|BAR|KPA|MPA|RPM|°C|°|KOHM|OHM|Ω|MM|MG|MA|HZ|LITERS?|L|%|فولت|بار|كم|أوم|لتر)(?![A-Z0-9])|(?<![A-Z0-9])[0-9]+\\.[0-9]+)" +
            "|(?<fmi>(?<![A-Z])FMI\\s*[:#=\\-]?\\s*(?<fmiValue>[0-9]{1,2})(?![0-9]))" +
            "|(?<spn>(?<![A-Z])SPN\\s*[:#\\-]?)" +
            "|(?<hex>(?<![A-Z0-9])0X[0-9A-F]{4,6}(?![A-Z0-9]))" +
            "|(?<obd>(?<![A-Z0-9])[PUBC][0-3][0-9A-F]{3}(?![A-Z0-9])(?:-(?<obdFtb>[0-9A-F]{2})(?![A-Z0-9]))?)" +
            "|(?<module>(?<![A-Z])(?:$moduleAlternation)(?![A-Z]))" +
            "|(?<number>(?<![A-Z0-9])(?<num>[0-9]{1,7})(?:\\s*[-/]\\s*(?<suffix>[0-9]{1,2})(?![0-9.]))?(?![A-Z0-9]))",
        RegexOption.IGNORE_CASE
    )

    private val listFiller = Regex("^[\\s,;:|/\\-_.()\\[\\]#*•،؛]*$")
    private val statusWords = Regex(
        "(?i)inactive|not active|active|stored|passive|intermittent|historic|current|aktuell|gespeichert|sporadisch|" +
            "غير نشط|غير حالي|نشط|حالي|مخزن|سابق|متقطع|faults?|codes?|dtcs?|status|أعطال|الأعطال|أكواد|الأكواد|حالة"
    )

    private class Token(val kind: String, val match: MatchResult) {
        fun group(name: String): String? = match.groups[name]?.value
    }

    private val kinds = listOf("date", "time", "count", "measure", "fmi", "spn", "hex", "obd", "module", "number")

    private class Pending(
        var module: String?,
        val raw: String,
        val system: FaultCodeSystem?,
        var fmi: Int?,
        var occurrences: Int = 1,
        val original: String
    )

    fun parse(
        rawText: String,
        faultCatalog: List<FaultCodeEntry>,
        defaultModule: String = "EDC",
        startSerial: Int = 1,
        context: FaultLookupContext = FaultLookupContext()
    ): ParseResult {
        val index = FaultCatalogIndex(faultCatalog)
        val rows = mutableListOf<BatchFaultRow>()
        val review = mutableListOf<NeedsReviewItem>()
        val unparsed = mutableListOf<UnparsedInput>()
        val seen = mutableSetOf<String>()
        var headerModule: String? = null
        var headerStatus = FaultStatus.UNKNOWN
        var serial = startSerial

        TextNormalizer.normalizeDigits(rawText).split(Regex("[\r\n]+")).forEachIndexed { lineIndex, original ->
            val line = original.trim()
            if (line.isEmpty()) return@forEachIndexed
            val lineNumber = lineIndex + 1
            val tokens = tokenPattern.findAll(line).map { m ->
                Token(kinds.first { m.groups[it] != null }, m)
            }.toList()

            val remainder = tokens.foldRight(line) { t, acc -> acc.removeRange(t.match.range) }
            val isPureList = listFiller.matches(statusWords.replace(remainder, ""))
            val lineStatus = inferStatus(line)
            val modulesInLine = tokens.filter { it.kind == "module" }.map { it.match.value.uppercase() }

            var inlineModule: String? = null
            var spnPending = false
            var previousKind: String? = null
            var previousEnd = 0
            val pending = mutableListOf<Pending>()
            val reviewBefore = review.size

            for (token in tokens) {
                val gapIsFiller = listFiller.matches(line.substring(previousEnd, token.match.range.first))
                when (token.kind) {
                    "module" -> inlineModule = token.match.value.uppercase()
                    "spn" -> spnPending = true
                    "count" -> pending.lastOrNull()?.occurrences = token.group("countValue")!!.toInt().coerceAtLeast(1)
                    "fmi" -> {
                        val value = token.group("fmiValue")!!.toInt()
                        val target = pending.lastOrNull()
                        if (value in 0..31 && target != null) target.fmi = value
                        else review.add(NeedsReviewItem(lineNumber, token.match.value, line, "قيمة FMI خارج المجال أو بلا كود سابق."))
                    }
                    "measure", "date", "time" -> if (token.kind == "measure") {
                        review.add(NeedsReviewItem(lineNumber, token.match.value, line, "تبدو قيمة قياس وليست كود عطل."))
                    }
                    "hex", "obd" -> {
                        val value = token.match.value.uppercase().substringBefore('-')
                        pending.add(
                            Pending(
                                inlineModule, value, FaultCatalogIndex.systemHint(value, hadSpnPrefix = false), null,
                                original = token.match.value
                            )
                        )
                        spnPending = false
                    }
                    "number" -> {
                        val num = token.group("num")!!
                        val suffix = token.group("suffix")?.toInt()
                        val fmi = suffix?.takeIf { it in 0..31 }
                        val afterMarker = spnPending || (gapIsFiller && previousKind == "module")
                        val inList = gapIsFiller && previousKind == "number" && pending.isNotEmpty()
                        val hasModuleContext = inlineModule != null || headerModule != null
                        val looksLikeYear = suffix == null && num.length == 4 && num.toInt() in 1990..2035
                        val padded = num.length >= 5 && num.startsWith("0")
                        val startsLine = token.match.range.first == 0
                        val accept = when {
                            suffix != null && fmi == null -> false
                            num.length > 6 -> false
                            afterMarker -> true
                            looksLikeYear -> hasModuleContext && (isPureList || inList)
                            padded -> true
                            isPureList -> num.length >= 2
                            inList -> num.length >= 2
                            fmi != null -> num.length >= 2
                            hasModuleContext || startsLine -> num.length >= 4
                            else -> false
                        }
                        if (accept) {
                            val system = if (spnPending) FaultCodeSystem.SAE_J1939_SPN else null
                            pending.add(Pending(inlineModule, num, system, fmi, original = token.match.value))
                        } else {
                            review.add(
                                NeedsReviewItem(lineNumber, token.match.value, line, "تعذر الحسم هل الرقم كود عطل أم قيمة أخرى.")
                            )
                        }
                        spnPending = false
                    }
                }
                previousKind = token.kind
                previousEnd = token.match.range.last + 1
            }

            if (pending.isEmpty()) {
                val onlyHeader = isPureList && tokens.all { it.kind == "module" }
                when {
                    onlyHeader && modulesInLine.size == 1 -> {
                        headerModule = modulesInLine.single()
                        if (lineStatus != FaultStatus.UNKNOWN) headerStatus = lineStatus
                    }
                    tokens.isEmpty() && lineStatus != FaultStatus.UNKNOWN &&
                        listFiller.matches(statusWords.replace(line, "")) -> headerStatus = lineStatus
                    review.size == reviewBefore -> unparsed.add(UnparsedInput(lineNumber, line))
                }
                return@forEachIndexed
            }

            val singleModule = modulesInLine.distinct().singleOrNull()
            for (item in pending) {
                val module = item.module ?: singleModule ?: headerModule ?: defaultModule.uppercase()
                val status = if (lineStatus != FaultStatus.UNKNOWN) lineStatus else headerStatus
                val canonical = FaultCatalogIndex.canonicalCode(item.raw)
                val match = index.lookup(item.raw, item.fmi, context.forRow(module, item.system))
                val key = "${ModuleRegistry.resolve(module)?.code}|${item.system}|$canonical|${item.fmi}"
                rows.add(
                    BatchFaultRow(
                        rowId = UUID.randomUUID().toString(),
                        serial = serial++,
                        moduleCode = module,
                        rawCode = item.raw,
                        fmi = item.fmi,
                        occurrenceCount = item.occurrences,
                        status = status,
                        isDuplicate = !seen.add(key),
                        canonicalCode = canonical,
                        codeSystem = item.system,
                        originalText = line
                    ).withMatch(match)
                )
            }
        }
        return ParseResult(rows, review, unparsed)
    }

    fun parseTextToBatchRows(
        rawText: String,
        faultCatalog: List<FaultCodeEntry>,
        defaultModule: String = "EDC",
        startSerial: Int = 1,
        context: FaultLookupContext = FaultLookupContext()
    ): List<BatchFaultRow> = parse(rawText, faultCatalog, defaultModule, startSerial, context).rows

    fun FaultLookupContext.forRow(moduleCode: String, system: FaultCodeSystem?): FaultLookupContext {
        val module = ModuleRegistry.resolve(moduleCode)
        // A selected ECU variant refines a family-only module name ("EDC") but never overrides a different one.
        val selected = ModuleRegistry.resolve(moduleVariantId)
        val effective = when {
            module == null -> null
            !module.isSpecificVariant && selected != null && selected.family == module.family -> selected.code
            else -> module.code
        }
        val sameUnit = selected != null && selected.code == effective
        return copy(
            moduleVariantId = effective,
            moduleFamilyCode = module?.family,
            codeSystem = system,
            hardwarePartNumber = hardwarePartNumber.takeIf { sameUnit },
            softwareVersion = softwareVersion.takeIf { sameUnit }
        )
    }

    fun BatchFaultRow.withMatch(match: FaultMatchResult): BatchFaultRow {
        val entry = match.displayEntry
        return copy(
            autoDescriptionAr = entry?.titleAr ?: if (match.candidates.isEmpty()) {
                "كود غير موجود في قاعدة المعرفة الحالية — يرجى التحقق من الكتالوج أو استيراد حزمة بيانات"
            } else match.quality.labelAr(),
            severity = entry?.severity,
            matchedFaultId = match.exactMatch?.id,
            isUnknown = match.candidates.isEmpty(),
            matchQuality = match.quality,
            matchWarningsAr = match.warnings
        )
    }

    private fun inferStatus(line: String): FaultStatus {
        val lower = line.lowercase()
        fun has(vararg words: String) = words.any { lower.contains(it) }
        return when {
            has("intermittent", "sporadisch", "متقطع") -> FaultStatus.INTERMITTENT
            has("inactive", "not active", "غير نشط", "غير حالي") -> FaultStatus.STORED
            has("stored", "passive", "historic", "gespeichert", "مخزن", "سابق") -> FaultStatus.STORED
            has("active", "current", "aktuell", "نشط", "حالي") -> FaultStatus.ACTIVE
            else -> FaultStatus.UNKNOWN
        }
    }
}
