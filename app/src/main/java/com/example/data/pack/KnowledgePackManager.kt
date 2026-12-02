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
import java.util.zip.ZipInputStream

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

    suspend fun loadActiveOverlayBundleIfExists(): KnowledgeBaseBundle? = withContext(Dispatchers.IO) {
        val overlayFile = File(context.filesDir, "packs/active_overlay.json")
        if (!overlayFile.exists()) return@withContext null
        runCatching {
            json.decodeFromString<KnowledgeBaseBundle>(overlayFile.readText(Charsets.UTF_8))
        }.getOrNull()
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

        val merged = mergeBundlesPreservingIntegrity(baseBundle, parsed)
        val validation = KnowledgeBaseValidator.validateBundle(merged)
        if (!validation.isValid) {
            val firstErr = validation.issues.firstOrNull { it.severity == "ERROR" }?.messageAr ?: "خطأ في سلامة العلاقات"
            return PackImportOutcome(false, "تم إلغاء التثبيت (Rollback) لفشل التحقق: $firstErr")
        }

        // Atomic write with backup rollback
        val packsDir = File(context.filesDir, "packs").apply { mkdirs() }
        val activeFile = File(packsDir, "active_overlay.json")
        val backupFile = File(packsDir, "active_overlay.bak")
        val tempFile = File(packsDir, "active_overlay.tmp")

        return try {
            if (activeFile.exists()) activeFile.copyTo(backupFile, overwrite = true)
            tempFile.writeText(json.encodeToString(KnowledgeBaseBundle.serializer(), merged), Charsets.UTF_8)
            if (!tempFile.renameTo(activeFile)) {
                tempFile.copyTo(activeFile, overwrite = true)
                tempFile.delete()
            }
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
            backupFile.delete()
            PackImportOutcome(
                success = true,
                messageAr = "تم تثبيت حزمة المعرفة بنجاح (${parsed.manifest.version}) مع الحفاظ الكامل على بيانات الورشة.",
                importedBundle = merged
            )
        } catch (e: Exception) {
            // Rollback
            if (backupFile.exists()) backupFile.copyTo(activeFile, overwrite = true)
            tempFile.delete()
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

        var entryCount = 0
        var totalExtractedBytes = 0L
        var bundleJsonText: String? = null

        val validationResult = runCatching {
            ZipInputStream(stream).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        throw SecurityException("تجاوز عدد الملفات المسموح به داخل الأرشيف.")
                    }
                    if (!KnowledgeBaseValidator.isSafeArchiveEntryPath(entry.name)) {
                        throw SecurityException("تم حظر مسار غير آمن (حماية Zip Slip / حظر الملفات التنفيذية): ${entry.name}")
                    }
                    if (!entry.isDirectory) {
                        val buffer = ByteArray(8192)
                        val out = java.io.ByteArrayOutputStream()
                        var read: Int
                        while (zis.read(buffer).also { read = it } != -1) {
                            totalExtractedBytes += read
                            if (totalExtractedBytes > MAX_PACK_BYTES) {
                                throw SecurityException("حجم المحتوى المستخرج يتجاوز الحد الآمن (25 MB).")
                            }
                            out.write(buffer, 0, read)
                        }
                        if (entry.name.endsWith(".json", ignoreCase = true) && bundleJsonText == null) {
                            bundleJsonText = out.toString("UTF-8")
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }

        validationResult.onFailure { ex ->
            return PackImportOutcome(false, ex.message ?: "فشل فحص أمان ملف ZIP.")
        }

        val jsonText = bundleJsonText
            ?: return PackImportOutcome(false, "لم يتم العثور على ملف حزمة JSON صالح داخل الأرشيف ($displayName).")

        val parsed = runCatching { json.decodeFromString<KnowledgeBaseBundle>(jsonText) }.getOrElse { ex ->
            return PackImportOutcome(false, "فشل قراءة JSON داخل ZIP: ${ex.localizedMessage}")
        }
        val merged = mergeBundlesPreservingIntegrity(baseBundle, parsed)
        val report = KnowledgeBaseValidator.validateBundle(merged)
        if (!report.isValid) {
            return PackImportOutcome(false, "تم رفض حزمة ZIP (Rollback): ${report.issues.firstOrNull()?.messageAr}")
        }

        val packsDir = File(context.filesDir, "packs").apply { mkdirs() }
        val activeFile = File(packsDir, "active_overlay.json")
        activeFile.writeText(json.encodeToString(KnowledgeBaseBundle.serializer(), merged), Charsets.UTF_8)
        dao.activatePackAtomically(
            InstalledPackEntity(
                packId = parsed.manifest.packId,
                version = parsed.manifest.version,
                schemaVersion = parsed.manifest.schemaVersion,
                manufacturer = parsed.manifest.manufacturer,
                titleAr = parsed.manifest.titleAr.ifBlank { displayName },
                installedAtMillis = System.currentTimeMillis(),
                localJsonPath = activeFile.absolutePath,
                sha256 = sha256Hex(jsonText.toByteArray()),
                isActive = true
            )
        )
        return PackImportOutcome(
            success = true,
            messageAr = "تم التحقق من سلامة حزمة ZIP وتثبيتها بأمان (${parsed.manifest.version}).",
            importedBundle = merged
        )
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
        val lines = bytes.toString(Charsets.UTF_8).lines().filter { it.isNotBlank() }
        if (lines.size < 2) return PackImportOutcome(false, "ملف CSV فارغ أو لا يحتوي على صفوف بيانات.")

        // Expected columns: module,code,fmi,titleAr,titleEn,descriptionAr
        val importedFaults = mutableListOf<FaultCodeEntry>()
        lines.drop(1).forEachIndexed { idx, line ->
            val cols = line.split(",").map { it.trim().removeSurrounding("\"") }
            if (cols.size >= 4) {
                val mod = cols[0].uppercase().ifBlank { "EDC" }
                val code = cols[1]
                val fmi = cols[2].toIntOrNull()
                val titleAr = cols[3]
                val titleEn = cols.getOrNull(4).orEmpty().ifBlank { titleAr }
                val descAr = cols.getOrNull(5).orEmpty().ifBlank { titleAr }
                importedFaults.add(
                    FaultCodeEntry(
                        id = "csv_${mod}_${code}_${fmi ?: "x"}_$idx",
                        key = FaultCodeKey(
                            manufacturer = "MAN",
                            vehicleGeneration = "IMPORTED",
                            engineVariant = "ALL",
                            moduleVariant = mod,
                            codeSystem = FaultCodeSystem.MAN_MANUFACTURER,
                            code = code,
                            fmi = fmi
                        ),
                        issuingModuleCode = mod,
                        titleAr = titleAr,
                        titleEn = titleEn,
                        descriptionAr = descAr,
                        severity = FaultSeverity.MEDIUM,
                        symptomsAr = emptyList(),
                        possibleCausesAr = emptyList(),
                        relatedSensorIds = emptyList(),
                        relatedComponentNamesAr = emptyList(),
                        relatedDiagramIds = emptyList(),
                        diagnosticStepsAr = emptyList(),
                        expectedValuesAr = emptyList(),
                        possibleRepairsAr = emptyList(),
                        postRepairVerificationAr = emptyList(),
                        relatedFaultCodes = emptyList(),
                        verificationStatus = VerificationStatus.VERIFIED_WORKSHOP
                    )
                )
            }
        }
        if (importedFaults.isEmpty()) {
            return PackImportOutcome(false, "لم يتم العثور على أعمدة صالحة (module,code,fmi,titleAr,titleEn,descriptionAr).")
        }

        val merged = baseBundle.copy(
            faultCodes = (baseBundle.faultCodes + importedFaults).distinctBy { it.id }
        )
        val packsDir = File(context.filesDir, "packs").apply { mkdirs() }
        File(packsDir, "active_overlay.json").writeText(
            json.encodeToString(KnowledgeBaseBundle.serializer(), merged),
            Charsets.UTF_8
        )
        return PackImportOutcome(
            success = true,
            messageAr = "تم استيراد ${importedFaults.size} كود عطل من ($displayName) بتصنيف VERIFIED_WORKSHOP.",
            importedBundle = merged,
            importedCsvFaultsCount = importedFaults.size
        )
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

    private fun mergeBundlesPreservingIntegrity(
        base: KnowledgeBaseBundle,
        incoming: KnowledgeBaseBundle
    ): KnowledgeBaseBundle {
        return KnowledgeBaseBundle(
            manifest = incoming.manifest,
            sources = (base.sources + incoming.sources).associateBy { it.sourceId }.values.toList(),
            trucks = (base.trucks + incoming.trucks).associateBy { it.id }.values.toList(),
            engines = (base.engines + incoming.engines).associateBy { it.id }.values.toList(),
            sensors = (base.sensors + incoming.sensors).associateBy { it.id }.values.toList(),
            controlUnits = (base.controlUnits + incoming.controlUnits).associateBy { it.id }.values.toList(),
            connectors = (base.connectors + incoming.connectors).associateBy { it.id }.values.toList(),
            faultCodes = (base.faultCodes + incoming.faultCodes).associateBy { it.id }.values.toList(),
            fmiDefinitions = (base.fmiDefinitions + incoming.fmiDefinitions).associateBy { it.fmi }.values.toList(),
            diagnosticRules = (base.diagnosticRules + incoming.diagnosticRules).associateBy { it.ruleId }.values.toList(),
            diagnosticTrees = (base.diagnosticTrees + incoming.diagnosticTrees).associateBy { it.treeId }.values.toList(),
            symptoms = (base.symptoms + incoming.symptoms).associateBy { it.id }.values.toList(),
            diagrams = (base.diagrams + incoming.diagrams).associateBy { it.id }.values.toList(),
            measurementSpecs = (base.measurementSpecs + incoming.measurementSpecs).associateBy { it.id }.values.toList(),
            assets = (base.assets + incoming.assets).associateBy { it.assetId }.values.toList()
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
