package com.example.feature.diagnostics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.DiagnosticBranch
import com.example.core.model.DiagnosticInputType
import com.example.core.model.DiagnosticTree
import com.example.core.model.MeasurementLogRecord
import com.example.ui.ManAppViewModel
import com.example.ui.components.SafetyWarningBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.VerificationBadge
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal

/**
 * Section 18: Interactive Guided Diagnosis Decision Tree with Compose Canvas Flowchart,
 * numeric/boolean/Launch inputs, automatic threshold routing, and save/resume progress.
 */
@Composable
fun GuidedDiagnosisScreen(
    viewModel: ManAppViewModel,
    initialTreeId: String? = null
) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    val trees = kb.diagnosticTrees
    var selectedTreeId by remember(trees, initialTreeId) {
        mutableStateOf(initialTreeId ?: trees.firstOrNull()?.treeId ?: "")
    }
    val activeTree: DiagnosticTree? = trees.firstOrNull { it.treeId == selectedTreeId } ?: trees.firstOrNull()

    var currentNodeId by remember(activeTree?.treeId) { mutableStateOf(activeTree?.rootNodeId ?: "") }
    val visitedNodes = remember(activeTree?.treeId) {
        mutableStateListOf<String>().apply { activeTree?.rootNodeId?.let { add(it) } }
    }
    val stepLogs = remember(activeTree?.treeId) { mutableStateListOf<MeasurementLogRecord>() }
    var finalConclusion by remember(activeTree?.treeId) { mutableStateOf<String?>(null) }

    var numericInput by remember(currentNodeId) { mutableStateOf("") }
    var launchReading by remember(currentNodeId) { mutableStateOf("") }
    var stepNote by remember(currentNodeId) { mutableStateOf("") }

    val activeNode = activeTree?.nodes?.firstOrNull { it.nodeId == currentNodeId }

    fun applyBranch(branch: DiagnosticBranch, enteredValue: String) {
        activeNode?.let { node ->
            stepLogs.add(
                MeasurementLogRecord(
                    stepTitle = node.titleAr,
                    measuredValue = enteredValue.ifBlank { branch.labelAr },
                    unit = node.unit.orEmpty(),
                    resultStatus = branch.labelAr,
                    note = listOfNotNull(
                        stepNote.takeIf { it.isNotBlank() },
                        launchReading.takeIf { it.isNotBlank() }?.let { "Launch: $it" }
                    ).joinToString(" | ")
                )
            )
        }
        if (branch.nextNodeId != null) {
            currentNodeId = branch.nextNodeId
            if (branch.nextNodeId !in visitedNodes) visitedNodes.add(branch.nextNodeId)
            finalConclusion = null
        } else {
            finalConclusion = branch.conclusionAr ?: branch.conditionSummaryAr
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("guided_diagnosis_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "التشخيص التفاعلي خطوة بخطوة (Decision Tree)",
                subtitle = "أدخل قيم الأفوميتر أو جهاز Launch وسيتفرع المسار تلقائياً حسب المواصفات الموثقة",
                icon = Icons.Filled.AccountTree
            )
        }

        // Select Tree Chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(trees, key = { it.treeId }) { tree ->
                    FilterChip(
                        selected = tree.treeId == activeTree?.treeId,
                        onClick = { selectedTreeId = tree.treeId },
                        label = { Text(tree.titleAr.substringAfter(": "), maxLines = 1) }
                    )
                }
            }
        }

        if (activeTree != null) {
            // Interactive Flowchart Canvas
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("مخطط تدفق الخطوات (Flowchart)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            VerificationBadge(status = activeTree.verificationStatus)
                        }
                        FlowchartProgressCanvas(
                            tree = activeTree,
                            visitedNodeIds = visitedNodes.toSet(),
                            currentNodeId = currentNodeId,
                            isFinished = finalConclusion != null
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("● مكتمل", color = StatusSuccess, style = MaterialTheme.typography.labelSmall)
                            Text("● الخطوة الحالية", color = AccentBlue, style = MaterialTheme.typography.labelSmall)
                            Text("● فرع متاح", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Current Active Step Card
            if (activeNode != null && finalConclusion == null) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.5.dp, TechnicalTeal)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(activeNode.titleAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(activeNode.instructionAr, style = MaterialTheme.typography.bodyMedium)

                            activeNode.expectedRangeAr?.let { range ->
                                Surface(
                                    color = TechnicalTeal.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "المجال المتوقع الموثق: $range",
                                        modifier = Modifier.padding(8.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TechnicalTeal,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            activeNode.safetyWarningAr?.let { warn ->
                                SafetyWarningBanner(text = warn, isCritical = true)
                            }

                            if (activeNode.inputType == DiagnosticInputType.NUMERIC_VALUE) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = numericInput,
                                        onValueChange = { numericInput = it },
                                        label = { Text("القيمة المقاسة (${activeNode.unit.orEmpty()})") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("guided_numeric_input")
                                    )
                                    Button(
                                        onClick = {
                                            val v = numericInput.replace(',', '.').toDoubleOrNull()
                                            if (v != null) {
                                                val matchedBranch = activeNode.branches.firstOrNull { br ->
                                                    val minOk = br.minThreshold == null || v >= br.minThreshold
                                                    val maxOk = br.maxThreshold == null || v <= br.maxThreshold
                                                    (br.minThreshold != null || br.maxThreshold != null) && minOk && maxOk
                                                } ?: activeNode.branches.lastOrNull()
                                                matchedBranch?.let { applyBranch(it, "$numericInput ${activeNode.unit.orEmpty()}") }
                                            }
                                        },
                                        modifier = Modifier.height(54.dp).testTag("guided_auto_evaluate_btn")
                                    ) {
                                        Text("تقييم تلقائي")
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = launchReading,
                                onValueChange = { launchReading = it },
                                label = { Text("قراءة جهاز Launch / MAN-cats (اختياري)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            OutlinedTextField(
                                value = stepNote,
                                onValueChange = { stepNote = it },
                                label = { Text("ملاحظة الفني في هذه الخطوة") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text("أو اختر نتيجة الفحص مباشرة:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            activeNode.branches.forEach { branch ->
                                Button(
                                    onClick = { applyBranch(branch, numericInput) },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    )
                                ) {
                                    Text(branch.labelAr)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    stepLogs.add(MeasurementLogRecord(activeNode.titleAr, "لم يتم الفحص", "", "مؤجل", stepNote))
                                    viewModel.saveGuidedSessionProgress(
                                        treeId = activeTree.treeId,
                                        treeTitle = activeTree.titleAr,
                                        currentNodeId = currentNodeId,
                                        visitedNodeIds = visitedNodes.toList(),
                                        measurements = stepLogs.toList(),
                                        conclusion = null
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("حفظ المرحلة لاستئنافها لاحقاً (لم يتم الفحص بعد)")
                            }
                        }
                    }
                }
            }

            // Final Conclusion Card
            finalConclusion?.let { conclusion ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("guided_conclusion_card"),
                        colors = CardDefaults.cardColors(containerColor = StatusSuccess.copy(alpha = 0.14f)),
                        border = BorderStroke(1.5.dp, StatusSuccess)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("خلاصة التشخيص التفاعلي", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = StatusSuccess)
                            Text(conclusion, style = MaterialTheme.typography.bodyLarge)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        viewModel.saveGuidedSessionProgress(
                                            treeId = activeTree.treeId,
                                            treeTitle = activeTree.titleAr,
                                            currentNodeId = currentNodeId,
                                            visitedNodeIds = visitedNodes.toList(),
                                            measurements = stepLogs.toList(),
                                            conclusion = conclusion
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Save, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("حفظ النتيجة بالسجل")
                                }
                                OutlinedButton(
                                    onClick = {
                                        currentNodeId = activeTree.rootNodeId
                                        visitedNodes.clear()
                                        visitedNodes.add(activeTree.rootNodeId)
                                        stepLogs.clear()
                                        finalConclusion = null
                                    }
                                ) {
                                    Icon(Icons.Filled.RestartAlt, contentDescription = null)
                                    Text("إعادة")
                                }
                            }
                        }
                    }
                }
            }

            // Recorded Steps History
            if (stepLogs.isNotEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("سجل الخطوات والقياسات المسجلة (${stepLogs.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            stepLogs.forEachIndexed { i, log ->
                                Text("${i + 1}. ${log.stepTitle} ← ${log.measuredValue} (${log.resultStatus})", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowchartProgressCanvas(
    tree: DiagnosticTree,
    visitedNodeIds: Set<String>,
    currentNodeId: String,
    isFinished: Boolean
) {
    val nodes = tree.nodes
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
    ) {
        if (nodes.isEmpty()) return@Canvas
        val count = nodes.size
        val stepX = size.width / (count + 1)
        val centerY = size.height / 2f
        val boxW = (stepX * 0.72f).coerceIn(48f, 110f)
        val boxH = 44f

        // Connecting lines
        for (i in 0 until count - 1) {
            val x1 = stepX * (i + 1) + boxW / 2f
            val x2 = stepX * (i + 2) - boxW / 2f
            drawLine(
                color = Color(0xFF475569),
                start = Offset(x1, centerY),
                end = Offset(x2, centerY),
                strokeWidth = 4f
            )
        }

        // Node boxes
        nodes.forEachIndexed { idx, node ->
            val cx = stepX * (idx + 1)
            val isVisited = node.nodeId in visitedNodeIds
            val isCurrent = node.nodeId == currentNodeId && !isFinished
            val fill = when {
                isCurrent -> AccentBlue.copy(alpha = 0.28f)
                isVisited -> StatusSuccess.copy(alpha = 0.25f)
                else -> Color(0xFF334155).copy(alpha = 0.25f)
            }
            val border = when {
                isCurrent -> AccentBlue
                isVisited -> StatusSuccess
                else -> StatusWarning.copy(alpha = 0.5f)
            }
            drawRoundRect(
                color = fill,
                topLeft = Offset(cx - boxW / 2f, centerY - boxH / 2f),
                size = Size(boxW, boxH),
                cornerRadius = CornerRadius(12f, 12f)
            )
            drawRoundRect(
                color = border,
                topLeft = Offset(cx - boxW / 2f, centerY - boxH / 2f),
                size = Size(boxW, boxH),
                cornerRadius = CornerRadius(12f, 12f),
                style = Stroke(width = if (isCurrent) 4f else 2f)
            )
            drawCircle(
                color = border,
                radius = 7f,
                center = Offset(cx, centerY)
            )
        }
    }
}
