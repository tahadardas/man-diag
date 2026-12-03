package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.model.WorkshopTruckRecord
import com.example.data.repository.ManDiagnosticRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ManDiagnosticProTest {

    @Test
    fun `repository initializes offline KB persists truck record and creates valid JSON backup`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("MAN Diagnostic Pro", context.getString(R.string.app_name))

        val repo = ManDiagnosticRepository(context)
        repo.initializeOfflineKnowledgeBase()
        assertTrue(repo.isLoaded.value)
        assertTrue(repo.knowledgeBase.value.faultCodes.isNotEmpty())

        val truck = WorkshopTruckRecord(
            id = "test_truck_01",
            vin = "WMA06XZZ9FM123456",
            plateNumber = "MAN-440",
            internalFleetNumber = "F-12",
            truckModelId = "truck_tgx",
            truckModelName = "MAN TGX 18.440",
            productionYear = 2016,
            engineCode = "D2066 LF40",
            gearboxType = "ZF TipMatic",
            emissionStandard = "Euro 5",
            ecuPartNumber = "EDC7C32",
            odometerKm = 310000L,
            operatingHours = 8200L,
            createdAtMillis = System.currentTimeMillis()
        )
        repo.saveTruck(truck)

        val backupRes = repo.createBackupFile()
        assertTrue(backupRes.isSuccess)
        val backupFile = backupRes.getOrThrow()
        assertTrue(backupFile.exists())
        val restored = backupFile.inputStream().use {
            com.example.core.backup.BackupArchiveCodec().read(it, java.io.File(context.cacheDir, "t_restore"))
        }
        assertTrue(restored.archive.trucks.any { it.vin == "WMA06XZZ9FM123456" })
    }
}
