package com.example.hardening

import com.example.core.model.*
import com.example.core.pack.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PackImportTest {
    private val json = Json { encodeDefaults = true }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private val manifest = KnowledgePackManifest("p", "2.0.0", "1", "MAN", "t", "2026", KnowledgePackCoverage(0,0,0,0,0,0,0,0,0,0,0))

    private fun zip(entries: List<Pair<String, ByteArray>>, withChecksums: Boolean = true, badChecksum: Boolean = false, manifestJson: String? = null): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(n: String, b: ByteArray) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
            put("manifest.json", (manifestJson ?: json.encodeToString(KnowledgePackManifest.serializer(), manifest)).toByteArray())
            if (withChecksums) {
                val cs = entries.associate { it.first to if (badChecksum) "00" else sha(it.second) }
                put("checksums.json", json.encodeToString(kotlinx.serialization.builtins.MapSerializer(String.serializer(), String.serializer()), cs).toByteArray())
            }
            entries.forEach { put(it.first, it.second) }
        }
        return out.toByteArray()
    }
    private val faultsJson = json.encodeToString(ListSerializer(FaultCodeEntry.serializer()), listOf(fault("EDC", "03776", 1))).toByteArray()

    @Test fun `valid v2 pack is accepted and assembled`() {
        val p = ZipPackInspector.inspect(ByteArrayInputStream(zip(listOf("data/faults.json" to faultsJson))))
        assertEquals(1, ZipPackInspector.assemble(p).faultCodes.size)
    }
    @Test fun `zip slip entries are rejected`() {
        val ex = assertThrows(PackRejectedException::class.java) { ZipPackInspector.inspect(ByteArrayInputStream(zip(listOf("../evil.json" to faultsJson)))) }
        assertNotNull(ex)
    }
    @Test fun `executable and unlisted file types are rejected`() {
        listOf("data/evil.dex", "lib/x.so", "assets/a.sh", "data/other.json", "assets/../../x.png").forEach { n ->
            assertThrows(n, PackRejectedException::class.java) { ZipPackInspector.inspect(ByteArrayInputStream(zip(listOf(n to byteArrayOf(1))))) }
        }
    }
    @Test fun `invalid checksum is rejected`() {
        assertThrows(PackRejectedException::class.java) { ZipPackInspector.inspect(ByteArrayInputStream(zip(listOf("data/faults.json" to faultsJson), badChecksum = true))) }
    }
    @Test fun `missing checksums and unsupported schema are rejected`() {
        assertThrows(PackRejectedException::class.java) { ZipPackInspector.inspect(ByteArrayInputStream(zip(listOf("data/faults.json" to faultsJson), withChecksums = false))) }
        val m = json.encodeToString(KnowledgePackManifest.serializer(), manifest.copy(schemaVersion = "9.0"))
        assertThrows(PackRejectedException::class.java) { ZipPackInspector.inspect(ByteArrayInputStream(zip(listOf("data/faults.json" to faultsJson), manifestJson = m))) }
    }
    @Test fun `zip bomb is stopped by decompressed size limits`() {
        val big = ByteArray(3 * 1024 * 1024)
        val z = zip(listOf("data/faults.json" to big))
        assertThrows(PackRejectedException::class.java) { ZipPackInspector.inspect(ByteArrayInputStream(z), PackLimits(maxTotalBytes = 1024 * 1024, maxEntryBytes = 1024 * 1024)) }
    }
    @Test fun `corrupted json is rejected at assemble`() {
        val bad = "{not json".toByteArray()
        val p = ZipPackInspector.inspect(ByteArrayInputStream(zip(listOf("data/faults.json" to bad))))
        assertThrows(PackRejectedException::class.java) { ZipPackInspector.assemble(p) }
    }
    @Test fun `duplicate file names are rejected`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            z.putNextEntry(ZipEntry("manifest.json")); z.write(json.encodeToString(KnowledgePackManifest.serializer(), manifest).toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("data/faults.json")); z.write(faultsJson); z.closeEntry()
            z.putNextEntry(ZipEntry("DATA/FAULTS.JSON")); z.write(faultsJson); z.closeEntry()
        }
        assertThrows(PackRejectedException::class.java) { ZipPackInspector.inspect(ByteArrayInputStream(out.toByteArray())) }
    }

    private val base = KnowledgeBaseBundle(manifest = manifest.copy(schemaVersion = "1.0.0"), faultCodes = listOf(fault("EDC", "03776", 1, title = "OFFICIAL")))

    @Test fun `incoming data cannot silently replace official records and forged verified status is clamped`() {
        val forged = fault("EDC", "03776", 1, title = "EVIL").copy(verificationStatus = VerificationStatus.VERIFIED_OEM)
        val fresh = fault("FFR", "00647", 10).copy(verificationStatus = VerificationStatus.VERIFIED_OEM)
        val out = PackMergePolicy.merge(base, base.copy(faultCodes = listOf(forged, fresh)))
        assertEquals("OFFICIAL", out.bundle.faultCodes.first { it.key.code == "03776" }.titleAr)
        assertTrue(out.conflicts.any { it.entityType == "FaultCode" })
        val added = out.bundle.faultCodes.first { it.key.code == "00647" }
        assertEquals(VerificationStatus.REFERENCE_ONLY, added.verificationStatus)
        assertEquals(base.manifest, out.bundle.manifest)
    }
    @Test fun `id collision with different composite key is a conflict`() {
        val a = fault("EDC", "03776", 1, title = "OFFICIAL")
        val collide = a.copy(key = a.key.copy(code = "09999"))
        val out = PackMergePolicy.merge(base, base.copy(faultCodes = listOf(collide)))
        assertTrue(out.conflicts.isNotEmpty()); assertEquals(1, out.bundle.faultCodes.size)
    }

    @Test fun `csv handles quoted commas newlines escaped quotes BOM and CRLF`() {
        val rows = CsvParser.parse("﻿module,code,fmi,title\r\nEDC,03776,1,\"Rail, low\"\r\nFFR,00647,10,\"line1\nline2 \"\"q\"\"\"\r\n")
        assertEquals(3, rows.size)
        assertEquals("Rail, low", rows[1][3])
        assertEquals("line1\nline2 \"q\"", rows[2][3])
        assertEquals("module", rows[0][0])
    }
    @Test fun `csv rejects unterminated quotes and stray quotes`() {
        assertThrows(CsvParser.CsvFormatException::class.java) { CsvParser.parse("a,\"b\nc") }
        assertThrows(CsvParser.CsvFormatException::class.java) { CsvParser.parse("a,b\"c,d") }
    }
}
