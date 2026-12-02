package com.example.hardening

import com.example.core.ai.DiagnosticContext
import com.example.core.diagnostic.FaultCatalogIndex
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.diagnostic.FaultMatcher
import com.example.core.diagnostic.RuleBasedDiagnosticProvider
import com.example.core.model.FaultLookupContext
import com.example.core.model.FaultMatchQuality
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * SYNTHETIC benchmark data only (generated here, never shipped in the knowledge base).
 * Measured numbers are printed to build/perf-results.txt and quoted in docs/PERFORMANCE_REPORT.md.
 * Scope: pure-JVM core (matcher/parser/engine). Android UI/Room/FTS/cold-start/RAM are NOT measured here.
 */
class PerformanceBenchmarkTest {
    private val mods = listOf("EDC", "FFR", "ZBR", "EBS", "ECAS", "TCU", "SCR", "HVAC", "KSM", "PTM")
    private fun catalog(n: Int) = (0 until n).map { i -> fault(mods[i % mods.size], "%05d".format(i / mods.size + 1), fmi = i % 5, title = "syn$i") }

    private fun report(line: String) {
        println(line)
        File("build").mkdirs(); File("build/perf-results.txt").appendText(line + "\n")
    }

    @Test fun `exact lookup stays far below 100ms with 50k records and batch of 200 does not block`() {
        for (n in listOf(10_000, 50_000)) {
            val cat = catalog(n)
            val t0 = System.nanoTime(); val index = FaultCatalogIndex(cat); val buildMs = (System.nanoTime() - t0) / 1e6
            val ctx = FaultLookupContext(moduleFamilyCode = "EDC")
            val t1 = System.nanoTime()
            var found = 0
            repeat(1000) { i -> if (FaultMatcher.match(index, ctx, "%05d".format(i % (n / 10) + 1), (i % 5)).quality == FaultMatchQuality.EXACT_VARIANT_AND_FMI) found++ }
            val perLookupMs = (System.nanoTime() - t1) / 1e6 / 1000
            assertTrue("lookup hit rate", found > 0)
            val text = (1..200).joinToString("\n") { "EDC ${"%05d".format(it)}" }
            val t2 = System.nanoTime(); val parsed = FaultCodeParser.parseDetailed(text, cat, "EDC").rows; val parseMs = (System.nanoTime() - t2) / 1e6
            val engine = RuleBasedDiagnosticProvider({ cat }, { emptyList() }, { emptyList() }, { emptyList() }, { emptyList() })
            val t3 = System.nanoTime(); engine.analyze(DiagnosticContext(faults = parsed)); val analyseMs = (System.nanoTime() - t3) / 1e6
            report("records=$n indexBuild=%.1fms exactLookup=%.4fms/lookup parse200=%.1fms analyse200=%.1fms".format(buildMs, perLookupMs, parseMs, analyseMs))
            assertTrue("exact lookup < 100ms", perLookupMs < 100.0)
            assertEquals(200, parsed.size)
        }
    }
}
