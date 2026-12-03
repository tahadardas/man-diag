package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.core.backup.BackupArchiveCodec
import com.example.core.backup.BackupContent
import com.example.core.backup.RestoreMode
import com.example.core.backup.RestorePlan
import com.example.core.backup.RestorePlanner
import com.example.core.model.FullBackupArchive
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.TechnicalDocumentRecord
import com.example.data.local.TechnicalDocumentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class PreparedRestore(val content: BackupContent, val preview: RestorePlan, internal val staging: File)

/** Backup v2 and previewed, transactional restore. A failed restore leaves user data unchanged. */
class BackupService(private val context: Context, private val repository: ManDiagnosticRepository) {

    private val codec = BackupArchiveCodec()
    private val dao get() = repository.dao

    private suspend fun snapshot(): FullBackupArchive {
        val prefs = repository.preferencesFlow.first()
        return FullBackupArchive(
            schemaVersion = "2.0.0",
            exportedAtMillis = System.currentTimeMillis(),
            trucks = repository.allTrucks(),
            sessions = repository.allSessions(),
            workshopNotes = repository.allNotes(),
            documents = dao.getAllDocumentsOnce().map {
                TechnicalDocumentRecord(
                    it.id, it.title, it.documentType, it.localPath, it.pageCount,
                    it.truckFamilyTag, it.moduleTag, it.importedAtMillis, it.sha256
                )
            },
            preferences = buildMap {
                put("darkTheme", prefs.isDarkTheme.toString())
                put("arabicRtl", prefs.isArabicRtl.toString())
                put("fontScale", prefs.fontScaleMultiplier.toString())
                put("technicianName", prefs.technicianName)
                prefs.selectedTruckRecordId?.let { put("selectedTruck", it) }
            }
        )
    }

    suspend fun create(includeDocuments: Boolean = true): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val archive = snapshot()
            val files = LinkedHashMap<String, File>()
            if (includeDocuments) {
                archive.documents.forEach { doc ->
                    val file = File(doc.localPath)
                    if (file.isFile) files["documents/${doc.id}"] = file
                }
            }
            val imageStaging = File(context.cacheDir, "backup_images").apply { deleteRecursively(); mkdirs() }
            val photos = archive.trucks.flatMap { it.photoUris } + archive.sessions.flatMap { it.photoUris } +
                archive.workshopNotes.mapNotNull { it.photoUri }
            val photoNames = LinkedHashMap<String, String>()
            photos.distinct().forEachIndexed { i, uri ->
                val copy = File(imageStaging, "$i")
                val readable = runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uri))!!.use { input ->
                        copy.outputStream().use { input.copyTo(it) }
                    }
                }.isSuccess
                if (readable) {
                    files["images/$i"] = copy
                    photoNames[uri] = "images/$i"
                }
            }
            val complete = archive.copy(preferences = archive.preferences + photoNames.map { "photo:${it.value}" to it.key })
            val dir = File(context.filesDir, "backups").apply { mkdirs() }
            // Keep the two most recent previous backups so that local storage stays bounded.
            dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(2).forEach { it.delete() }
            val out = File(dir, "MAN_Diagnostic_Backup_${archive.exportedAtMillis}.zip")
            val temp = File(dir, "${out.name}.tmp")
            try {
                temp.outputStream().use { codec.write(it, BackupContent(complete, repository.packManager.installedPackBundles(), files)) }
                check(temp.renameTo(out)) { "تعذر حفظ ملف النسخة." }
            } finally {
                temp.delete()
                imageStaging.deleteRecursively()
            }
            out
        }
    }

    /** Verifies the file and reports what a merge would do; nothing is written. */
    suspend fun prepare(uri: Uri): Result<PreparedRestore> = withContext(Dispatchers.IO) {
        val staging = File(context.cacheDir, "restore_staging").apply { deleteRecursively() }
        runCatching {
            val content = context.contentResolver.openInputStream(uri)?.use { codec.read(it, staging) }
                ?: error("تعذر فتح ملف النسخة الاحتياطية")
            PreparedRestore(content, RestorePlanner.plan(snapshot(), content.archive, RestoreMode.MERGE), staging)
        }.onFailure { staging.deleteRecursively() }
    }

    fun discard(prepared: PreparedRestore) {
        prepared.staging.deleteRecursively()
    }

    suspend fun apply(prepared: PreparedRestore, mode: RestoreMode, truckId: String? = null): Result<String> =
        withContext(Dispatchers.IO) {
            val created = mutableListOf<File>()
            runCatching {
                val content = prepared.content
                val plan = RestorePlanner.plan(snapshot(), content.archive, mode, truckId)
                val restoredDir = File(context.filesDir, "restored").apply { mkdirs() }
                fun keep(name: String): File? = content.files[name]?.let { source ->
                    File(restoredDir, UUID.randomUUID().toString()).also { source.copyTo(it); created.add(it) }
                }
                val photoMap = content.archive.preferences.filterKeys { it.startsWith("photo:") }
                    .mapNotNull { (key, original) -> keep(key.removePrefix("photo:"))?.let { original to Uri.fromFile(it).toString() } }
                    .toMap()
                fun photos(list: List<String>) = list.map { photoMap[it] ?: it }

                val localDocs = dao.getAllDocumentsOnce().map { it.id }.toSet()
                val documents = if (mode == RestoreMode.SELECTED_TRUCK) emptyList() else content.archive.documents
                    .filter { mode == RestoreMode.REPLACE || it.id !in localDocs }
                    .mapNotNull { doc ->
                        keep("documents/${doc.id}")?.let {
                            TechnicalDocumentEntity(
                                doc.id, doc.title, doc.documentType, it.absolutePath, doc.pageCount,
                                doc.truckFamilyTag, doc.moduleTag, doc.importedAtMillis, doc.sha256
                            )
                        }
                    }

                repository.writeRestore(
                    plan.copy(
                        trucks = plan.trucks.map { it.copy(photoUris = photos(it.photoUris)) },
                        sessions = plan.sessions.map { it.copy(photoUris = photos(it.photoUris)) },
                        notes = plan.notes.map { n -> n.copy(photoUri = n.photoUri?.let { photoMap[it] ?: it }) }
                    ),
                    documents
                )

                // Packs and preferences are secondary; user records are already safely committed.
                var failedPacks = 0
                if (mode != RestoreMode.SELECTED_TRUCK) {
                    content.packs.forEach { pack: KnowledgeBaseBundle ->
                        if (runCatching { repository.packManager.restorePack(pack, codec.packSha(pack)) }.isFailure) failedPacks++
                    }
                    if (mode == RestoreMode.REPLACE) restorePreferences(content.archive.preferences)
                    repository.reloadKnowledgeBase()
                }
                "تمت الاستعادة: ${plan.trucks.size} شاحنة، ${plan.sessions.size} جلسة، ${plan.notes.size} ملاحظة، " +
                    "${documents.size} وثيقة. تعارضات: ${plan.conflicts.size}" +
                    if (failedPacks > 0) " — حزم معرفة لم تُضف (موجودة أو غير صالحة): $failedPacks" else ""
            }.onFailure { created.forEach { it.delete() } }
                .also { prepared.staging.deleteRecursively() }
        }

    private suspend fun restorePreferences(p: Map<String, String>) {
        val store = repository.preferencesStore
        p["darkTheme"]?.toBooleanStrictOrNull()?.let { store.setDarkTheme(it) }
        p["arabicRtl"]?.toBooleanStrictOrNull()?.let { store.setArabicRtl(it) }
        p["fontScale"]?.toFloatOrNull()?.let { store.setFontScale(it) }
        p["technicianName"]?.let { store.setTechnicianName(it) }
        p["selectedTruck"]?.let { store.setSelectedTruckId(it) }
    }
}
