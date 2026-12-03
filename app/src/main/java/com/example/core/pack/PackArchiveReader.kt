package com.example.core.pack

import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.KnowledgePackManifest
import com.example.core.validation.KnowledgeBaseValidator
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.ZipInputStream

class PackRejectedException(message: String) : Exception(message)

data class PackLimits(
    val maxEntries: Int = 2_000,
    val maxEntryBytes: Long = 64L * 1024 * 1024,
    val maxTotalBytes: Long = 256L * 1024 * 1024,
    val maxArchiveBytes: Long = 128L * 1024 * 1024,
    /** Applied once the extracted size passes 1 MB. */
    val maxCompressionRatio: Long = 100
)

@Serializable
data class PackSignature(val publisherKeyId: String, val algorithm: String, val signatureBase64: String)

data class ReadPack(val bundle: KnowledgeBaseBundle, val trust: PackTrust, val contentSha256: String)

/**
 * Knowledge Pack v2: manifest.json, checksums.json, optional signature.json, data/, assets/, documents/.
 * Extracts only into a staging directory supplied by the caller.
 */
class PackArchiveReader(
    private val limits: PackLimits = PackLimits(),
    /** publisherKeyId -> Base64 X.509 RSA public key. Empty means every pack is untrusted. */
    private val trustedPublishers: Map<String, String> = emptyMap()
) {
    private val json = Json { ignoreUnknownKeys = false }

    private val dataFiles = setOf(
        "data/faults.json", "data/sensors.json", "data/units.json",
        "data/connectors.json", "data/diagrams.json", "data/sources.json"
    )
    private val assetExtensions = setOf("webp", "png", "jpg", "jpeg")
    private val documentExtensions = setOf("pdf", "txt", "csv", "dbc")

    fun read(input: InputStream, staging: File): ReadPack {
        val digests = extract(input, staging)
        fun text(name: String): String {
            if (name !in digests) throw PackRejectedException("ملف مطلوب مفقود: $name")
            return File(staging, name).readText(Charsets.UTF_8)
        }
        fun <T> decode(name: String, block: () -> T): T = try {
            block()
        } catch (e: IllegalArgumentException) { // SerializationException is a subtype
            throw PackRejectedException("بنية JSON غير صالحة في $name: ${e.message?.take(160)}")
        }

        val manifest = decode("manifest.json") { json.decodeFromString(KnowledgePackManifest.serializer(), text("manifest.json")) }
        if (manifest.schemaVersion.substringBefore('.') != "2") {
            throw PackRejectedException("إصدار مخطط غير مدعوم: ${manifest.schemaVersion}")
        }
        if (!Regex("^[A-Za-z0-9._-]{1,80}$").matches(manifest.packId)) throw PackRejectedException("معرف الحزمة غير صالح.")

        val checksumText = text("checksums.json")
        val checksums = decode("checksums.json") {
            json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), checksumText)
        }
        val covered = digests.keys - setOf("checksums.json", "signature.json")
        (covered - checksums.keys).firstOrNull()?.let { throw PackRejectedException("ملف بلا بصمة تحقق: $it") }
        (checksums.keys - covered).firstOrNull()?.let { throw PackRejectedException("ملف مذكور في البصمات وغير موجود: $it") }
        checksums.forEach { (name, expected) ->
            if (!digests.getValue(name).equals(expected, ignoreCase = true)) throw PackRejectedException("بصمة SHA-256 غير مطابقة: $name")
        }

        val trust = if ("signature.json" in digests) verifySignature(text("signature.json"), checksumText) else PackTrust.USER_IMPORTED

        fun <T> list(name: String, serializer: kotlinx.serialization.KSerializer<T>): List<T> =
            if (name !in digests) emptyList()
            else decode(name) { json.decodeFromString(ListSerializer(serializer), text(name)) }

        val bundle = KnowledgeBaseBundle(
            manifest = manifest,
            faultCodes = list("data/faults.json", com.example.core.model.FaultCodeEntry.serializer()),
            sensors = list("data/sensors.json", com.example.core.model.SensorSpec.serializer()),
            controlUnits = list("data/units.json", com.example.core.model.ControlUnitVariant.serializer()),
            connectors = list("data/connectors.json", com.example.core.model.ConnectorSpec.serializer()),
            diagrams = list("data/diagrams.json", com.example.core.model.WiringDiagram.serializer()),
            sources = list("data/sources.json", com.example.core.model.SourceReference.serializer()),
            assets = emptyList()
        )
        return ReadPack(bundle, trust, sha256(checksumText.toByteArray(Charsets.UTF_8)))
    }

    private fun extract(input: InputStream, staging: File): Map<String, String> {
        staging.mkdirs()
        val root = staging.canonicalPath + File.separator
        val digests = LinkedHashMap<String, String>()
        val seen = mutableSetOf<String>()
        val counting = CountingStream(input, limits.maxArchiveBytes)
        var total = 0L
        var entries = 0
        ZipInputStream(counting).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > limits.maxEntries) throw PackRejectedException("عدد الملفات داخل الأرشيف يتجاوز الحد.")
                val name = entry.name
                if (!KnowledgeBaseValidator.isSafeArchiveEntryPath(name)) throw PackRejectedException("مسار غير آمن: $name")
                if (entry.isDirectory) continue
                if (!allowed(name)) throw PackRejectedException("ملف خارج القائمة المسموحة: $name")
                if (!seen.add(name.lowercase())) throw PackRejectedException("اسم ملف مكرر: $name")
                val target = File(staging, name)
                if (!target.canonicalPath.startsWith(root)) throw PackRejectedException("محاولة خروج من مجلد الاستخراج: $name")
                target.parentFile?.mkdirs()
                val digest = MessageDigest.getInstance("SHA-256")
                var size = 0L
                target.outputStream().use { out ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        size += read
                        total += read
                        if (size > limits.maxEntryBytes || total > limits.maxTotalBytes) {
                            throw PackRejectedException("حجم المحتوى بعد فك الضغط يتجاوز الحد الآمن.")
                        }
                        if (total > 1_048_576 && total > counting.count.coerceAtLeast(1) * limits.maxCompressionRatio) {
                            throw PackRejectedException("نسبة ضغط مشبوهة (قنبلة ضغط).")
                        }
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                    }
                }
                digests[name] = digest.digest().toHex()
            }
        }
        if (digests.isEmpty()) throw PackRejectedException("الأرشيف فارغ أو تالف.")
        return digests
    }

    private fun allowed(name: String): Boolean {
        if (name == "manifest.json" || name == "checksums.json" || name == "signature.json" || name in dataFiles) return true
        val extension = name.substringAfterLast('.', "").lowercase()
        return (name.startsWith("assets/") && extension in assetExtensions) ||
            (name.startsWith("documents/") && extension in documentExtensions)
    }

    private fun verifySignature(signatureJson: String, checksumText: String): PackTrust {
        val signature = try {
            json.decodeFromString(PackSignature.serializer(), signatureJson)
        } catch (e: IllegalArgumentException) {
            throw PackRejectedException("ملف التوقيع غير صالح.")
        }
        val key = trustedPublishers[signature.publisherKeyId] ?: return PackTrust.USER_IMPORTED
        val valid = runCatching {
            require(signature.algorithm == "SHA256withRSA")
            val publicKey = KeyFactory.getInstance("RSA")
                .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(key)))
            Signature.getInstance(signature.algorithm).run {
                initVerify(publicKey)
                update(checksumText.toByteArray(Charsets.UTF_8))
                verify(Base64.getDecoder().decode(signature.signatureBase64))
            }
        }.getOrDefault(false)
        if (!valid) throw PackRejectedException("توقيع الناشر الموثوق غير صحيح.")
        return PackTrust.TRUSTED_SIGNED
    }

    private class CountingStream(private val source: InputStream, private val limit: Long) : InputStream() {
        var count = 0L
            private set

        private fun add(n: Long) {
            count += n
            if (count > limit) throw PackRejectedException("حجم الأرشيف يتجاوز الحد المسموح.")
        }

        override fun read(): Int = source.read().also { if (it >= 0) add(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = source.read(b, off, len).also { if (it > 0) add(it.toLong()) }
        override fun close() = source.close()
    }

    companion object {
        fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()
        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
    }
}
