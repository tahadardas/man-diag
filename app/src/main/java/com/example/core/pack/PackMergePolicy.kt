package com.example.core.pack

import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.VerificationStatus

data class MergeConflict(val entityType: String, val id: String, val reasonAr: String)

data class MergeOutcome(
    val bundle: KnowledgeBaseBundle,
    val conflicts: List<MergeConflict>,
    val addedCount: Int,
    val statusClampedCount: Int
)

/**
 * Merge policy for imported data:
 * - Built-in (base) records are never silently replaced; an incoming record with an existing id or the same
 *   composite fault key is reported as a conflict and the base record is kept.
 * - Untrusted incoming data can never carry a verification level above REFERENCE_ONLY.
 * - The base manifest is preserved (an incoming pack cannot rewrite identity/coverage of the catalog).
 */
object PackMergePolicy {

    fun clamp(status: VerificationStatus, trusted: Boolean): VerificationStatus =
        if (trusted) status else when (status) {
            VerificationStatus.VERIFIED_OEM, VerificationStatus.VERIFIED_SUPPLIER, VerificationStatus.VERIFIED_WORKSHOP -> VerificationStatus.REFERENCE_ONLY
            else -> status
        }

    fun merge(base: KnowledgeBaseBundle, incoming: KnowledgeBaseBundle, trusted: Boolean = false): MergeOutcome {
        val conflicts = mutableListOf<MergeConflict>()
        var added = 0
        var clamped = 0
        fun st(s: VerificationStatus): VerificationStatus {
            val c = clamp(s, trusted); if (c != s) clamped++; return c
        }
        fun <T> mergeList(type: String, baseList: List<T>, inc: List<T>, id: (T) -> String): List<T> {
            val existing = baseList.map(id).toMutableSet()
            val result = baseList.toMutableList()
            for (item in inc) {
                val key = id(item)
                if (!existing.add(key)) conflicts.add(MergeConflict(type, key, "المعرّف موجود مسبقاً في الكتالوج الأساسي — لم يُستبدل."))
                else { result.add(item); added++ }
            }
            return result
        }
        val baseKeys = base.faultCodes.map { it.key }.toSet()
        val incFaults = incoming.faultCodes.filter { f ->
            if (f.key in baseKeys) { conflicts.add(MergeConflict("FaultCode", f.id, "مفتاح عطل مركب مطابق لسجل أساسي (${f.key.moduleVariant}/${f.key.code}/FMI${f.key.fmi}) — لم يُستبدل.")); false } else true
        }.map { it.copy(verificationStatus = st(it.verificationStatus)) }

        val merged = base.copy(
            sources = mergeList("Source", base.sources, incoming.sources.map { it.copy(verificationStatus = st(it.verificationStatus)) }) { it.sourceId },
            trucks = mergeList("Truck", base.trucks, incoming.trucks) { it.id },
            engines = mergeList("Engine", base.engines, incoming.engines) { it.id },
            sensors = mergeList("Sensor", base.sensors, incoming.sensors.map { it.copy(verificationStatus = st(it.verificationStatus)) }) { it.id },
            controlUnits = mergeList("ControlUnit", base.controlUnits, incoming.controlUnits.map { it.copy(verificationStatus = st(it.verificationStatus)) }) { it.id },
            connectors = mergeList("Connector", base.connectors, incoming.connectors.map { c ->
                c.copy(verificationStatus = st(c.verificationStatus), pins = c.pins.map { p -> p.copy(verificationStatus = st(p.verificationStatus)) })
            }) { it.id },
            faultCodes = mergeList("FaultCode", base.faultCodes, incFaults) { it.id },
            fmiDefinitions = base.fmiDefinitions + incoming.fmiDefinitions.filter { n -> base.fmiDefinitions.none { it.fmi == n.fmi } },
            diagnosticRules = mergeList("DiagnosticRule", base.diagnosticRules, incoming.diagnosticRules.map { it.copy(verificationStatus = st(it.verificationStatus)) }) { it.ruleId },
            diagnosticTrees = mergeList("DiagnosticTree", base.diagnosticTrees, incoming.diagnosticTrees.map { it.copy(verificationStatus = st(it.verificationStatus)) }) { it.treeId },
            symptoms = mergeList("Symptom", base.symptoms, incoming.symptoms.map { it.copy(verificationStatus = st(it.verificationStatus)) }) { it.id },
            diagrams = mergeList("Diagram", base.diagrams, incoming.diagrams.map { d ->
                d.copy(verificationStatus = st(d.verificationStatus), edges = d.edges.map { e -> e.copy(verificationStatus = st(e.verificationStatus)) })
            }) { it.id },
            measurementSpecs = mergeList("MeasurementSpec", base.measurementSpecs, incoming.measurementSpecs.map { it.copy(verificationStatus = st(it.verificationStatus)) }) { it.id },
            assets = mergeList("Asset", base.assets, incoming.assets) { it.assetId }
        )
        return MergeOutcome(merged, conflicts, added, clamped)
    }
}
