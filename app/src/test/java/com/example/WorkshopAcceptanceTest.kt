package com.example

import com.example.core.diagnostic.FaultCodeParser
import com.example.core.diagnostic.FuelComplaintAssessor
import com.example.core.diagnostic.FuelComplaintData
import com.example.core.model.FaultStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Codes actually seen in the workshop, and the fuel consumption complaint from the same truck. */
class WorkshopAcceptanceTest {

    private val seen = mapOf(
        "EDC" to listOf("00190", "03746", "03751", "03776", "03779", "03789", "03802", "03847", "03929", "03938"),
        "FFR" to listOf("00647", "03118", "03284", "03300"),
        "ZBR" to listOf("00111", "01087", "01088", "02987", "03201", "03502", "04006", "04400", "04523", "05600"),
        "HVAC" to listOf("03020", "03120", "03160", "03200"),
        "KSM" to listOf("03211")
    )

    @Test
    fun `all workshop codes are accepted with their module and no invented FMI or meaning`() {
        val text = seen.entries.joinToString("\n") { (module, codes) -> "$module:\n" + codes.joinToString("\n") }
        val rows = FaultCodeParser.parse(text, emptyList()).rows
        assertEquals(seen.flatMap { (m, codes) -> codes.map { "$m $it" } }, rows.map { "${it.moduleCode} ${it.rawCode}" })
        assertTrue(rows.all { it.fmi == null && it.isUnknown && it.matchedFaultId == null && it.status == FaultStatus.UNKNOWN })
    }

    @Test
    fun `entered FMI and status are preserved`() {
        val rows = FaultCodeParser.parse("EDC 03776-01 active\nFFR 00647-10 stored", emptyList()).rows
        assertEquals(listOf(1, 10), rows.map { it.fmi })
        assertEquals(listOf(FaultStatus.ACTIVE, FaultStatus.STORED), rows.map { it.status })
    }

    @Test
    fun `fuel complaint yields hypotheses and tests without condemning a part`() {
        val result = FuelComplaintAssessor.assess(
            FuelComplaintData(
                litresBefore = 50.0, kmBefore = 140.0, litresNow = 80.0, kmNow = 140.0,
                railTargetIdleBar = 510.0, railActualIdleBar = 516.0,
                cylinderCorrectionsMg = mapOf(6 to 5.2),
                compressionDeltasRpm = listOf(37.0, 36.0, 35.0, 36.0, 36.0, 35.0),
                coolantCelsius = 57.44
            )
        )
        assertTrue(result.observationsAr.first().contains("60.0%"))
        assertTrue(result.hypothesesAr.size > 3)
        assertTrue(result.hypothesesAr.single { "الأسطوانة 6" in it }.contains("غير محسوم"))
        assertTrue(result.requestedTestsAr.any { "تحت الحمل" in it })
        assertTrue(result.limitationsAr.any { "لا يدين المضخة" in it })
        assertTrue((result.hypothesesAr + result.observationsAr).none { "تالف" in it })
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero distance is rejected`() {
        FuelComplaintAssessor.assess(FuelComplaintData(1.0, 0.0, 1.0, 1.0))
    }
}
