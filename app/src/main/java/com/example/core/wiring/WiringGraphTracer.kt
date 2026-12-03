package com.example.core.wiring

import com.example.core.model.SourceReference
import com.example.core.model.VerificationStatus
import com.example.core.model.WiringDiagram
import com.example.core.model.WiringEdge
import com.example.core.model.WiringNode
import com.example.core.model.WiringNodeType
import com.example.core.validation.TechnicalSafetyGate

data class CircuitTraceResult(
    val diagramId: String,
    val startNodeId: String,
    val visitedNodeIds: Set<String>,
    val traversedEdgeIds: Set<String>,
    val circuitGroupIds: Set<String>,
    val summaryStepsAr: List<String>,
    val hasUnverifiedEdges: Boolean
)

enum class SharedCircuitKind { VERIFIED_SHARED_CIRCUIT, REFERENCE_CIRCUIT_HYPOTHESIS }

data class CircuitContext(val engine: String? = null, val generation: String? = null, val ecuVariantId: String? = null)

data class SharedCircuitResult(
    val diagram: WiringDiagram,
    val circuitGroupId: String,
    val kind: SharedCircuitKind,
    val pathNodeIds: Set<String>,
    val limitationsAr: List<String>
)

/**
 * Pure Kotlin Graph Data Structure tracer for MAN Wiring Diagram Explorer.
 * Traverses modules, connectors, pins, sensors, splices, fuses, relays, grounds, and CAN buses.
 */
class WiringGraphTracer {

    fun traceFromNode(
        diagram: WiringDiagram,
        startNodeId: String,
        circuitGroupFilter: String? = null,
        maxDepth: Int = 8
    ): CircuitTraceResult {
        val nodeMap = diagram.nodes.associateBy { it.id }
        if (startNodeId !in nodeMap) {
            return CircuitTraceResult(
                diagramId = diagram.id,
                startNodeId = startNodeId,
                visitedNodeIds = emptySet(),
                traversedEdgeIds = emptySet(),
                circuitGroupIds = emptySet(),
                summaryStepsAr = listOf("العقدة المختارة غير موجودة في هذا المخطط."),
                hasUnverifiedEdges = false
            )
        }

        val adjacency = mutableMapOf<String, MutableList<WiringEdge>>()
        for (edge in diagram.edges) {
            if (circuitGroupFilter == null || edge.circuitGroupId == circuitGroupFilter) {
                adjacency.getOrPut(edge.fromNodeId) { mutableListOf() }.add(edge)
                adjacency.getOrPut(edge.toNodeId) { mutableListOf() }.add(edge)
            }
        }

        val visitedNodes = linkedSetOf(startNodeId)
        val traversedEdges = linkedSetOf<String>()
        val circuitGroups = linkedSetOf<String>()
        val steps = mutableListOf<String>()
        var hasUnverified = false

        val queue = ArrayDeque<Pair<String, Int>>()
        queue.add(startNodeId to 0)

        while (queue.isNotEmpty()) {
            val (currentId, depth) = queue.removeFirst()
            if (depth >= maxDepth) continue
            // Arriving at an ECU does not connect its other pins, so the trace stops there.
            if (currentId != startNodeId && nodeMap[currentId]?.type == WiringNodeType.MODULE) continue

            val edges = adjacency[currentId].orEmpty()
            for (edge in edges) {
                if (edge.id in traversedEdges) continue
                traversedEdges.add(edge.id)
                edge.circuitGroupId?.let { circuitGroups.add(it) }
                if (!edge.verificationStatus.isSafeForPinMeasurement()) {
                    hasUnverified = true
                }

                val nextId = if (edge.fromNodeId == currentId) edge.toNodeId else edge.fromNodeId
                val fromNode = nodeMap[currentId]
                val toNode = nodeMap[nextId]
                val wireLabel = edge.wireNumber?.let { "سلك #$it" } ?: "مسار إشارة"
                val pinInfo = listOfNotNull(edge.fromPinLabel, edge.toPinLabel)
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString(" ← ")
                    ?.let { " ($it)" }
                    ?: ""
                val verBadge = edge.verificationStatus.labelAr()
                steps.add(
                    "${fromNode?.code ?: currentId} [${fromNode?.labelAr ?: ""}] ⟶ " +
                        "${toNode?.code ?: nextId} [${toNode?.labelAr ?: ""}] | $wireLabel$pinInfo — ${edge.signalTypeAr} ($verBadge)"
                )

                if (visitedNodes.add(nextId)) {
                    queue.add(nextId to (depth + 1))
                }
            }
        }

        return CircuitTraceResult(
            diagramId = diagram.id,
            startNodeId = startNodeId,
            visitedNodeIds = visitedNodes,
            traversedEdgeIds = traversedEdges,
            circuitGroupIds = circuitGroups,
            summaryStepsAr = steps.ifEmpty { listOf("لا توجد توصيلات مسجلة لهذه العقدة ضمن المخطط الحالي.") },
            hasUnverifiedEdges = hasUnverified
        )
    }

    /**
     * Looks for a real conducting path between two of the linked components, at pin level.
     * A matching circuitGroupId alone proves nothing. The result is
     * [SharedCircuitKind.VERIFIED_SHARED_CIRCUIT] only when every wire on the path is backed by a
     * verifiable source and the diagram applies to this vehicle; otherwise it is a hypothesis.
     */
    fun findSharedCircuit(
        diagrams: List<WiringDiagram>,
        linkedEntityIds: Set<String>,
        context: CircuitContext = CircuitContext(),
        sources: List<SourceReference> = emptyList()
    ): SharedCircuitResult? {
        if (linkedEntityIds.size < 2) return null
        val verifiable = TechnicalSafetyGate.verifiableSourceIds(sources)
        var hypothesis: SharedCircuitResult? = null
        for (diagram in diagrams) {
            val targets = diagram.nodes.filter { it.linkedEntityId in linkedEntityIds && it.type != WiringNodeType.MODULE }
            if (targets.map { it.linkedEntityId }.distinct().size < 2) continue
            val applicability = applicabilityProblems(diagram, context)
            val groups = diagram.edges.filter { it.circuitGroupId != null }.groupBy { it.circuitGroupId!! to netClass(it) }
            for ((key, edges) in groups) {
                // Prefer a path made only of proven wires; fall back to any documented wire.
                val proven = edges.filter { isProvenEdge(it, diagram, verifiable) }
                val provenPath = connectedTargets(diagram, proven, targets)
                if (provenPath != null && applicability.isEmpty()) {
                    return SharedCircuitResult(
                        diagram, key.first, SharedCircuitKind.VERIFIED_SHARED_CIRCUIT,
                        provenPath, emptyList()
                    )
                }
                if (hypothesis == null) {
                    val usable = edges.filter {
                        it.verificationStatus != VerificationStatus.MISSING && it.verificationStatus != VerificationStatus.UNVERIFIED
                    }
                    connectedTargets(diagram, usable, targets)?.let { path ->
                        hypothesis = SharedCircuitResult(
                            diagram, key.first, SharedCircuitKind.REFERENCE_CIRCUIT_HYPOTHESIS, path,
                            applicability + if (provenPath == null) listOf("أسلاك المسار غير مثبتة بمصدر يمكن التحقق منه.") else emptyList()
                        )
                    }
                }
            }
        }
        return hypothesis
    }

    /** Verified circuits only. */
    fun findVerifiedSharedCircuit(
        diagrams: List<WiringDiagram>,
        linkedEntityIds: Set<String>,
        context: CircuitContext = CircuitContext(),
        sources: List<SourceReference> = emptyList()
    ): Pair<WiringDiagram, String>? = findSharedCircuit(diagrams, linkedEntityIds, context, sources)
        ?.takeIf { it.kind == SharedCircuitKind.VERIFIED_SHARED_CIRCUIT }
        ?.let { it.diagram to it.circuitGroupId }

    private fun isProvenEdge(edge: WiringEdge, diagram: WiringDiagram, verifiable: Set<String>): Boolean =
        edge.verificationStatus.isSafeForPinMeasurement() &&
            edge.sourceRefs.ifEmpty { diagram.sourceRefs }.any { it in verifiable }

    private fun applicabilityProblems(diagram: WiringDiagram, context: CircuitContext): List<String> {
        val problems = mutableListOf<String>()
        fun applies(declared: List<String>, actual: String?): Boolean {
            if (declared.isEmpty() || declared.any { it.equals("ALL", true) }) return true
            val have = actual?.uppercase()?.takeIf { it.isNotBlank() } ?: return false
            return declared.any { d -> have.contains(d.uppercase()) || d.uppercase().contains(have) }
        }
        if (!applies(diagram.applicableEngines, context.engine)) problems.add("لم يثبت تطابق إصدار المحرك مع المخطط.")
        if (!applies(diagram.applicableGenerations, context.generation)) problems.add("لم يثبت تطابق جيل المركبة مع المخطط.")
        val units = diagram.nodes.filter { it.type == WiringNodeType.MODULE }.mapNotNull { it.linkedEntityId }
        val selected = context.ecuVariantId
        if (units.isNotEmpty() && (selected == null || selected !in units)) problems.add("لم يثبت تطابق رقم/إصدار الوحدة مع المخطط.")
        return problems
    }

    enum class NetClass { POWER, GROUND, SIGNAL, CAN_H, CAN_L, CAN_PAIR, LIN, K_LINE }

    fun netClass(edge: WiringEdge): NetClass {
        val text = "${edge.circuitGroupId.orEmpty()} ${edge.signalTypeAr} ${edge.fromPinLabel.orEmpty()} ${edge.toPinLabel.orEmpty()}".uppercase()
        val high = Regex("CAN[ _-]?H(?:IGH)?(?![A-Z])").containsMatchIn(text)
        val low = Regex("CAN[ _-]?L(?:OW)?(?![A-Z])").containsMatchIn(text)
        return when {
            high && !low -> NetClass.CAN_H
            low && !high -> NetClass.CAN_L
            text.contains("CAN") -> NetClass.CAN_PAIR
            Regex("(?<![A-Z])LIN(?![A-Z])").containsMatchIn(text) -> NetClass.LIN
            text.contains("K-LINE") || text.contains("K_LINE") -> NetClass.K_LINE
            text.contains("GND") || text.contains("GROUND") || text.contains("TERM_31") || text.contains("أرضي") -> NetClass.GROUND
            text.contains("TERM_30") || text.contains("TERM_15") || text.contains("SUPPLY") || text.contains("5V") ||
                text.contains("POWER") || text.contains("تغذية") -> NetClass.POWER
            else -> NetClass.SIGNAL
        }
    }

    /**
     * Pin-level search. Splices, grounds, buses and fuses join all their wires; every other node
     * (ECU, connector, sensor, relay) joins two wires only on the same labelled pin, so an ECU is
     * never treated as if all its pins were connected together.
     */
    private fun connectedTargets(diagram: WiringDiagram, edges: List<WiringEdge>, targets: List<WiringNode>): Set<String>? {
        val nodes = diagram.nodes.associateBy { it.id }
        val joining = setOf(WiringNodeType.SPLICE, WiringNodeType.GROUND, WiringNodeType.CAN_BUS, WiringNodeType.FUSE)
        val targetIds = targets.map { it.id }.toSet()
        fun terminal(nodeId: String, pin: String?, edgeId: String): String {
            val type = nodes[nodeId]?.type
            return when {
                type in joining -> nodeId
                pin != null -> "$nodeId#$pin"
                nodeId in targetIds -> nodeId // a component end without a pin label is the component itself
                else -> "$nodeId?$edgeId"
            }
        }
        val adjacency = mutableMapOf<String, MutableSet<String>>()
        val owners = mutableMapOf<String, String>()
        edges.forEach { e ->
            if (e.fromNodeId !in nodes || e.toNodeId !in nodes) return@forEach
            val a = terminal(e.fromNodeId, e.fromPinLabel, e.id)
            val b = terminal(e.toNodeId, e.toPinLabel, e.id)
            owners[a] = e.fromNodeId
            owners[b] = e.toNodeId
            adjacency.getOrPut(a) { mutableSetOf() }.add(b)
            adjacency.getOrPut(b) { mutableSetOf() }.add(a)
        }
        for (start in targets) {
            val queue = ArrayDeque(owners.filterValues { it == start.id }.keys)
            val seen = queue.toMutableSet()
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val owner = owners.getValue(current)
                val ownerEntity = nodes.getValue(owner).linkedEntityId
                if (owner != start.id && owner in targetIds) {
                    if (ownerEntity != start.linkedEntityId) return seen.map { owners.getValue(it) }.toSet()
                    continue
                }
                adjacency[current].orEmpty().forEach { if (seen.add(it)) queue.add(it) }
            }
        }
        return null
    }

    fun searchNodes(diagram: WiringDiagram, query: String): List<WiringNode> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return diagram.nodes.filter { node ->
            node.code.lowercase().contains(q) ||
                node.labelAr.lowercase().contains(q) ||
                node.labelEn.lowercase().contains(q) ||
                node.detailsAr.lowercase().contains(q)
        }
    }
}
