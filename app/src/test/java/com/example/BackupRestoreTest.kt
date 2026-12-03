package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.core.backup.BackupArchiveCodec
import com.example.core.backup.BackupContent
import com.example.core.backup.RestoreMode
import com.example.core.backup.RestorePlanner
import com.example.core.model.FullBackupArchive
import com.example.core.model.WorkshopTruckRecord
import com.example.data.repository.ManDiagnosticRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupRestoreTest {

    private fun truck(id: String, plate: String) = WorkshopTruckRecord(
        id = id, vin = "VIN$id", plateNumber = plate, internalFleetNumber = "", truckModelId = "truck_tgx",
        truckModelName = "TGX", productionYear = 2016, engineCode = "D2066", gearboxType = "", emissionStandard = "",
        ecuPartNumber = "", odometerKm = 1, operatingHours = 1, createdAtMillis = 1
    )

    private fun archive(vararg trucks: WorkshopTruckRecord) =
        FullBackupArchive(schemaVersion = "2.0.0", exportedAtMillis = 1, trucks = trucks.toList(), sessions = emptyList(), workshopNotes = emptyList())

    private fun bytes(content: BackupContent) = ByteArrayOutputStream().also { BackupArchiveCodec().write(it, content) }.toByteArray()

    private fun read(data: ByteArray) =
        BackupArchiveCodec().read(ByteArrayInputStream(data), Files.createTempDirectory("bk").toFile())

    @Test
    fun `merge keeps local copy and reports the conflict`() {
        val plan = RestorePlanner.plan(archive(truck("a", "LOCAL")), archive(truck("a", "OLD"), truck("b", "NEW")), RestoreMode.MERGE)
        assertEquals(listOf("b"), plan.trucks.map { it.id })
        assertEquals(1, plan.conflicts.size)
        assertFalse(plan.clearExisting)
    }

    @Test
    fun `selected truck restores only that truck and never clears`() {
        val plan = RestorePlanner.plan(archive(), archive(truck("a", "A"), truck("b", "B")), RestoreMode.SELECTED_TRUCK, "b")
        assertEquals(listOf("b"), plan.trucks.map { it.id })
        assertFalse(plan.clearExisting)
    }

    @Test
    fun `archive round trip keeps records and attached files`() {
        val doc = File.createTempFile("doc", ".pdf").apply { writeText("content") }
        val result = read(bytes(BackupContent(archive(truck("a", "A")), emptyList(), mapOf("documents/d1" to doc))))
        assertEquals("a", result.archive.trucks.single().id)
        assertEquals("content", result.files.getValue("documents/d1").readText())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `truncated archive without manifest is rejected`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("data/backup.json")); it.write("{}".toByteArray()) }
        read(out.toByteArray())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `path traversal entry is rejected`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("../evil")); it.write(1) }
        read(out.toByteArray())
    }

    @Test
    fun `invalid backup file leaves local trucks unchanged and valid replace applies`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = ManDiagnosticRepository(context)
        repo.initializeOfflineKnowledgeBase()
        repo.saveTruck(truck("local", "LOCAL"))
        val before = repo.allTrucks().map { it.id }.toSet() // the database is shared between tests
        assertTrue("local" in before)
        val bad = File(context.cacheDir, "bad.zip").apply { writeText("PK not really a zip") }
        assertTrue(repo.backups.prepare(Uri.fromFile(bad)).isFailure)

        val good = File(context.cacheDir, "good.zip").apply { writeBytes(bytes(BackupContent(archive(truck("other", "OTHER")), emptyList(), emptyMap()))) }
        val prepared = repo.backups.prepare(Uri.fromFile(good)).getOrThrow()
        assertEquals(before, repo.allTrucks().map { it.id }.toSet())
        repo.backups.apply(prepared, RestoreMode.REPLACE).getOrThrow()
        assertEquals(listOf("other"), repo.allTrucks().map { it.id })
    }
}
