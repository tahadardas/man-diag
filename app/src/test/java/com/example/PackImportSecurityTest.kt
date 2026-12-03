package com.example

import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.KnowledgePackCoverage
import com.example.core.model.KnowledgePackManifest
import com.example.core.model.VerificationStatus
import com.example.core.pack.*
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PackImportSecurityTest {

    @get:Rule val folder = TemporaryFolder()

    private val json = Json { encodeDefaults = true }
    private fun manifest(schema: String = "2.0.0") = KnowledgePackManifest(
        "test-pack", schema, "1", "MAN", "t", "", KnowledgePackCoverage(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
    )
    private val base = KnowledgeBaseBundle(manifest = manifest(), faultCodes = listOf(entry("FFR", "00647")))

    private fun faults(vararg e: com.example.core.model.FaultCodeEntry) =
        json.encodeToString(ListSerializer(com.example.core.model.FaultCodeEntry.serializer()), e.toList()).toByteArray()

    private fun pack(
        files: Map<String, ByteArray>,
        schema: String = "2.0.0",
        tamper: Boolean = false,
        extra: Map<String, ByteArray> = emptyMap()
    ): ByteArrayInputStream {
        val all = linkedMapOf("manifest.json" to json.encodeToString(KnowledgePackManifest.serializer(), manifest(schema)).toByteArray())
        all.putAll(files)
        val sums = all.mapValues { PackArchiveReader.sha256(it.value) }.toMutableMap()
        if (tamper) sums["manifest.json"] = "0".repeat(64)
        all["checksums.json"] = json.encodeToString(MapSerializer(String.serializer(), String.serializer()), sums).toByteArray()
        all.putAll(extra)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            all.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(out.toByteArray())
    }

    private fun store(limits: PackLimits = PackLimits()) = PackStore(File(folder.root, "packs"), PackArchiveReader(limits))

    private fun assertRejected(block: () -> Unit) {
        assertThrows(PackRejectedException::class.java) { block() }
        assertTrue(store().installedLayers().isEmpty())
        assertEquals(base.faultCodes, store().load(base).bundle.faultCodes)
    }

    @Test
    fun `valid pack installs with assets and forged verification is stripped`() {
        val forged = entry("EDC", "03000").copy(verificationStatus = VerificationStatus.VERIFIED_OEM)
        val result = store().installArchive(base, pack(mapOf("data/faults.json" to faults(forged), "assets/a.webp" to byteArrayOf(1, 2))))
        val installed = result.effective.faultCodes.single { it.id == forged.id }
        assertEquals(VerificationStatus.REFERENCE_ONLY, installed.verificationStatus)
        assertTrue(File(folder.root, "packs/layers/${result.layer.directory}/assets/a.webp").exists())
        assertEquals(2, store().load(base).bundle.faultCodes.size)
    }

    @Test
    fun `built-in records cannot be overwritten`() {
        val hijack = base.faultCodes.single().copy(titleAr = "hijacked")
        val result = store().installArchive(base, pack(mapOf("data/faults.json" to faults(hijack, entry("EDC", "03001")))))
        assertEquals(base.faultCodes.single().titleAr, result.effective.faultCodes.first().titleAr)
        assertEquals(1, result.conflicts.size)
    }

    @Test
    fun `hostile archives are rejected and leave no trace`() {
        val ok = mapOf("data/faults.json" to faults(entry("EDC", "03002")))
        assertRejected { store().installArchive(base, pack(mapOf("../evil.json" to byteArrayOf(1)))) }
        assertRejected { store().installArchive(base, pack(mapOf("data/other.json" to byteArrayOf(1)))) }
        assertRejected { store().installArchive(base, pack(ok, tamper = true)) }
        assertRejected { store().installArchive(base, pack(ok, schema = "9.0.0")) }
        assertRejected { store().installArchive(base, pack(ok, extra = mapOf("assets/unlisted.png" to byteArrayOf(1)))) }
        assertRejected { store().installArchive(base, pack(mapOf("data/faults.json" to "{broken".toByteArray()))) }
        assertRejected { store().installArchive(base, pack(mapOf("assets/bomb.png" to ByteArray(8 * 1024 * 1024)))) }
        assertRejected { store(PackLimits(maxEntries = 2)).installArchive(base, pack(ok)) }
        assertRejected { store().installArchive(base, ByteArrayInputStream(byteArrayOf(1, 2, 3))) }
        val twin = entry("EDC", "03003")
        assertRejected { store().installArchive(base, pack(mapOf("data/faults.json" to faults(twin, twin.copy(titleAr = "b"))))) }
        assertFalse(File(folder.root, "evil.json").exists())
        assertTrue(File(folder.root, "packs/staging").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `interrupted or corrupted layers are skipped and rollback restores the previous state`() {
        val s = store()
        s.installArchive(base, pack(mapOf("data/faults.json" to faults(entry("EDC", "03004")))))
        File(folder.root, "packs/staging/half").mkdirs()
        assertEquals(2, s.load(base).bundle.faultCodes.size)
        assertFalse(File(folder.root, "packs/staging/half").exists())

        File(folder.root, "packs/layers/${s.installedLayers().single().directory}/bundle.json").writeText("garbage")
        val loaded = s.load(base)
        assertEquals(base.faultCodes, loaded.bundle.faultCodes)
        assertEquals(listOf("test-pack"), loaded.skippedLayers)

        assertTrue(s.rollback())
        assertTrue(s.installedLayers().isEmpty())
    }
}

class CsvImportTest {

    @Test
    fun `quoted fields BOM escapes and multiline values are parsed`() {
        val rows = Rfc4180Csv.parse("﻿a,b\r\n\"x, y\",\"say \"\"hi\"\"\nsecond\"\r\n")
        assertEquals(listOf(listOf("a", "b"), listOf("x, y", "say \"hi\"\nsecond")), rows)
        assertThrows(IllegalArgumentException::class.java) { Rfc4180Csv.parse("a\n\"open") }
    }

    @Test
    fun `imported rows are never verified and bad rows are reported`() {
        val result = CsvFaultImporter.import(
            """
            module,code,fmi,titleAr,source,sourcePage
            FFR,00647,10,"عنوان، مع فاصلة",My manual,12
            FFR,00647,10,duplicate,,
            FFR,00648,99,bad fmi,,
            ZBR2,03201,,no source,,
            FFR,00649,1
            """.trimIndent()
        )
        assertEquals(listOf(VerificationStatus.REFERENCE_ONLY, VerificationStatus.UNVERIFIED), result.faults.map { it.verificationStatus })
        assertEquals(1, result.duplicateCount)
        assertEquals(3, result.rejectedAr.size)
        assertThrows(IllegalArgumentException::class.java) { CsvFaultImporter.import("code,title\n1,x") }
    }
}
