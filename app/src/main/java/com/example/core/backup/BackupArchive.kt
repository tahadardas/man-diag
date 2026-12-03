package com.example.core.backup

import com.example.core.model.FullBackupArchive
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.pack.PackArchiveReader
import com.example.core.validation.KnowledgeBaseValidator
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupManifest(val schemaVersion: String, val createdAtMillis: Long, val sha256: Map<String, String>)

/** [files] are keyed by their path inside the archive (documents/..., images/...). */
data class BackupContent(val archive: FullBackupArchive, val packs: List<KnowledgeBaseBundle>, val files: Map<String, File>)

data class BackupLimits(
    val maxEntries: Int = 5_000,
    val maxTotalBytes: Long = 1024L * 1024 * 1024,
    val maxDataBytes: Long = 64L * 1024 * 1024
)

/** Backup v2: a streamed ZIP with checksums. Version 1 plain JSON files remain readable. */
class BackupArchiveCodec(private val limits: BackupLimits = BackupLimits()) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun write(out: OutputStream, content: BackupContent) {
        val sums = LinkedHashMap<String, String>()
        ZipOutputStream(out).use { zip ->
            fun put(name: String, source: InputStream) {
                val digest = MessageDigest.getInstance("SHA-256")
                zip.putNextEntry(ZipEntry(name))
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val n = source.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                    zip.write(buffer, 0, n)
                }
                zip.closeEntry()
                sums[name] = digest.digest().joinToString("") { "%02x".format(it) }
            }
            put("data/backup.json", json.encodeToString(FullBackupArchive.serializer(), content.archive).byteInputStream())
            content.packs.forEachIndexed { i, pack ->
                put("packs/$i.json", json.encodeToString(KnowledgeBaseBundle.serializer(), pack).byteInputStream())
            }
            content.files.forEach { (name, file) -> file.inputStream().use { put(name, it) } }
            zip.putNextEntry(ZipEntry("manifest.json"))
            val manifest = BackupManifest("2.0.0", content.archive.exportedAtMillis, sums)
            zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
            zip.closeEntry()
        }
    }

    /** Reads and verifies everything into [staging]; nothing outside it is written. */
    fun read(input: InputStream, staging: File): BackupContent {
        val stream = BufferedInputStream(input)
        stream.mark(4)
        val first = stream.read()
        stream.reset()
        if (first != 'P'.code) return BackupContent(parseArchive(readBounded(stream)), emptyList(), emptyMap())

        staging.mkdirs()
        val root = staging.canonicalPath + File.separator
        val sums = HashMap<String, String>()
        val files = LinkedHashMap<String, File>()
        var total = 0L
        ZipInputStream(stream).use { zip ->
            var count = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++count <= limits.maxEntries) { "عدد ملفات النسخة يتجاوز الحد." }
                if (entry.isDirectory) continue
                val name = entry.name
                require(KnowledgeBaseValidator.isSafeArchiveEntryPath(name)) { "مسار غير آمن داخل النسخة: $name" }
                require(name !in files) { "ملف مكرر داخل النسخة: $name" }
                val target = File(staging, name)
                require(target.canonicalPath.startsWith(root)) { "مسار خارج مجلد الاستعادة." }
                target.parentFile?.mkdirs()
                val digest = MessageDigest.getInstance("SHA-256")
                target.outputStream().use { out ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= limits.maxTotalBytes) { "حجم النسخة يتجاوز الحد الآمن." }
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
                sums[name] = digest.digest().joinToString("") { "%02x".format(it) }
                files[name] = target
            }
        }
        val manifestFile = requireNotNull(files.remove("manifest.json")) { "النسخة بلا manifest (قد تكون ناقصة)." }
        val manifest = json.decodeFromString(BackupManifest.serializer(), manifestFile.readText())
        require(manifest.schemaVersion.startsWith("2.")) { "إصدار نسخة غير مدعوم: ${manifest.schemaVersion}" }
        sums.remove("manifest.json")
        require(sums == manifest.sha256) { "بصمات النسخة غير مطابقة؛ الملف تالف أو معدل." }

        fun data(file: File): String {
            require(file.length() <= limits.maxDataBytes) { "ملف بيانات أكبر من الحد." }
            return file.readText(Charsets.UTF_8)
        }
        val archive = parseArchive(data(requireNotNull(files.remove("data/backup.json")) { "بيانات النسخة مفقودة." }))
        val packs = files.keys.filter { it.startsWith("packs/") }.sorted()
            .map { json.decodeFromString(KnowledgeBaseBundle.serializer(), data(files.remove(it)!!)) }
        return BackupContent(archive, packs, files)
    }

    private fun readBounded(input: InputStream): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(out.size() + n <= limits.maxDataBytes) { "ملف النسخة أكبر من الحد." }
            out.write(buffer, 0, n)
        }
        return out.toString("UTF-8")
    }

    private fun parseArchive(text: String): FullBackupArchive {
        val archive = json.decodeFromString(FullBackupArchive.serializer(), text)
        require(archive.schemaVersion.substringBefore('.') in setOf("1", "2")) { "إصدار نسخة غير مدعوم." }
        return archive
    }

    fun packSha(bundle: KnowledgeBaseBundle): String =
        PackArchiveReader.sha256(json.encodeToString(KnowledgeBaseBundle.serializer(), bundle).toByteArray())
}
