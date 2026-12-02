package com.example.data.pack

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultCodeKey
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultSeverity
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.TechnicalDocumentRecord
import com.example.core.model.VerificationStatus
import com.example.core.diagnostic.FaultMatcher
import com.example.core.diagnostic.ModuleAliasRegistry
import com.example.core.pack.CsvParser
import com.example.core.pack.PackMergePolicy
import com.example.core.pack.PackRejectedException
import com.example.core.pack.ZipPackInspector
import com.example.core.validation.KnowledgeBaseValidator
import com.example.data.local.InstalledPackEntity
import com.example.data.local.ManDiagnosticDao
import com.example.data.local.TechnicalDocumentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

data class PackImportOutcome(
    val success: Boolean,
    val messageAr: String,
    val importedBundle: KnowledgeBaseBundle? = null,
    val importedDocument: TechnicalDocumentRecord? = null,
    val importedCsvFaultsCount: Int = 0
)

/**
 * Section 28: Secure Offline Knowledge Pack Manager.
 * - Loads bundled assets/knowledge-base/bundle.json
 * - Supports importing JSON, ZIP (with Zip Slip & size bomb defense), PDF, CSV, and DBC files via SAF
 * - Validates schema & referential integrity before commit; rolls back cleanly on failure
 * - NEVER deletes user trucks, sessions, or workshop notes during encyclopedia updates
 * - NEVER executes dynamic code from imported packs
 */
class KnowledgePackManager(
    private val context: Context,
    private val dao: ManDiagnosticDao
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    companion object {
        private const val MAX_PACK_BYTES = 25L * 1024L * 1024L // 25 MB safety ceiling
        private const val MAX_ZIP_ENTRIES = 200
    }

    suspend fun loadBundledKnowledgeBase(): KnowledgeBaseBundle = withContext(Dispatchers.IO) {
        val raw = context.assets.open("knowledge-base/man_kb_bundle.json").bufferedReader().use { it.readText() }
        json.decodeFromString<KnowledgeBaseBundle>(raw)
    }

    private fun packsDir(): File = File(context.filesDir, "packs").apply { mkdirs() }

    /** Crash recovery: an interrupted activation leaves .tmp/.bak files; restore the last good overlay. */
    suspend fun loadActiveOverlayBundleIfExists(): KnowledgeBaseBundle? = withContext(Dispatchers.IO) {
        val dir = packsDir()
        val active = File(dir, "active_overlay.json")
        val backup = File(dir, "active_overlay.bak")
        File(dir, "active_overlay.tmp").delete()
        fun read(f: File): KnowledgeBaseBundle? =
            if (!f.exists()) null else runCatching { json.decodeFromString<KnowledgeBaseBundle>(f.readText(Charsets.UTF_8)) }.getOrNull()
        read(active) ?: run {
            val restored = read(backup)
            if (restored != null) backup.copyTo(active, overwrite = true)
            else if (active.exists()) active.renameTo(File(dir, "active_overlay.corrupt"))
            restored
        }
    }

    /** Stage -> verify (re-decode + validate) -> backup -> atomic rename. Throws on any problem; active file stays intact. */
    private fun commitOverlayTransactionally(merged: KnowledgeBaseBundle) {
        val dir = packsDir()
        val active = File(dir, "active_overlay.json")
        val backup = File(dir, "active_overlay.bak")
        val tmp = File(dir, "active_overlay.tmp")
        try {
            tmp.writeText(json.encodeToString(KnowledgeBaseBundle.serializer(), merged), Charsets.UTF_8)
            val verify = json.decodeFromString<KnowledgeBaseBundle>(tmp.readText(Charsets.UTF_8))
            check(KnowledgeBaseValidator.validateBundle(verify).isValid) { "فشل التحقق من الملف المرحلي" }
            if (active.exists()) active.copyTo(backup, overwrite = true)
            if (!tmp.renameTo(active)) { tmp.copyTo(active, overwrite = true); tmp.delete() }
        } catch (e: Exception) {
            tmp.delete()
            if (backup.exists() && !active.exists()) backup.copyTo(active, overwrite = true)
            throw e
        }
    }

    suspend fun importFileViaSaf(
        uri: Uri,
        displayName: String,
        currentBaseBundle: KnowledgeBaseBundle
    ): PackImportOutcome = withContext(Dispatchers.IO) {
        val lower = displayName.lowercase()
        when {
            lower.endsWith(".json") -> importJsonPack(uri, displayName, currentBaseBundle)
            lower.endsWith(".zip") -> importZipPack(uri, displayName, currentBaseBundle)
            lower.endsWith(".pdf") -> importPdfDocument(uri, displayName)
            lower.endsWith(".csv") -> importCsvFaults(uri, displayName, currentBaseBundle)
            lower.endsWith(".dbc") -> importDbcReferenceDocument(uri, displayName)
            else -> PackImportOutcome(
                success = false,
                messageAr = "صيغة الملف غير مدعومة ($displayName). الصيغ المدعومة: JSON, ZIP, PDF, CSV, DBC."
            )
        }
    }

    private suspend fun importJsonPack(
        uri: Uri,
        displayName: String,
        baseBundle: KnowledgeBaseBundle
    ): PackImportOutcome {
        val bytes = readBoundedBytes(uri)
            ?: return PackImportOutcome(false, "حجم الحزمة يتجاوز الحد الآمن (25 MB) أو تعذر قراءة الملف.")

        val sha = sha256Hex(bytes)
        val rawText = bytes.toString(Charsets.UTF_8)
        val parsed = runCatching { json.decodeFromString<KnowledgeBaseBundle>(rawText) }.getOrElse { ex ->
            return PackImportOutcome(false, "فشل تحليل بنية JSON للحزمة: ${ex.localizedMessage}")
        }

        val mergeOutcome = PackMergePolicy.merge(baseBundle, parsed)
        val merged = KnowledgeBaseValidator.sanitizeProvenance(mergeOutcome.bundle).bundle
        val validation = KnowledgeBaseValidator.validateBundle(merged)
        if (!validation.isValid) {
            val firstErr = validation.issues.firstOrNull { it.severity == "ERROR" }?.messageAr ?: "خطأ في سلامة العلاقات"
            return PackImportOutcome(false, "تم إلغاء التثبيت (Rollback) لفشل التحقق: $firstErr")
        }

        val overlayDir = packsDir()
        val activeFile = File(overlayDir, "active_overlay.json")
        val backupFile = File(overlayDir, "active_overlay.bak")

        return try {
            commitOverlayTransactionally(merged)
            dao.activatePackAtomically(
                InstalledPackEntity(
                    packId = parsed.manifest.packId.ifBlank { "pack_${UUID.randomUUID()}" },
                    version = parsed.manifest.version,
                    schemaVersion = parsed.manifest.schemaVersion,
                    manufacturer = parsed.manifest.manufacturer,
                    titleAr = parsed.manifest.titleAr.ifBlank { displayName },
                    installedAtMillis = System.currentTimeMillis(),
                    localJsonPath = activeFile.absolutePath,
                    sha256 = sha,
                    isActive = true
                )
            )
            PackImportOutcome(
                success = true,
                messageAr = "تم تثبيت حزمة المعرفة (${parsed.manifest.version}) مع الحفاظ على بيانات الورشة. مضاف: ${mergeOutcome.addedCount} • تعارضات لم تُستبدل: ${mergeOutcome.conflicts.size} • سجلات خُفض توثيقها: ${mergeOutcome.statusClampedCount} (الحزم غير الموقعة لا ترفع مستوى التوثيق).",
                importedBundle = merged
            )
        } catch (e: Exception) {
            // Rollback to the previous overlay
            if (backupFile.exists()) backupFile.copyTo(activeFile, overwrite = true)
            PackImportOutcome(false, "فشل حفظ الحزمة وتم التراجع التلقائي (Rollback): ${e.localizedMessage}")
        }
    }

    private suspend fun importZipPack(
        uri: Uri,
        displayName: String,
        baseBundle: KnowledgeBaseBundle
    ): PackImportOutcome {
        val stream = context.contentResolver.openInputStream(uri)
            ?: return PackImportOutcome(false, "تعذر فتح ملف ZIP.")
        // Knowledge Pack v2: strict whitelist, size/entry/ratio limits, checksums, schema version.
        val assembled = try {
            val inspected = stream.use { ZipPackInspector.inspect(it) }
            ZipPackInspector.assemble(inspected) to inspected
        } catch (e: PackRejectedException) {
            return PackImportOutcome(false, "تم رفض الحزمة قبل التثبيت: ${e.message}")
        } catch (e: Exception) {
            return PackImportOutcome(false, "فشل فحص ملف ZIP: ${e.localizedMessage}")
        }
        val (parsed, inspected) = assembled
        // No trusted publisher keys are shipped: packs are never trusted, so verification levels are clamped.
        val mergeOutcome = PackMergePolicy.merge(baseBundle, parsed, trusted = false)
        val merged = KnowledgeBaseValidator.sanitizeProvenance(mergeOutcome.bundle).bundle
        val report = KnowledgeBaseValidator.validateBundle(merged)
        if (!report.isValid) {
            return PackImportOutcome(false, "تم رفض حزمة ZIP (Rollback): ${report.issues.firstOrNull { it.severity == "ERROR" }?.messageAr}")
        }
        val activeFile = File(packsDir(), "active_overlay.json")
        val backupFile = File(packsDir(), "active_overlay.bak")
        return try {
            commitOverlayTransactionally(merged)
            dao.activatePackAtomically(
                InstalledPackEntity(
                    packId = parsed.manifest.packId,
                    version = parsed.manifest.version,
                    schemaVersion = parsed.manifest.schemaVersion,
                    manufacturer = parsed.manifest.manufacturer,
                    titleAr = parsed.manifest.titleAr.ifBlank { displayName },
                    installedAtMillis = System.currentTimeMillis(),
                    localJsonPath = activeFile.absolutePath,
                    sha256 = sha256Hex(inspected.files.getValue("manifest.json")),
                    isActive = true
                )
            )
            PackImportOutcome(
                success = true,
                messageAr = "تم التحقق من حزمة ZIP v2 وتثبيتها (${parsed.manifest.version}). مضاف: ${mergeOutcome.addedCount} • تعارضات لم تُستبدل: ${mergeOutcome.conflicts.size} • التوقيع: ${inspected.signatureStatus.name}.",
                importedBundle = merged
            )
        } catch (e: Exception) {
            if (backupFile.exists()) backupFile.copyTo(activeFile, overwrite = true)
            PackImportOutcome(false, "فشل تفعيل الحزمة وتم التراجع: ${e.localizedMessage}")
        }
    }

    private suspend fun importPdfDocument(uri: Uri, displayName: String): PackImportOutcome {
        val bytes = readBoundedBytes(uri)
            ?: return PackImportOutcome(false, "ملف PDF كبير جداً أو تعذر قراءته.")
        val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
        val safeName = "doc_${System.currentTimeMillis()}_${displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")}"
        val destFile = File(docsDir, safeName)
        FileOutputStream(destFile).use { it.write(bytes) }

        val pages = runCatching {
            ParcelFileDescriptor.open(destFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            }
        }.getOrDefault(0)

        val record = TechnicalDocumentRecord(
            id = UUID.randomUUID().toString(),
            title = displayName.removeSuffix(".pdf"),
            documentType = "PDF",
            localPath = destFile.absolutePath,
            pageCount = pages,
            truckFamilyTag = "MAN",
            moduleTag = "كتالوج مستورد",
            importedAtMillis = System.currentTimeMillis(),
            sha256 = sha256Hex(bytes)
        )
        dao.upsertDocument(
            TechnicalDocumentEntity(
                id = record.id,
                title = record.title,
                documentType = record.documentType,
                localPath = record.localPath,
                pageCount = record.pageCount,
                truckFamilyTag = record.truckFamilyTag,
                moduleTag = record.moduleTag,
                importedAtMillis = record.importedAtMillis,
                sha256 = record.sha256
            )
        )
        return PackImportOutcome(
            success = true,
            messageAr = "تم استيراد وثيقة PDF بنجاح ($pages صفحة) وحفظها للعرض المحلي.",
            importedDocument = record
        )
    }

    private suspend fun importCsvFaults(
        uri: Uri,
        displayName: String,
        baseBundle: KnowledgeBaseBundle
    ): PackImportOutcome {
        val bytes = readBoundedBytes(uri)
            ?: return PackImportOutcome(false, "تعذر قراءة ملف CSV.")
        val table = try {
            CsvParser.parse(bytes.toString(Charsets.UTF_8))
        } catch (e: CsvParser.CsvFormatException) {
            return PackImportOutcome(false, "ملف CSV غير صالح: ${e.message}")
        }
        if (table.size < 2) return PackImportOutcome(false, "ملف CSV فارغ أو لا يحتوي على صفوف بيانات.")
        val header = table[0].map { it.trim().lowercase() }
        val required = listOf("module", "code", "fmi", "titlear")
        val missing = required.filter { it !in header }
        if (missing.isNotEmpty()) {
            return PackImportOutcome(false, "أعمدة مطلوبة مفقودة: ${missing.joinToString()} (module,code,fmi,titleAr[,titleEn,descriptionAr,source]).")
        }
        fun col(row: List<String>, name: String): String = header.indexOf(name).let { if (it < 0) "" else row.getOrElse(it) { "" } }

        val errors = mutableListOf<String>()
        val imported = mutableListOf<FaultCodeEntry>()
        val seen = mutableSetOf<String>()
        table.drop(1).forEachIndexed { idx, row ->
            val line = idx + 2
            if (row.size != header.size) { errors.add("سطر $line: عدد الأعمدة ${row.size} بدل ${header.size}"); return@forEachIndexed }
            val ref = ModuleAliasRegistry.resolveOrPreserve(col(row, "module").ifBlank { "UNKNOWN" })
            val code = col(row, "code")
            if (code.isBlank()) { errors.add("سطر $line: الكود فارغ"); return@forEachIndexed }
            val fmiText = col(row, "fmi")
            val fmi = fmiText.toIntOrNull()
            if (fmiText.isNotBlank() && (fmi == null || fmi !in 0..31)) { errors.add("سطر $line: FMI خارج المدى 0..31 ($fmiText)"); return@forEachIndexed }
            val titleAr = col(row, "titlear")
            if (titleAr.isBlank()) { errors.add("سطر $line: العنوان فارغ"); return@forEachIndexed }
            val dedup = "${ref.variantOrFamily}|${FaultMatcher.canonicalCode(code)}|${fmi ?: -1}"
            if (!seen.add(dedup)) { errors.add("سطر $line: تكرار لنفس (وحدة+كود+FMI)"); return@forEachIndexed }
            imported.add(
                FaultCodeEntry(
                    id = "csv_${dedup.hashCode().toUInt()}_$line",
                    key = FaultCodeKey(
                        manufacturer = "MAN", vehicleGeneration = "ALL", engineVariant = "ALL",
                        moduleVariant = ref.variantOrFamily, codeSystem = FaultCodeSystem.MAN_MANUFACTURER,
                        code = code, fmi = fmi
                    ),
                    issuingModuleCode = ref.family,
                    titleAr = titleAr,
                    titleEn = col(row, "titleen").ifBlank { titleAr },
                    descriptionAr = col(row, "descriptionar").ifBlank { titleAr },
                    severity = FaultSeverity.MEDIUM,
                    symptomsAr = emptyList(), possibleCausesAr = emptyList(), relatedSensorIds = emptyList(),
                    relatedComponentNamesAr = emptyList(), relatedDiagramIds = emptyList(),
                    diagnosticStepsAr = emptyList(), expectedValuesAr = emptyList(), possibleRepairsAr = emptyList(),
                    postRepairVerificationAr = emptyList(), relatedFaultCodes = emptyList(),
                    // Imported data is never auto-trusted.
                    verificationStatus = VerificationStatus.UNVERIFIED
                )
            )
        }
        if (imported.isEmpty()) {
            return PackImportOutcome(false, "لم تُقبل أي صفوف. ${errors.take(3).joinToString(" | ")}")
        }
        val mergeOutcome = PackMergePolicy.merge(baseBundle, baseBundle.copy(faultCodes = imported))
        val merged = KnowledgeBaseValidator.sanitizeProvenance(mergeOutcome.bundle).bundle
        if (!KnowledgeBaseValidator.validateBundle(merged).isValid) {
            return PackImportOutcome(false, "فشل التحقق من سلامة البيانات بعد دمج CSV — لم يتغير شيء.")
        }
        return try {
            commitOverlayTransactionally(merged)
            PackImportOutcome(
                success = true,
                messageAr = "تم استيراد ${mergeOutcome.addedCount} كود من ($displayName) بتصنيف UNVERIFIED. صفوف مرفوضة: ${errors.size} • تعارضات مع الكتالوج: ${mergeOutcome.conflicts.size}.",
                importedBundle = merged,
                importedCsvFaultsCount = mergeOutcome.addedCount
            )
        } catch (e: Exception) {
            PackImportOutcome(false, "فشل حفظ بيانات CSV وتم التراجع: ${e.localizedMessage}")
        }
    }

    private suspend fun importDbcReferenceDocument(uri: Uri, displayName: String): PackImportOutcome {
        val bytes = readBoundedBytes(uri)
            ?: return PackImportOutcome(false, "تعذر قراءة ملف DBC.")
        val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
        val destFile = File(docsDir, "dbc_${System.currentTimeMillis()}_${displayName.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
        destFile.writeBytes(bytes)

        val boCount = bytes.toString(Charsets.UTF_8).lines().count { it.trim().startsWith("BO_ ") }
        val record = TechnicalDocumentRecord(
            id = UUID.randomUUID().toString(),
            title = "$displayName ($boCount CAN Messages)",
            documentType = "DBC",
            localPath = destFile.absolutePath,
            pageCount = boCount,
            truckFamilyTag = "J1939 / CAN",
            moduleTag = "DBC",
            importedAtMillis = System.currentTimeMillis(),
            sha256 = sha256Hex(bytes)
        )
        dao.upsertDocument(
            TechnicalDocumentEntity(
                id = record.id,
                title = record.title,
                documentType = record.documentType,
                localPath = record.localPath,
                pageCount = record.pageCount,
                truckFamilyTag = record.truckFamilyTag,
                moduleTag = record.moduleTag,
                importedAtMillis = record.importedAtMillis,
                sha256 = record.sha256
            )
        )
        return PackImportOutcome(
            success = true,
            messageAr = "تم حفظ ملف تعريفات CAN DBC ($boCount رسالة BO_) بنجاح للاستخدام المحلي.",
            importedDocument = record
        )
    }

    private fun readBoundedBytes(uri: Uri): ByteArray? {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            var n: Int
            while (input.read(buf).also { n = it } != -1) {
                total += n
                if (total > MAX_PACK_BYTES) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
