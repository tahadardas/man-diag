package com.example.core.pack

import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.VerificationStatus
import kotlinx.serialization.Serializable

@Serializable
enum class PackTrust { BUILT_IN, TRUSTED_SIGNED, USER_IMPORTED }

@Serializable
data class PackConflict(val entityType: String, val entityId: String, val packId: String, val reasonAr: String)

data class MergeResult(val bundle: KnowledgeBaseBundle, val conflicts: List<PackConflict>, val added: Int)

/**
 * Additive merge. A record already present in a higher layer is never replaced; a differing
 * incoming record is reported as a conflict instead.
 */
object PackMerger {

    fun merge(base: KnowledgeBaseBundle, incoming: KnowledgeBaseBundle, trust: PackTrust, packId: String): MergeResult {
        val data = if (trust == PackTrust.TRUSTED_SIGNED) incoming else demote(incoming)
        val conflicts = mutableListOf<PackConflict>()
        var added = 0

        fun <T, K> add(type: String, current: List<T>, extra: List<T>, key: (T) -> K): List<T> {
            val known = current.associateBy(key).toMutableMap()
            val result = current.toMutableList()
            extra.forEach { item ->
                val existing = known[key(item)]
                when {
                    existing == null -> {
                        result.add(item)
                        known[key(item)] = item
                        added++
                    }
                    existing != item -> conflicts.add(
                        PackConflict(type, key(item).toString(), packId, "سجل مختلف بنفس المعرف؛ احتُفظ بالسجل الأعلى ثقة.")
                    )
                }
            }
            return result
        }

        val baseFaultKeys = base.faultCodes.associateBy { it.key to it.issuingModuleCode }
        val newFaults = data.faultCodes.filter { f ->
            val clash = baseFaultKeys[f.key to f.issuingModuleCode]
            if (clash != null && clash.id != f.id) {
                conflicts.add(PackConflict("FaultKey", f.id, packId, "نفس المفتاح المركب معرّف في ${clash.id}."))
                false
            } else true
        }

        val merged = base.copy(
            sources = add("Source", base.sources, data.sources) { it.sourceId },
            trucks = add("Truck", base.trucks, data.trucks) { it.id },
            engines = add("Engine", base.engines, data.engines) { it.id },
            sensors = add("Sensor", base.sensors, data.sensors) { it.id },
            controlUnits = add("ControlUnit", base.controlUnits, data.controlUnits) { it.id },
            connectors = add("Connector", base.connectors, data.connectors) { it.id },
            faultCodes = add("FaultCode", base.faultCodes, newFaults) { it.id },
            fmiDefinitions = add("Fmi", base.fmiDefinitions, data.fmiDefinitions) { it.fmi },
            diagnosticRules = add("Rule", base.diagnosticRules, data.diagnosticRules) { it.ruleId },
            diagnosticTrees = add("Tree", base.diagnosticTrees, data.diagnosticTrees) { it.treeId },
            symptoms = add("Symptom", base.symptoms, data.symptoms) { it.id },
            diagrams = add("Diagram", base.diagrams, data.diagrams) { it.id },
            measurementSpecs = add("Spec", base.measurementSpecs, data.measurementSpecs) { it.id },
            assets = add("Asset", base.assets, data.assets) { it.assetId }
        )
        return MergeResult(merged, conflicts, added)
    }

    /** An unsigned pack cannot grant itself any verification level. */
    fun demote(bundle: KnowledgeBaseBundle): KnowledgeBaseBundle {
        fun low(s: VerificationStatus) = when (s) {
            VerificationStatus.VERIFIED_OEM, VerificationStatus.VERIFIED_SUPPLIER, VerificationStatus.VERIFIED_WORKSHOP ->
                VerificationStatus.REFERENCE_ONLY
            else -> s
        }
        return bundle.copy(
            sources = bundle.sources.map { it.copy(verificationStatus = low(it.verificationStatus)) },
            trucks = bundle.trucks.map { it.copy(verificationStatus = low(it.verificationStatus)) },
            engines = bundle.engines.map { it.copy(verificationStatus = low(it.verificationStatus)) },
            sensors = bundle.sensors.map { s ->
                s.copy(verificationStatus = low(s.verificationStatus), pins = s.pins.map { it.copy(verificationStatus = low(it.verificationStatus)) })
            },
            controlUnits = bundle.controlUnits.map { u ->
                u.copy(verificationStatus = low(u.verificationStatus), testSteps = u.testSteps.map { it.copy(verificationStatus = low(it.verificationStatus)) })
            },
            connectors = bundle.connectors.map { c ->
                c.copy(verificationStatus = low(c.verificationStatus), pins = c.pins.map { it.copy(verificationStatus = low(it.verificationStatus)) })
            },
            faultCodes = bundle.faultCodes.map { f ->
                f.copy(
                    verificationStatus = low(f.verificationStatus),
                    fieldProvenance = f.fieldProvenance.mapValues { it.value.copy(verificationStatus = low(it.value.verificationStatus)) }
                )
            },
            diagnosticRules = bundle.diagnosticRules.map { it.copy(verificationStatus = low(it.verificationStatus)) },
            diagnosticTrees = bundle.diagnosticTrees.map { t ->
                t.copy(verificationStatus = low(t.verificationStatus), nodes = t.nodes.map { it.copy(verificationStatus = low(it.verificationStatus)) })
            },
            symptoms = bundle.symptoms.map { it.copy(verificationStatus = low(it.verificationStatus)) },
            diagrams = bundle.diagrams.map { d ->
                d.copy(
                    verificationStatus = low(d.verificationStatus),
                    nodes = d.nodes.map { it.copy(verificationStatus = low(it.verificationStatus)) },
                    edges = d.edges.map { it.copy(verificationStatus = low(it.verificationStatus)) }
                )
            },
            measurementSpecs = bundle.measurementSpecs.map { it.copy(verificationStatus = low(it.verificationStatus)) }
        )
    }
}
