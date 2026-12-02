package com.example.feature.diagrams

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.WiringDiagram
import com.example.core.model.WiringNode
import com.example.core.model.WiringNodeType
import com.example.core.wiring.CircuitTraceResult
import com.example.core.wiring.WiringGraphTracer
import com.example.ui.ManAppViewModel
import com.example.ui.components.CodePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SafetyWarningBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.VerificationBadge
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal
import kotlin.math.hypot

/**
 * Section 13: Interactive Pin-Labeled Wiring Diagram Explorer with Zoom/Pan, Full-Screen view,
 * Node Search, real-time WiringGraphTracer BFS highlighting, on-canvas pin labels, and
 * one-tap deep navigation to ECU Pinout Explorer or Sensor Workbench.
 */
@Composable
fun WiringDiagramScreen(
    viewModel: ManAppViewModel,
    initialDiagramId: String? = null,
    onOpenEcuPinout: ((String) -> Unit)? = null,
    onOpenSensorDetail: ((String) -> Unit)? = null
) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    val tracer = remember { WiringGraphTracer() }

    var selectedDiagramId by remember(initialDiagramId, kb.diagrams) {
        mutableStateOf(initialDiagramId ?: kb.diagrams.firstOrNull()?.id)
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedNodeId by remember { mutableStateOf<String?>(null) }
    var traceResult by remember { mutableStateOf<CircuitTraceResult?>(null) }
    var fullScreen by remember { mutableStateOf(false) }

    val activeDiagram = remember(kb.diagrams, selectedDiagramId) {
        kb.diagrams.firstOrNull { it.id == selectedDiagramId } ?: kb.diagrams.firstOrNull()
    }

    if (activeDiagram == null) {
        EmptyStateCard(
            title = "لا توجد مخططات كهربائية متاحة",
            subtitle = "استورد حزمة معرفة تحتوي على مخططات كهربائية من قسم المزيد.",
            icon = Icons.Filled.Cable,
            modifier = Modifier.padding(16.dp)
        )
        return
    }

    val selectedNode = remember(activeDiagram, selectedNodeId) {
        activeDiagram.nodes.firstOrNull { it.id == selectedNodeId }
    }
    val connectedEdges = remember(activeDiagram, selectedNodeId) {
        if (selectedNodeId == null) emptyList()
        else activeDiagram.edges.filter { it.fromNodeId == selectedNodeId || it.toNodeId == selectedNodeId }
    }
    val matchedNodes = remember(activeDiagram, searchQuery) {
        if (searchQuery.isBlank()) emptyList() else tracer.searchNodes(activeDiagram, searchQuery)
    }

    fun selectAndTrace(node: WiringNode) {
        selectedNodeId = node.id
        traceResult = tracer.traceFromNode(activeDiagram, node.id)
    }

    if (fullScreen) {
        Dialog(
            onDismissRequest = { fullScreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0B1728)) {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(activeDiagram.titleAr, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        IconButton(onClick = { fullScreen = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "إغلاق ملء الشاشة", tint = Color.White)
                        }
                    }
                    InteractiveWiringCanvas(
                        diagram = activeDiagram,
                        selectedNodeId = selectedNodeId,
                        traceResult = traceResult,
                        onNodeTap = ::selectAndTrace,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("wiring_diagram_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "المخططات الكهربائية التفاعلية بأرقام البنات (${kb.diagrams.size} مخططات)",
                subtitle = "تكبير وتصغير، أرقام البنات مرسومة على الأسلاك والعقد، وفتح مباشر لـ Pinout العقول مثل EDC و FFR.",
                icon = Icons.Filled.Cable
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(kb.diagrams, key = { it.id }) { diag ->
                    FilterChip(
                        selected = diag.id == activeDiagram.id,
                        onClick = {
                            selectedDiagramId = diag.id
                            selectedNodeId = null
                            traceResult = null
                        },
                        label = { Text(diag.titleAr) },
                        modifier = Modifier.testTag("diagram_chip_${diag.id}")
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CodePill(if (activeDiagram.isRedrawnFunctionalDiagram) "مخطط وظيفي بأرقام البنات" else "مخطط مصنعي", AccentBlue)
                    VerificationBadge(activeDiagram.verificationStatus)
                }
                IconButton(onClick = { fullScreen = true }, modifier = Modifier.testTag("diagram_fullscreen_btn")) {
                    Icon(Icons.Filled.Fullscreen, contentDescription = "ملء الشاشة", tint = TechnicalTeal)
                }
            }
        }

        item {
            SafetyWarningBanner(text = activeDiagram.diagramDisclaimerAr, isCritical = false)
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().testTag("diagram_node_search"),
                placeholder = { Text("ابحث داخل المخطط: A435, EDC, FFR, B36, F371, CAN...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "بحث") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
        }

        if (matchedNodes.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(matchedNodes, key = { it.id }) { node ->
                        FilterChip(
                            selected = selectedNodeId == node.id,
                            onClick = { selectAndTrace(node) },
                            label = { Text("${node.code}: ${node.labelAr}") }
                        )
                    }
                }
            }
        }

        item {
            InteractiveWiringCanvas(
                diagram = activeDiagram,
                selectedNodeId = selectedNodeId,
                traceResult = traceResult,
                onNodeTap = ::selectAndTrace,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(370.dp)
            )
        }

        // Selected Node + Connected Pins Inspector Card
        selectedNode?.let { node ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("selected_node_pin_inspector"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.65f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                CodePill(node.code, nodeTypeColor(node.type))
                                Text(node.labelAr, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            VerificationBadge(node.verificationStatus)
                        }
                        if (!node.detailsAr.isNullOrBlank()) {
                            Text(node.detailsAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        if (connectedEdges.isNotEmpty()) {
                            Text("الأطراف والبنات المتصلة بهذه الوحدة:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = TechnicalTeal)
                            connectedEdges.forEach { edge ->
                                val otherId = if (edge.fromNodeId == node.id) edge.toNodeId else edge.fromNodeId
                                val otherNode = activeDiagram.nodes.firstOrNull { it.id == otherId }
                                val myPin = if (edge.fromNodeId == node.id) edge.fromPinLabel else edge.toPinLabel
                                val otherPin = if (edge.fromNodeId == node.id) edge.toPinLabel else edge.fromPinLabel
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "بن ${myPin ?: "—"} ↔ ${otherNode?.code ?: ""} (${otherPin ?: "—"})",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "${edge.signalTypeAr} • سلك: ${edge.wireNumber ?: "مرجعي"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    CodePill(edge.wireNumber ?: "PIN", parseHexSafe(edge.illustrativeColorHex))
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            }
                        }

                        val linked = node.linkedEntityId
                        if (linked != null && linked.startsWith("ecu_") && onOpenEcuPinout != null) {
                            Button(
                                onClick = { onOpenEcuPinout(linked) },
                                modifier = Modifier.fillMaxWidth().testTag("diagram_open_ecu_pinout_btn"),
                                colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal)
                            ) {
                                Icon(Icons.Filled.Memory, contentDescription = null)
                                Text("  فتح جدول ومخطط البنات الكامل (Pinout) لوحدة ${node.code}")
                            }
                        } else if (linked != null && linked.startsWith("sens_") && onOpenSensorDetail != null) {
                            Button(
                                onClick = { onOpenSensorDetail(linked) },
                                modifier = Modifier.fillMaxWidth().testTag("diagram_open_sensor_btn"),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                            ) {
                                Icon(Icons.Filled.Sensors, contentDescription = null)
                                Text("  فتح الصورة التفاعلية وفحص حساس ${node.labelAr}")
                            }
                        }
                    }
                }
            }
        }

        // Nodes Directory for easy one-tap tracing
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("عقد المخطط (اضغط لتتبع المسار وعرض البنات)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(activeDiagram.nodes, key = { it.id }) { node ->
                            FilterChip(
                                selected = selectedNodeId == node.id,
                                onClick = { selectAndTrace(node) },
                                label = { Text("${node.code} • ${node.labelAr}") },
                                modifier = Modifier.testTag("diagram_node_${node.id}")
                            )
                        }
                    }
                }
            }
        }

        traceResult?.let { trace ->
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("wiring_trace_result"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, TechnicalTeal.copy(alpha = 0.55f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("نتيجة تتبع الدائرة الكهربائية (${trace.traversedEdgeIds.size} وصلات)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TechnicalTeal)
                            if (trace.circuitGroupIds.isNotEmpty()) {
                                CodePill(trace.circuitGroupIds.joinToString("/"), AccentBlue)
                            }
                        }
                        if (trace.hasUnverifiedEdges) {
                            SafetyWarningBanner(
                                text = "تحتوي الدائرة على مسارات مرجعية/غير موثقة بأرقام شاصي — الألوان توضيحية فقط ويجب مطابقة رقم السلك في مخطط MAN الرسمي.",
                                isCritical = false
                            )
                        }
                        trace.summaryStepsAr.forEachIndexed { idx, line ->
                            Text("${idx + 1}. $line", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveWiringCanvas(
    diagram: WiringDiagram,
    selectedNodeId: String?,
    traceResult: CircuitTraceResult?,
    onNodeTap: (WiringNode) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    var scale by remember(diagram.id) { mutableFloatStateOf(1f) }
    var pan by remember(diagram.id) { mutableStateOf(Offset.Zero) }

    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1728)),
        border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(14.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("wiring_canvas_${diagram.id}")
                    .pointerInput(diagram.id) {
                        detectTransformGestures { _, gesturePan, gestureZoom, _ ->
                            scale = (scale * gestureZoom).coerceIn(0.75f, 3.0f)
                            pan += gesturePan
                        }
                    }
                    .pointerInput(diagram.id, scale, pan) {
                        detectTapGestures { tap ->
                            val padX = 52f
                            val padY = 44f
                            val w = size.width - padX * 2f
                            val h = size.height - padY * 2f
                            val nearest = diagram.nodes.minByOrNull { node ->
                                val nx = (padX + node.xNorm * w) * scale + pan.x
                                val ny = (padY + node.yNorm * h) * scale + pan.y
                                hypot(tap.x - nx, tap.y - ny)
                            }
                            if (nearest != null) {
                                val nx = (padX + nearest.xNorm * w) * scale + pan.x
                                val ny = (padY + nearest.yNorm * h) * scale + pan.y
                                if (hypot(tap.x - nx, tap.y - ny) < 76f * scale) {
                                    onNodeTap(nearest)
                                }
                            }
                        }
                    }
            ) {
                val padX = 52f
                val padY = 44f
                val w = size.width - padX * 2f
                val h = size.height - padY * 2f
                val nodePositions = diagram.nodes.associate { node ->
                    node.id to Offset(
                        x = (padX + node.xNorm * w) * scale + pan.x,
                        y = (padY + node.yNorm * h) * scale + pan.y
                    )
                }

                // Subtle blueprint grid
                val gridStep = 40f * scale
                if (gridStep >= 18f) {
                    var gx = pan.x % gridStep
                    while (gx < size.width) {
                        drawLine(Color(0xFF15273E), Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                        gx += gridStep
                    }
                    var gy = pan.y % gridStep
                    while (gy < size.height) {
                        drawLine(Color(0xFF15273E), Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                        gy += gridStep
                    }
                }

                // Edges + Pin Number Pills along wires
                diagram.edges.forEach { edge ->
                    val p1 = nodePositions[edge.fromNodeId] ?: return@forEach
                    val p2 = nodePositions[edge.toNodeId] ?: return@forEach
                    val highlighted = traceResult != null && edge.id in traceResult.traversedEdgeIds
                    val baseColor = parseHexSafe(edge.illustrativeColorHex)
                    val color = if (traceResult == null || highlighted) baseColor else baseColor.copy(alpha = 0.22f)
                    val strokeW = if (highlighted) 5.5f else 3f
                    val midX = (p1.x + p2.x) / 2f
                    drawLine(color, p1, Offset(midX, p1.y), strokeWidth = strokeW)
                    drawLine(color, Offset(midX, p1.y), Offset(midX, p2.y), strokeWidth = strokeW)
                    drawLine(color, Offset(midX, p2.y), p2, strokeWidth = strokeW)

                    // Draw pin number tag directly on the wire midpoint
                    val pinBadgeText = buildString {
                        if (!edge.fromPinLabel.isNullOrBlank()) append(edge.fromPinLabel)
                        if (!edge.toPinLabel.isNullOrBlank()) {
                            if (isNotEmpty()) append("→")
                            append(edge.toPinLabel)
                        }
                    }.ifBlank { edge.wireNumber.orEmpty() }

                    if (pinBadgeText.isNotBlank() && (traceResult == null || highlighted)) {
                        val badgeLayout = textMeasurer.measure(
                            text = pinBadgeText,
                            style = TextStyle(
                                color = Color.White,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                        val bx = midX - badgeLayout.size.width / 2f - 4f
                        val by = (p1.y + p2.y) / 2f - badgeLayout.size.height / 2f - 2f
                        drawRoundRect(
                            color = Color(0xEB081220),
                            topLeft = Offset(bx, by),
                            size = Size(badgeLayout.size.width + 8f, badgeLayout.size.height + 4f),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                        drawRoundRect(
                            color = color.copy(alpha = 0.85f),
                            topLeft = Offset(bx, by),
                            size = Size(badgeLayout.size.width + 8f, badgeLayout.size.height + 4f),
                            cornerRadius = CornerRadius(6f, 6f),
                            style = Stroke(1.2f)
                        )
                        drawText(
                            textLayoutResult = badgeLayout,
                            topLeft = Offset(bx + 4f, by + 2f)
                        )
                    }
                }

                // Nodes with Code + Arabic title drawn directly inside
                diagram.nodes.forEach { node ->
                    val pos = nodePositions[node.id] ?: return@forEach
                    val isSelected = node.id == selectedNodeId
                    val inTrace = traceResult == null || node.id in traceResult.visitedNodeIds
                    val nodeColor = nodeTypeColor(node.type)
                    val s = scale.coerceIn(0.85f, 1.45f)
                    val bw = 92f * s
                    val bh = 42f * s

                    drawRoundRect(
                        color = nodeColor.copy(alpha = if (inTrace) 0.94f else 0.28f),
                        topLeft = Offset(pos.x - bw / 2f, pos.y - bh / 2f),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                    if (isSelected) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(pos.x - bw / 2f - 3.5f, pos.y - bh / 2f - 3.5f),
                            size = Size(bw + 7f, bh + 7f),
                            cornerRadius = CornerRadius(12f, 12f),
                            style = Stroke(width = 3f)
                        )
                    }

                    val codeLayout = textMeasurer.measure(
                        text = node.code,
                        style = TextStyle(
                            color = Color.White,
                            fontSize = (9.5f * s).sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                    drawText(
                        textLayoutResult = codeLayout,
                        topLeft = Offset(pos.x - codeLayout.size.width / 2f, pos.y - bh / 2f + 4f)
                    )

                    val shortLabel = if (node.labelAr.length > 15) node.labelAr.take(14) + "…" else node.labelAr
                    val labelLayout = textMeasurer.measure(
                        text = shortLabel,
                        style = TextStyle(
                            color = Color(0xFFE2E8F0),
                            fontSize = (7.5f * s).sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    drawText(
                        textLayoutResult = labelLayout,
                        topLeft = Offset(pos.x - labelLayout.size.width / 2f, pos.y + 3f)
                    )
                }
            }

            IconButton(
                onClick = {
                    scale = 1f
                    pan = Offset.Zero
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
            ) {
                Icon(Icons.Filled.RestartAlt, contentDescription = "إعادة ضبط التكبير", tint = Color.White)
            }
        }
    }
}

private fun nodeTypeColor(type: WiringNodeType): Color = when (type) {
    WiringNodeType.MODULE -> Color(0xFF1D4ED8)
    WiringNodeType.SENSOR -> TechnicalTeal
    WiringNodeType.FUSE, WiringNodeType.RELAY -> StatusWarning
    WiringNodeType.GROUND -> Color(0xFF64748B)
    WiringNodeType.CAN_BUS -> AccentBlue
    WiringNodeType.DIAGNOSTIC_SOCKET -> StatusSuccess
    else -> Color(0xFF334155)
}

private fun parseHexSafe(hex: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        AccentBlue
    }
}
