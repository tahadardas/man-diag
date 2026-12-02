package com.example.core.wiring

import com.example.core.model.VerificationStatus
import com.example.core.model.WiringDiagram
import com.example.core.model.WiringEdge
import com.example.core.model.WiringNode

data class CircuitTraceResult(
    val diagramId: String,
    val startNodeId: String,
    val visitedNodeIds: Set<String>,
    val traversedEdgeIds: Set<String>,
    val circuitGroupIds: Set<String>,
    val summaryStepsAr: List<String>,
    val hasUnverifiedEdges: Boolean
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
     * Proves whether a set of component/sensor IDs actually share a verified circuit
     * (e.g. shared 5V reference, shared ground, or shared CAN bus) according to documented diagrams.
     * Prevents false shared-supply assumptions required by Section 17!
     */
    fun findVerifiedSharedCircuit(
        diagrams: List<WiringDiagram>,
        linkedEntityIds: Set<String>
    ): Pair<WiringDiagram, String>? {
        if (linkedEntityIds.size < 2) return null
        for (diagram in diagrams) {
            val matchingNodes = diagram.nodes.filter { node ->
                node.linkedEntityId != null && node.linkedEntityId in linkedEntityIds
            }
            if (matchingNodes.size < 2) continue
            val nodeIds = matchingNodes.map { it.id }.toSet()

            // Group verified edges by circuitGroupId
            val edgesByGroup = diagram.edges
                .filter { it.circuitGroupId != null && it.verificationStatus != VerificationStatus.MISSING && it.verificationStatus != VerificationStatus.UNVERIFIED }
                .groupBy { it.circuitGroupId!! }

            for ((groupId, edges) in edgesByGroup) {
                val groupNodes = edges.flatMap { listOf(it.fromNodeId, it.toNodeId) }.toSet()
                val coveredTargets = nodeIds.intersect(groupNodes)
                if (coveredTargets.size >= 2) {
                    return diagram to groupId
                }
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
