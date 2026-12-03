package com.example.core.pack

import com.example.core.model.KnowledgeBaseBundle
import com.example.core.validation.KnowledgeBaseValidator
import com.example.core.validation.TechnicalSafetyGate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

@Serializable
data class PackLayer(
    val directory: String,
    val packId: String,
    val version: String,
    val trust: PackTrust,
    val sha256: String,
    val installedAtMillis: Long
)

@Serializable
data class PackIndex(val layers: List<PackLayer> = emptyList(), val conflicts: List<PackConflict> = emptyList())

data class InstallResult(val layer: PackLayer, val effective: KnowledgeBaseBundle, val conflicts: List<PackConflict>, val added: Int)

data class EffectiveKnowledge(val bundle: KnowledgeBaseBundle, val conflicts: List<PackConflict>, val skippedLayers: List<String>)

/**
 * Installed packs are immutable layers on top of the built-in catalog. Activation is a single
 * atomic replacement of index.json, so a crash leaves either the old or the new state.
 * Superseded layers stay on disk.
 */
class PackStore(
    private val root: File,
    private val reader: PackArchiveReader = PackArchiveReader(),
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val layersDir get() = File(root, "layers")
    private val stagingDir get() = File(root, "staging")
    private val indexFile get() = File(root, "index.json")
    private val previousIndexFile get() = File(root, "index.prev.json")

    @Synchronized
    fun installArchive(builtIn: KnowledgeBaseBundle, input: InputStream): InstallResult = staged { staging ->
        val pack = reader.read(input, staging)
        commit(builtIn, staging, pack.bundle, pack.trust, pack.contentSha256)
    }

    /** Plain bundle (legacy JSON import or CSV conversion): always untrusted. */
    @Synchronized
    fun installBundle(builtIn: KnowledgeBaseBundle, bundle: KnowledgeBaseBundle, sha256: String): InstallResult = staged { staging ->
        staging.mkdirs()
        commit(builtIn, staging, bundle, PackTrust.USER_IMPORTED, sha256)
    }

    @Synchronized
    fun load(builtIn: KnowledgeBaseBundle): EffectiveKnowledge {
        stagingDir.deleteRecursively() // leftovers of an interrupted import
        val index = readIndex()
        var bundle = builtIn
        val conflicts = mutableListOf<PackConflict>()
        val skipped = mutableListOf<String>()
        index.layers.forEach { layer ->
            val next = runCatching {
                val stored = json.decodeFromString(
                    KnowledgeBaseBundle.serializer(), File(layersDir, "${layer.directory}/bundle.json").readText(Charsets.UTF_8)
                )
                val merged = PackMerger.merge(bundle, stored, layer.trust, layer.packId)
                require(newErrors(bundle, merged.bundle).isEmpty())
                merged
            }.getOrNull()
            if (next == null) skipped.add(layer.packId)
            else {
                bundle = next.bundle
                conflicts.addAll(next.conflicts)
            }
        }
        return EffectiveKnowledge(TechnicalSafetyGate.enforceProvenance(bundle), conflicts, skipped)
    }

    @Synchronized
    fun installedLayers(): List<PackLayer> = readIndex().layers

    @Synchronized
    fun layerBundles(): List<KnowledgeBaseBundle> = readIndex().layers.mapNotNull { layer ->
        runCatching {
            json.decodeFromString(KnowledgeBaseBundle.serializer(), File(layersDir, "${layer.directory}/bundle.json").readText(Charsets.UTF_8))
        }.getOrNull()
    }

    /** Restores the layer list that was active before the last change. */
    @Synchronized
    fun rollback(): Boolean {
        if (!previousIndexFile.exists()) return false
        val previous = previousIndexFile.readText(Charsets.UTF_8)
        writeAtomically(indexFile, previous)
        previousIndexFile.delete()
        return true
    }

    private fun <T> staged(block: (File) -> T): T {
        val staging = File(stagingDir, UUID.randomUUID().toString())
        try {
            return block(staging)
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private fun commit(
        builtIn: KnowledgeBaseBundle, staging: File, bundle: KnowledgeBaseBundle, trust: PackTrust, sha256: String
    ): InstallResult {
        KnowledgeBaseValidator.duplicateIdIssues(bundle).firstOrNull()?.let {
            throw PackRejectedException("معرفات مكررة داخل الحزمة: ${it.entityType} ${it.entityId}")
        }
        val current = load(builtIn, keepStaging = true)
        val merged = PackMerger.merge(current.bundle, bundle, trust, bundle.manifest.packId)
        val errors = newErrors(current.bundle, merged.bundle)
        if (errors.isNotEmpty()) throw PackRejectedException("فشل التحقق من الحزمة: ${errors.first()}")
        if (merged.added == 0) {
            throw PackRejectedException("الحزمة لا تضيف أي سجل جديد (${merged.conflicts.size} تعارض).")
        }

        val index = readIndex()
        val directory = "${bundle.manifest.packId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(60)}_${sha256.take(12)}_${clock()}"
        File(staging, "bundle.json").writeText(json.encodeToString(KnowledgeBaseBundle.serializer(), bundle), Charsets.UTF_8)
        val target = File(layersDir, directory)
        layersDir.mkdirs()
        Files.move(staging.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)

        val layer = PackLayer(directory, bundle.manifest.packId, bundle.manifest.version, trust, sha256, clock())
        try {
            if (indexFile.exists()) writeAtomically(previousIndexFile, indexFile.readText(Charsets.UTF_8))
            else writeAtomically(previousIndexFile, json.encodeToString(PackIndex.serializer(), PackIndex()))
            writeAtomically(
                indexFile,
                json.encodeToString(PackIndex.serializer(), PackIndex(index.layers + layer, index.conflicts + merged.conflicts))
            )
        } catch (e: Exception) {
            target.deleteRecursively()
            throw e
        }
        return InstallResult(layer, TechnicalSafetyGate.enforceProvenance(merged.bundle), merged.conflicts, merged.added)
    }

    private fun load(builtIn: KnowledgeBaseBundle, keepStaging: Boolean): EffectiveKnowledge {
        if (!keepStaging) return load(builtIn)
        var bundle = builtIn
        readIndex().layers.forEach { layer ->
            runCatching {
                val stored = json.decodeFromString(
                    KnowledgeBaseBundle.serializer(), File(layersDir, "${layer.directory}/bundle.json").readText(Charsets.UTF_8)
                )
                bundle = PackMerger.merge(bundle, stored, layer.trust, layer.packId).bundle
            }
        }
        return EffectiveKnowledge(TechnicalSafetyGate.enforceProvenance(bundle), emptyList(), emptyList())
    }

    /** Errors introduced by a pack, so that a flaw already in the base never masks or blocks. */
    private fun newErrors(before: KnowledgeBaseBundle, after: KnowledgeBaseBundle): List<String> {
        fun errors(b: KnowledgeBaseBundle) = KnowledgeBaseValidator.validateBundle(TechnicalSafetyGate.enforceProvenance(b))
            .issues.filter { it.severity == "ERROR" }.map { "${it.entityType} ${it.entityId}: ${it.messageAr}" }
        return errors(after) - errors(before).toSet()
    }

    private fun readIndex(): PackIndex {
        for (file in listOf(indexFile, previousIndexFile)) {
            if (!file.exists()) continue
            runCatching { return json.decodeFromString(PackIndex.serializer(), file.readText(Charsets.UTF_8)) }
        }
        return PackIndex()
    }

    private fun writeAtomically(target: File, text: String) {
        root.mkdirs()
        val temp = File(root, "${target.name}.tmp")
        FileOutputStream(temp).use {
            it.write(text.toByteArray(Charsets.UTF_8))
            it.fd.sync()
        }
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}
