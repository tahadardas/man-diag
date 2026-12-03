package com.example

import com.example.core.diagnostic.FaultCatalogIndex
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultLookupContext
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.search.GlobalSearchEngine
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.system.measureNanoTime

/**
 * Measured on the host JVM with synthetic records that exist only in this test.
 * The numbers are not phone measurements.
 */
class SyntheticBenchmarkTest {

    private val bundle: KnowledgeBaseBundle = Json { ignoreUnknownKeys = true }.decodeFromString(
        KnowledgeBaseBundle.serializer(),
        File("src/main/assets/knowledge-base/man_kb_bundle.json").readText(Charsets.UTF_8)
    )

    private fun synthetic(count: Int): List<FaultCodeEntry> {
        val template = bundle.faultCodes.first()
        return (0 until count).map {
            template.copy(id = "synthetic_$it", key = template.key.copy(code = "%05d".format(it)), titleAr = "سجل اصطناعي $it", titleEn = "synthetic $it")
        }
    }

    @Test
    fun `lookup parse and search with large synthetic catalogs`() {
        val report = StringBuilder("records,indexBuildMs,lookups1000Ms,parse200Ms,firstSearchMs,repeatSearchMs\n")
        for (size in listOf(10_000, 50_000)) {
            val faults = synthetic(size)
            lateinit var index: FaultCatalogIndex
            val build = measureNanoTime { index = FaultCatalogIndex(faults) }
            var found = 0
            val lookups = measureNanoTime {
                repeat(1000) {
                    if (index.lookup("%05d".format(it * 7), null, FaultLookupContext()).candidates.isNotEmpty()) found++
                }
            }
            assertEquals(1000, found)
            val text = (0 until 200).joinToString("\n") { "EDC %05d".format(it) }
            var parsed = 0
            val parse = measureNanoTime { parsed = FaultCodeParser.parse(text, faults).rows.size }
            assertEquals(200, parsed)
            val large = bundle.copy(faultCodes = faults)
            val engine = GlobalSearchEngine({ large }, { emptyList() })
            var hits = 0
            val first = measureNanoTime { hits = engine.searchDetailed("اصطناعي").results.size }
            val repeated = measureNanoTime { engine.searchDetailed("synthetic 99") }
            assertTrue(hits > 0)
            report.append("$size,${build / 1_000_000},${lookups / 1_000_000},${parse / 1_000_000},${first / 1_000_000},${repeated / 1_000_000}\n")
        }
        File("build/benchmarks").apply { mkdirs() }.resolve("synthetic.csv").writeText(report.toString())
    }
}
