package com.example.core.pack

import com.example.core.common.TextNormalizer
import com.example.core.diagnostic.FaultCatalogIndex
import com.example.core.diagnostic.ModuleRegistry
import com.example.core.model.CoverageStatus
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultCodeKey
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultSeverity
import com.example.core.model.SourceReference
import com.example.core.model.VerificationStatus
import java.security.MessageDigest

data class CsvImportResult(
    val faults: List<FaultCodeEntry>,
    val sources: List<SourceReference>,
    val rejectedAr: List<String>,
    val duplicateCount: Int
)

/** Imported rows are never trusted: REFERENCE_ONLY when a source is named, UNVERIFIED otherwise. */
object CsvFaultImporter {

    private val required = listOf("module", "code", "fmi", "titlear")
    private val codePattern = Regex("^(?:[0-9]{1,7}|[PUBC][0-3][0-9A-F]{3}|0X[0-9A-F]{4,6})$")

    fun import(text: String): CsvImportResult {
        val rows = Rfc4180Csv.parse(text)
        require(rows.size >= 2) { "ملف CSV فارغ أو بلا صفوف بيانات." }
        val header = rows.first().map { it.trim().lowercase() }
        require(header.toSet().size == header.size) { "أعمدة مكررة في ترويسة CSV." }
        val missing = required.filter { it !in header }
        require(missing.isEmpty()) { "أعمدة مطلوبة مفقودة: ${missing.joinToString()}" }

        val faults = LinkedHashMap<String, FaultCodeEntry>()
        val sources = LinkedHashMap<String, SourceReference>()
        val rejected = mutableListOf<String>()
        var duplicates = 0

        rows.drop(1).forEachIndexed { index, cols ->
            val rowNumber = index + 2
            if (cols.size != header.size) {
                rejected.add("الصف $rowNumber: عدد الأعمدة ${cols.size} بدل ${header.size}.")
                return@forEachIndexed
            }
            fun col(name: String) = header.indexOf(name).takeIf { it >= 0 }?.let { cols[it].trim() }.orEmpty()

            val module = ModuleRegistry.resolve(col("module"))?.code
            val code = TextNormalizer.normalizeDigits(col("code")).uppercase()
            val fmiText = TextNormalizer.normalizeDigits(col("fmi"))
            val fmi = fmiText.toIntOrNull()
            val title = col("titlear")
            val problem = when {
                module == null -> "الوحدة مفقودة"
                !codePattern.matches(code) -> "كود غير صالح ($code)"
                fmiText.isNotEmpty() && (fmi == null || fmi !in 0..31) -> "FMI خارج المجال ($fmiText)"
                title.isEmpty() -> "العنوان مفقود"
                else -> null
            }
            if (problem != null || module == null) {
                rejected.add("الصف $rowNumber: $problem.")
                return@forEachIndexed
            }
            val sourceTitle = col("source")
            val sourceId = sourceTitle.takeIf { it.isNotEmpty() }?.let { "SRC_USER_" + shortHash("$it|${col("sourcepage")}") }
            if (sourceId != null) {
                sources[sourceId] = SourceReference(
                    sourceId = sourceId, sourceTitle = sourceTitle, pageNumber = col("sourcepage").ifEmpty { null },
                    manufacturer = "USER", verificationStatus = VerificationStatus.REFERENCE_ONLY
                )
            }
            val system = FaultCatalogIndex.systemHint(code, false) ?: FaultCodeSystem.MAN_MANUFACTURER
            val generation = col("generation").ifEmpty { "ALL" }
            val engine = col("engine").ifEmpty { "ALL" }
            val identity = "$module|$system|${FaultCatalogIndex.canonicalCode(code)}|${fmi ?: ""}|$generation|$engine"
            if (identity in faults) {
                duplicates++
                rejected.add("الصف $rowNumber: تكرار لنفس المفتاح المركب.")
                return@forEachIndexed
            }
            faults[identity] = FaultCodeEntry(
                id = "csv_" + shortHash(identity),
                key = FaultCodeKey("MAN", generation, engine, module, system, code, fmi),
                issuingModuleCode = module,
                titleAr = title,
                titleEn = col("titleen").ifEmpty { title },
                descriptionAr = col("descriptionar").ifEmpty { title },
                severity = FaultSeverity.MEDIUM,
                symptomsAr = emptyList(), possibleCausesAr = emptyList(), relatedSensorIds = emptyList(),
                relatedComponentNamesAr = emptyList(), relatedDiagramIds = emptyList(), diagnosticStepsAr = emptyList(),
                expectedValuesAr = emptyList(), possibleRepairsAr = emptyList(), postRepairVerificationAr = emptyList(),
                relatedFaultCodes = emptyList(),
                sourceRefs = listOfNotNull(sourceId),
                verificationStatus = if (sourceId != null) VerificationStatus.REFERENCE_ONLY else VerificationStatus.UNVERIFIED,
                coverageStatus = CoverageStatus.CODE_DEFINITION_ONLY
            )
        }
        return CsvImportResult(faults.values.toList(), sources.values.toList(), rejected, duplicates)
    }

    private fun shortHash(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8)).take(8).joinToString("") { "%02x".format(it) }
}
