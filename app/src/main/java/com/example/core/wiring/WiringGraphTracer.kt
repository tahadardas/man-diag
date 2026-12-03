package com.example.core.wiring

import com.example.core.model.VerificationStatus
import com.example.core.model.WiringDiagram
import com.example.core.model.WiringEdge
import com.example.core.model.WiringNode
import com.example.core.model.WiringNodeType

data class CircuitTraceResult(
    val diagramId: String,
    val startNodeId: String,
    val visitedNodeIds: Set<String>,
    val traversedEdgeIds: Set<String>,
    val circuitGroupIds: Set<String>,
    val summaryStepsAr: List<String>,
    val hasUnverifiedEdges: Boolean
)

enum class SharedCircuitStatus { VERIFIED_SHARED_CIRCUIT, REFERENCE_CIRCUIT_HYPOTHESIS }

enum class NetClass { POWER, GROUND, SIGNAL, CAN_H, CAN_L, CAN, LIN, K_LINE }

data class WiringVehicleContext(
    val engineId: String? = null,
    val generationId: String? = null,
    val moduleVariantId: String? = null
)

data class SharedCircuitFinding(
    val diagram: WiringDiagram,
    val circuitGroupId: String,
    val status: SharedCircuitStatus,
    val connectedEntityIds: Set<String>,
    val netClass: NetClass,
    val reasonsAr: List<String>
)

/**
 * Pure Kotlin pin-level wiring graph tracer.
 * - ECU/connector/relay/sensor nodes are NOT electrically transparent: current only continues through
 *   a node on the same pin it entered by. Splices, grounds, fuses and bus nodes are single nets.
 * - Nets of different classes (power/ground/signal/CAN-H/CAN-L/LIN/K-Line) are never merged.
 * - A shared circuit is VERIFIED only from OEM/supplier-verified edges that carry real sources and
 *   match the vehicle context; otherwise the result is only a REFERENCE_CIRCUIT_HYPOTHESIS.
 */
class WiringGraphTracer {

    private val netNodeTypes = setOf(
        WiringNodeType.SPLICE, WiringNodeType.GROUND, WiringNodeType.FUSE, WiringNodeType.CAN_BUS
    )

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

        // state: node + the pin (on that node) the path arrived through; null = start node (all pins).
        data class State(val nodeId: String, val arrivalPin: String?, val isStart: Boolean, val depth: Int)
        val queue = ArrayDeque<State>()
        queue.add(State(startNodeId, null, true, 0))
        val expanded = mutableSetOf<Pair<String, String?>>()

        while (queue.isNotEmpty()) {
            val st = queue.removeFirst()
            if (st.depth >= maxDepth) continue
            if (!expanded.add(st.nodeId to st.arrivalPin) && !st.isStart) continue
            val node = nodeMap[st.nodeId]
            val transparent = node?.type in netNodeTypes
            val edges = adjacency[st.nodeId].orEmpty().filter { e ->
                if (st.isStart || transparent) return@filter true
                val pinHere = if (e.fromNodeId == st.nodeId) e.fromPinLabel else e.toPinLabel
                st.arrivalPin != null && pinHere == st.arrivalPin
            }
            for (edge in edges) {
                if (edge.id in traversedEdges) continue
                traversedEdges.add(edge.id)
                edge.circuitGroupId?.let { circuitGroups.add(it) }
                if (!edge.verificationStatus.isSafeForPinMeasurement()) hasUnverified = true

                val forward = edge.fromNodeId == st.nodeId
                val nextId = if (forward) edge.toNodeId else edge.fromNodeId
                val nextPin = if (forward) edge.toPinLabel else edge.fromPinLabel
                val fromNode = nodeMap[st.nodeId]
                val toNode = nodeMap[nextId]
                val wireLabel = edge.wireNumber?.let { "سلك #$it" } ?: "مسار إشارة"
                val pinInfo = listOfNotNull(edge.fromPinLabel, edge.toPinLabel)
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString(" ← ")
                    ?.let { " ($it)" }
                    ?: ""
                steps.add(
                    "${fromNode?.code ?: st.nodeId} [${fromNode?.labelAr ?: ""}] ⟶ " +
                        "${toNode?.code ?: nextId} [${toNode?.labelAr ?: ""}] | $wireLabel$pinInfo — ${edge.signalTypeAr} (${edge.verificationStatus.labelAr()})"
                )
                visitedNodes.add(nextId)
                queue.add(State(nextId, nextPin, false, st.depth + 1))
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

    fun classifyNet(edge: WiringEdge): NetClass {
        val g = (edge.circuitGroupId ?: "").uppercase()
        return when {
            g.contains("CAN_H") || g.contains("CANH") -> NetClass.CAN_H
            g.contains("CAN_L") || g.contains("CANL") -> NetClass.CAN_L
            g.contains("CAN") -> NetClass.CAN
            g.contains("LIN") -> NetClass.LIN
            g.contains("K_LINE") || g.contains("KLINE") -> NetClass.K_LINE
            g.contains("GND") || g.contains("GROUND") || g.contains("TERM_31") || g.endsWith("_31") -> NetClass.GROUND
            g.contains("TERM_30") || g.contains("TERM_15") || g.contains("KL15") || g.contains("KL30") ||
                g.contains("PWR") || g.contains("POWER") || g.contains("5V") || g.endsWith("_30") || g.endsWith("_15") -> NetClass.POWER
            else -> NetClass.SIGNAL
        }
    }

    private fun contextAllows(diagram: WiringDiagram, ctx: WiringVehicleContext): Boolean {
        if (diagram.applicableEngines.isNotEmpty() && ctx.engineId != null &&
            diagram.applicableEngines.none { it.equals(ctx.engineId, true) }
        ) return false
        if (diagram.applicableGenerations.isNotEmpty() && ctx.generationId != null &&
            diagram.applicableGenerations.none { it.equals(ctx.generationId, true) }
        ) return false
        if (ctx.moduleVariantId != null) {
            val moduleIds = diagram.nodes.filter { it.type == WiringNodeType.MODULE }.mapNotNull { it.linkedEntityId }
            fun norm(v: String) = v.lowercase().filter { it.isLetterOrDigit() }
            val want = norm(ctx.moduleVariantId)
            if (moduleIds.isNotEmpty() && moduleIds.none { norm(it).endsWith(want) || want.endsWith(norm(it)) }) return false
        }
        return true
    }

    /** True when the diagram needs context the caller did not provide, so a verified claim is not allowed. */
    private fun contextUnknown(diagram: WiringDiagram, ctx: WiringVehicleContext): Boolean =
        (diagram.applicableEngines.isNotEmpty() && ctx.engineId == null)

    private fun edgeVerified(edge: WiringEdge, diagram: WiringDiagram, verifiableSources: Set<String>?): Boolean {
        if (!edge.verificationStatus.isSafeForPinMeasurement()) return false
        val refs = edge.sourceRefs.ifEmpty { diagram.sourceRefs }
        if (refs.isEmpty()) return false
        return verifiableSources == null || refs.any { it in verifiableSources }
    }

    private class Dsu {
        private val parent = mutableMapOf<String, String>()
        fun find(x: String): String {
            parent.putIfAbsent(x, x)
            var r = x
            while (parent[r] != r) r = parent[r]!!
            var c = x
            while (parent[c] != r) { val n = parent[c]!!; parent[c] = r; c = n }
            return r
        }
        fun union(a: String, b: String) { parent[find(a)] = find(b) }
    }

    private fun endpointKey(node: WiringNode?, nodeId: String, pin: String?, edgeId: String, side: String): String = when {
        node != null && node.type in netNodeTypes -> "N:$nodeId"
        pin != null -> "P:$nodeId:$pin"
        else -> "X:$edgeId:$side" // unknown pin: never conducts to other edges
    }

    private fun analyse(
        diagram: WiringDiagram,
        targetEntityIds: Set<String>,
        edges: List<WiringEdge>
    ): Pair<Set<String>, Pair<String, NetClass>>? {
        val nodeMap = diagram.nodes.associateBy { it.id }
        val dsu = Dsu()
        for (e in edges) {
            val a = endpointKey(nodeMap[e.fromNodeId], e.fromNodeId, e.fromPinLabel, e.id, "a")
            val b = endpointKey(nodeMap[e.toNodeId], e.toNodeId, e.toPinLabel, e.id, "b")
            dsu.union(a, b)
        }
        val comps = mutableMapOf<String, MutableList<WiringEdge>>()
        for (e in edges) comps.getOrPut(dsu.find(endpointKey(nodeMap[e.fromNodeId], e.fromNodeId, e.fromPinLabel, e.id, "a"))) { mutableListOf() }.add(e)
        for ((_, compEdges) in comps) {
            val classes = compEdges.map { classifyNet(it) }.toSet()
            if (classes.size != 1) continue // mixed power/ground/signal/CAN nets are never merged
            val entities = compEdges.flatMap { listOf(it.fromNodeId, it.toNodeId) }
                .mapNotNull { nodeMap[it]?.linkedEntityId }
                .filter { it in targetEntityIds }.toSet()
            if (entities.size >= 2) {
                val groupId = compEdges.mapNotNull { it.circuitGroupId }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "UNGROUPED"
                return entities to (groupId to classes.first())
            }
        }
        return null
    }

    fun findSharedCircuit(
        diagrams: List<WiringDiagram>,
        linkedEntityIds: Set<String>,
        ctx: WiringVehicleContext = WiringVehicleContext(),
        verifiableSourceIds: Set<String>? = null
    ): SharedCircuitFinding? {
        if (linkedEntityIds.size < 2) return null
        var reference: SharedCircuitFinding? = null
        for (diagram in diagrams) {
            if (!contextAllows(diagram, ctx)) continue
            val verifiedEdges = if (diagram.verificationStatus.isSafeForPinMeasurement() && !contextUnknown(diagram, ctx)) {
                diagram.edges.filter { edgeVerified(it, diagram, verifiableSources = verifiableSourceIds) }
            } else emptyList()
            analyse(diagram, linkedEntityIds, verifiedEdges)?.let { (entities, g) ->
                return SharedCircuitFinding(
                    diagram, g.first, SharedCircuitStatus.VERIFIED_SHARED_CIRCUIT, entities, g.second,
                    listOf("اتصال فعلي على مستوى الأطراف عبر وصلات موثقة بمصدر وسياق مطابق.")
                )
            }
            if (reference == null) {
                val refEdges = diagram.edges.filter { it.verificationStatus != VerificationStatus.MISSING }
                analyse(diagram, linkedEntityIds, refEdges)?.let { (entities, g) ->
                    reference = SharedCircuitFinding(
                        diagram, g.first, SharedCircuitStatus.REFERENCE_CIRCUIT_HYPOTHESIS, entities, g.second,
                        listOf("الاتصال ظاهر في مخطط مرجعي/غير مكتمل التوثيق أو بدون مصدر قابل للتحقق أو بسياق غير مؤكد — فرضية مرجعية فقط.")
                    )
                }
            }
        }
        return reference
    }

    /** Back-compat: returns only circuits that are truly verified. */
    fun findVerifiedSharedCircuit(
        diagrams: List<WiringDiagram>,
        linkedEntityIds: Set<String>,
        ctx: WiringVehicleContext = WiringVehicleContext(),
        verifiableSourceIds: Set<String>? = null
    ): Pair<WiringDiagram, String>? =
        findSharedCircuit(diagrams, linkedEntityIds, ctx, verifiableSourceIds)
            ?.takeIf { it.status == SharedCircuitStatus.VERIFIED_SHARED_CIRCUIT }
            ?.let { it.diagram to it.circuitGroupId }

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
