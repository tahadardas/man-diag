package com.example.data.pack

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.TechnicalDocumentRecord
import com.example.core.pack.CsvFaultImporter
import com.example.core.pack.InstallResult
import com.example.core.pack.PackArchiveReader
import com.example.core.pack.PackRejectedException
import com.example.core.pack.PackStore
import com.example.core.pack.PackTrust
import com.example.core.validation.KnowledgeBaseValidator
import com.example.core.validation.TechnicalSafetyGate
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
import java.io.IOException

data class PackImportOutcome(
    val success: Boolean,
    val messageAr: String,
    val importedBundle: KnowledgeBaseBundle? = null,
    val importedDocument: TechnicalDocumentRecord? = null,
    val importedCsvFaultsCount: Int = 0
)

/**
 * Android adapter over [PackStore]: SAF streams in, validated immutable layers out.
 * User trucks, sessions and workshop notes are never touched by catalog updates.
 */
class KnowledgePackManager(
    private val context: Context,
    private val dao: ManDiagnosticDao
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val store = PackStore(File(context.filesDir, "knowledge_packs"))

    @Volatile
    private var builtIn: KnowledgeBaseBundle? = null

    companion object {
        private const val MAX_TEXT_BYTES = 25L * 1024L * 1024L
        private const val MAX_DOCUMENT_BYTES = 200L * 1024L * 1024L
    }

    suspend fun loadBundledKnowledgeBase(): KnowledgeBaseBundle = withContext(Dispatchers.IO) {
        builtIn ?: context.assets.open("knowledge-base/man_kb_bundle.json").bufferedReader().use { it.readText() }
            .let { TechnicalSafetyGate.enforceProvenance(json.decodeFromString<KnowledgeBaseBundle>(it)) }
            .also { builtIn = it }
    }

    /** Built-in catalog plus every installed layer that still loads and validates. */
    suspend fun loadEffectiveKnowledgeBase(): KnowledgeBaseBundle = withContext(Dispatchers.IO) {
        val base = loadBundledKnowledgeBase()
        migrateLegacyOverlay(base)
        store.load(base).bundle
    }

    /** Version 1.0 stored a merged overlay; its extra records become an untrusted user layer. */
    private fun migrateLegacyOverlay(base: KnowledgeBaseBundle) {
        val legacy = File(context.filesDir, "packs/active_overlay.json")
        if (!legacy.exists() || legacy.length() > MAX_TEXT_BYTES) return
        runCatching {
            val bytes = legacy.readBytes()
            val overlay = json.decodeFromString<KnowledgeBaseBundle>(bytes.toString(Charsets.UTF_8))
            val known = base.faultCodes.map { it.id }.toSet()
            val userFaults = overlay.faultCodes.filter { it.id !in known }
            if (userFaults.isNotEmpty()) {
                val layer = KnowledgeBaseBundle(
                    manifest = overlay.manifest.copy(packId = "legacy-user-import", schemaVersion = "2.0.0"),
                    faultCodes = userFaults.map { it.copy(sourceRefs = emptyList()) }
                )
                store.installBundle(base, layer, PackArchiveReader.sha256(bytes))
            }
        }.onSuccess { legacy.renameTo(File(legacy.parentFile, "active_overlay.migrated.json")) }
    }

    suspend fun installedPackBundles(): List<KnowledgeBaseBundle> = withContext(Dispatchers.IO) { store.layerBundles() }

    /** A pack coming from a backup is re-validated and, having lost its signature, is untrusted. */
    suspend fun restorePack(bundle: KnowledgeBaseBundle, sha256: String) = withContext(Dispatchers.IO) {
        store.installBundle(loadBundledKnowledgeBase(), bundle, sha256)
    }

    suspend fun importFileViaSaf(
        uri: Uri,
        displayName: String,
        currentBaseBundle: KnowledgeBaseBundle
    ): PackImportOutcome = withContext(Dispatchers.IO) {
        val lower = displayName.lowercase()
        try {
            when {
                lower.endsWith(".zip") -> importZip(uri, displayName)
                lower.endsWith(".json") -> importJson(uri, displayName)
                lower.endsWith(".csv") -> importCsv(uri, displayName, currentBaseBundle)
                lower.endsWith(".pdf") -> importPdfDocument(uri, displayName)
                lower.endsWith(".dbc") -> importDbcReferenceDocument(uri, displayName)
                else -> PackImportOutcome(false, "صيغة الملف غير مدعومة ($displayName). الصيغ المدعومة: ZIP, JSON, CSV, PDF, DBC.")
            }
        } catch (e: PackRejectedException) {
            PackImportOutcome(false, "تم رفض الملف ولم يتغير شيء: ${e.message}")
        } catch (e: IllegalArgumentException) {
            PackImportOutcome(false, "ملف غير صالح ولم يتغير شيء: ${e.message?.take(200)}")
        } catch (e: IOException) {
            PackImportOutcome(false, "تعذر قراءة أو حفظ الملف: ${e.message?.take(200)}")
        }
    }

    private suspend fun importZip(uri: Uri, displayName: String): PackImportOutcome {
        val base = loadBundledKnowledgeBase()
        val result = (context.contentResolver.openInputStream(uri) ?: throw IOException("تعذر فتح ملف ZIP."))
            .use { store.installArchive(base, it) }
        return record(result, displayName)
    }

    private suspend fun importJson(uri: Uri, displayName: String): PackImportOutcome {
        val bytes = readBoundedBytes(uri) ?: return PackImportOutcome(false, "حجم الملف يتجاوز الحد الآمن أو تعذرت قراءته.")
        val parsed = json.decodeFromString<KnowledgeBaseBundle>(bytes.toString(Charsets.UTF_8))
        if (parsed.manifest.schemaVersion.substringBefore('.') !in KnowledgeBaseValidator.SUPPORTED_SCHEMA_MAJOR) {
            throw PackRejectedException("إصدار مخطط غير مدعوم: ${parsed.manifest.schemaVersion}")
        }
        return record(store.installBundle(loadBundledKnowledgeBase(), parsed, PackArchiveReader.sha256(bytes)), displayName)
    }

    private suspend fun importCsv(uri: Uri, displayName: String, current: KnowledgeBaseBundle): PackImportOutcome {
        val bytes = readBoundedBytes(uri) ?: return PackImportOutcome(false, "تعذر قراءة ملف CSV.")
        val parsed = CsvFaultImporter.import(bytes.toString(Charsets.UTF_8))
        if (parsed.faults.isEmpty()) {
            return PackImportOutcome(false, "لا توجد صفوف صالحة. ${parsed.rejectedAr.take(3).joinToString(" ")}")
        }
        val sha = PackArchiveReader.sha256(bytes)
        val layer = KnowledgeBaseBundle(
            manifest = current.manifest.copy(packId = "csv-${sha.take(12)}", schemaVersion = "2.0.0", titleAr = displayName),
            faultCodes = parsed.faults,
            sources = parsed.sources
        )
        val outcome = record(store.installBundle(loadBundledKnowledgeBase(), layer, sha), displayName)
        return outcome.copy(
            messageAr = outcome.messageAr + " صفوف مرفوضة: ${parsed.rejectedAr.size}.",
            importedCsvFaultsCount = parsed.faults.size
        )
    }

    private suspend fun record(result: InstallResult, displayName: String): PackImportOutcome {
        dao.upsertPack(
            InstalledPackEntity(
                packId = result.layer.packId,
                version = result.layer.version,
                schemaVersion = "2.0.0",
                manufacturer = "MAN",
                titleAr = displayName,
                installedAtMillis = result.layer.installedAtMillis,
                localJsonPath = result.layer.directory,
                sha256 = result.layer.sha256,
                isActive = true
            )
        )
        val trust = if (result.layer.trust == PackTrust.TRUSTED_SIGNED) "موقعة من ناشر موثوق" else "غير موقعة (بيانات مستخدم مرجعية)"
        return PackImportOutcome(
            success = true,
            messageAr = "تم تثبيت الحزمة ($trust): ${result.added} سجل جديد، ${result.conflicts.size} تعارض لم يُستبدل.",
            importedBundle = result.effective
        )
    }

    private suspend fun importPdfDocument(uri: Uri, displayName: String): PackImportOutcome {
        val bytes = readBoundedBytes(uri, MAX_DOCUMENT_BYTES)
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

    private fun readBoundedBytes(uri: Uri, limit: Long = MAX_TEXT_BYTES): ByteArray? {
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0L
            var n: Int
            while (input.read(buf).also { n = it } != -1) {
                total += n
                if (total > limit) return null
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
