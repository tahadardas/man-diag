package com.example.core.pack

import com.example.core.model.FaultCodeEntry
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.KnowledgePackManifest
import com.example.core.model.ConnectorSpec
import com.example.core.model.ControlUnitVariant
import com.example.core.model.SensorSpec
import com.example.core.model.SourceReference
import com.example.core.model.WiringDiagram
import com.example.core.validation.KnowledgeBaseValidator
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

data class PackLimits(
    val maxEntries: Int = 500,
    val maxTotalBytes: Long = 64L * 1024 * 1024,
    val maxEntryBytes: Long = 25L * 1024 * 1024,
    val maxCompressionRatio: Long = 200
)

class PackRejectedException(message: String) : SecurityException(message)

enum class SignatureStatus { ABSENT, PRESENT_UNVERIFIED }

data class InspectedPack(
    val files: Map<String, ByteArray>,
    val manifest: KnowledgePackManifest,
    val signatureStatus: SignatureStatus
)

/**
 * Knowledge Pack v2 inspection. Layout: manifest.json, checksums.json, [signature.json], data (json files), assets, documents (pdf)
 * All-or-nothing: any violation throws [PackRejectedException] before anything is activated.
 * No trusted publisher key is shipped, so a pack is never considered "trusted" yet (signatureStatus stays UNVERIFIED).
 */
object ZipPackInspector {

    private val allowedData = setOf("faults.json", "sensors.json", "units.json", "connectors.json", "diagrams.json", "sources.json")
    private val allowedAssetExt = setOf("png", "jpg", "jpeg", "webp")
    private val json = Json { ignoreUnknownKeys = true; isLenient = false }

    fun isAllowedPath(name: String): Boolean {
        if (!KnowledgeBaseValidator.isSafeArchiveEntryPath(name)) return false
        if (name.contains('\\') || name.contains("//") || name.startsWith("./")) return false
        return when {
            name == "manifest.json" || name == "checksums.json" || name == "signature.json" -> true
            name.startsWith("data/") -> name.removePrefix("data/") in allowedData
            name.startsWith("assets/") -> name.substringAfterLast('.', "").lowercase() in allowedAssetExt && name.count { it == '/' } <= 3
            name.startsWith("documents/") -> name.endsWith(".pdf", true) && name.count { it == '/' } == 1
            else -> false
        }
    }

    fun inspect(input: InputStream, limits: PackLimits = PackLimits()): InspectedPack {
        val files = LinkedHashMap<String, ByteArray>()
        val seenNormalised = mutableSetOf<String>()
        var total = 0L
        var count = 0
        ZipInputStream(input).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                count++
                if (count > limits.maxEntries) throw PackRejectedException("عدد ملفات الأرشيف يتجاوز الحد (${limits.maxEntries}).")
                val name = e.name
                if (!e.isDirectory) {
                    if (!isAllowedPath(name)) throw PackRejectedException("مسار/نوع ملف غير مسموح داخل الحزمة: $name")
                    if (!seenNormalised.add(name.lowercase())) throw PackRejectedException("اسم ملف مكرر داخل الحزمة: $name")
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var entryBytes = 0L
                    while (true) {
                        val n = zis.read(buf); if (n < 0) break
                        entryBytes += n; total += n
                        if (entryBytes > limits.maxEntryBytes) throw PackRejectedException("ملف يتجاوز الحجم المسموح بعد فك الضغط: $name")
                        if (total > limits.maxTotalBytes) throw PackRejectedException("الحجم الكلي بعد فك الضغط يتجاوز الحد الآمن (حماية ZIP bomb).")
                        out.write(buf, 0, n)
                    }
                    val compressed = e.compressedSize
                    if (compressed > 0 && entryBytes / compressed > limits.maxCompressionRatio) {
                        throw PackRejectedException("نسبة ضغط مشبوهة في $name (ZIP bomb).")
                    }
                    files[name] = out.toByteArray()
                }
                zis.closeEntry(); e = zis.nextEntry
            }
        }
        val manifestBytes = files["manifest.json"] ?: throw PackRejectedException("manifest.json مفقود.")
        val checksumBytes = files["checksums.json"] ?: throw PackRejectedException("checksums.json مفقود.")
        val manifest = runCatching { json.decodeFromString(KnowledgePackManifest.serializer(), manifestBytes.toString(Charsets.UTF_8)) }
            .getOrElse { throw PackRejectedException("manifest.json غير صالح: ${it.message}") }
        val major = manifest.schemaVersion.substringBefore('.')
        if (major != "2") throw PackRejectedException("إصدار مخطط الحزمة غير مدعوم: ${manifest.schemaVersion} (المطلوب 2.x).")
        val checksums = runCatching { json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), checksumBytes.toString(Charsets.UTF_8)) }
            .getOrElse { throw PackRejectedException("checksums.json غير صالح: ${it.message}") }
        val payload = files.keys.filter { it != "manifest.json" && it != "checksums.json" && it != "signature.json" }
        for (p in payload) {
            val expected = checksums[p] ?: throw PackRejectedException("ملف غير مدرج في checksums.json: $p")
            if (!sha256(files.getValue(p)).equals(expected, ignoreCase = true)) throw PackRejectedException("فشل التحقق من المجموع الاختباري (SHA-256) للملف: $p")
        }
        for (listed in checksums.keys) if (listed !in files) throw PackRejectedException("ملف مدرج في checksums.json لكنه مفقود: $listed")
        return InspectedPack(files, manifest, if ("signature.json" in files) SignatureStatus.PRESENT_UNVERIFIED else SignatureStatus.ABSENT)
    }

    fun assemble(pack: InspectedPack): KnowledgeBaseBundle {
        fun <T> read(path: String, ser: kotlinx.serialization.KSerializer<T>): List<T> {
            val bytes = pack.files["data/$path"] ?: return emptyList()
            return runCatching { json.decodeFromString(ListSerializer(ser), bytes.toString(Charsets.UTF_8)) }
                .getOrElse { throw PackRejectedException("JSON تالف في data/$path: ${it.message}") }
        }
        val bundle = KnowledgeBaseBundle(
            manifest = pack.manifest,
            sources = read("sources.json", SourceReference.serializer()),
            sensors = read("sensors.json", SensorSpec.serializer()),
            controlUnits = read("units.json", ControlUnitVariant.serializer()),
            connectors = read("connectors.json", ConnectorSpec.serializer()),
            faultCodes = read("faults.json", FaultCodeEntry.serializer()),
            diagrams = read("diagrams.json", WiringDiagram.serializer())
        )
        // Referenced asset files must exist in the pack.
        for (a in bundle.assets) if (a.relativePath !in pack.files) throw PackRejectedException("أصل مفقود داخل الحزمة: ${a.relativePath}")
        return bundle
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}
