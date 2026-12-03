package com.example.feature.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.BatchFaultRow
import com.example.core.model.DiagnosticAnalysisResult
import com.example.core.model.FaultStatus
import com.example.ui.ManAppViewModel
import com.example.ui.components.CodePill
import com.example.ui.components.ConfidenceBadge
import com.example.ui.components.SafetyWarningBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.SeverityBadge
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal

/**
 * Sections 16 & 17: Accounting-table style Batch Fault Entry + Offline ML Kit OCR Review +
 * Deterministic 12-Step Rule-Based Multi-Fault Analysis + WhatsApp / PDF / JSON Export.
 */
@Composable
fun BatchFaultEntryScreen(
    viewModel: ManAppViewModel
) {
    val context = LocalContext.current
    val rows by viewModel.batchRows.collectAsStateWithLifecycle()
    val analysis by viewModel.analysisResult.collectAsStateWithLifecycle()
    val ocrResult by viewModel.ocrReviewResult.collectAsStateWithLifecycle()
    val measurements by viewModel.recordedMeasurements.collectAsStateWithLifecycle()

    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var showSaveSessionDialog by remember { mutableStateOf(false) }
    var showMeasureDialog by remember { mutableStateOf(false) }
    var measureKey by remember { mutableStateOf("ضغط الوقود المنخفض / CAN Ω") }
    var measureValue by remember { mutableStateOf("") }

    // Zero-permission Android Photo Picker for Offline ML Kit OCR (Play Policy Compliant!)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.runOcrOnImage(uri)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("batch_fault_entry_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "جدول إدخال الأعطال الجماعي والتحليل",
                subtitle = "يدعم الأرقام العربية/الإنجليزية، حفظ الأصفار البادئة، كشف التكرار، وOCR محلي",
                icon = Icons.Filled.Analytics
            )
        }

        // Fast Action Toolbar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showPasteDialog = true },
                        modifier = Modifier.weight(1f).testTag("paste_bulk_codes_button")
                    ) {
                        Icon(Icons.Filled.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("لصق أكواد", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("ocr_scan_button")
                    ) {
                        Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("قراءة صورة OCR", maxLines = 1)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { viewModel.runMultiFaultAnalysis() },
                        modifier = Modifier.weight(1.3f).height(48.dp).testTag("analyze_faults_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal, contentColor = Color.White)
                    ) {
                        Icon(Icons.Filled.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تحليل الأعطال الآن", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { viewModel.addEmptyBatchRow() },
                        modifier = Modifier.height(48.dp).testTag("add_fault_row_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "سطر جديد")
                        Text("سطر")
                    }
                }
            }
        }

        item { BatchToolsSection(viewModel, rows) }

        // Accounting-table rows
        items(rows, key = { it.rowId }) { row ->
            BatchFaultRowCard(
                row = row,
                onUpdate = { mod, code, fmi, clearFmi, occ, status, notes ->
                    viewModel.updateBatchRow(row.rowId, mod, code, fmi, clearFmi, occ, status, notes)
                },
                onRemove = { viewModel.removeBatchRow(row.rowId) }
            )
        }

        // Share / Export / Save Bar
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مشاركة وتصدير التقرير وحفظ الجلسة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                val text = viewModel.repository.reportExporter.formatWhatsAppDetailedReport(
                                    truckLabel = viewModel.getSelectedTruck()?.plateNumber ?: "MAN",
                                    rows = rows.filter { it.rawCode.isNotBlank() },
                                    analysis = analysis
                                )
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("MAN Report", text))
                                Toast.makeText(context, "تم نسخ التقرير بصيغة مناسبة لواتساب", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f).testTag("copy_whatsapp_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("واتساب", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.exportPdfReport { file ->
                                    context.startActivity(
                                        viewModel.repository.reportExporter.buildShareFileIntent(file, "application/pdf", "مشاركة تقرير PDF")
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("export_pdf_button")
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PDF", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.exportJsonReport { file ->
                                    context.startActivity(
                                        viewModel.repository.reportExporter.buildShareFileIntent(file, "application/json", "تصدير جلسة JSON")
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("export_json_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("JSON", maxLines = 1)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { showSaveSessionDialog = true },
                            modifier = Modifier.weight(1f).testTag("save_session_button")
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("حفظ الجلسة في سجل الشاحنة")
                        }
                        TextButton(onClick = { viewModel.clearBatchTable() }) {
                            Text("تصفير")
                        }
                    }
                }
            }
        }

        // Deterministic Rule-Based Analysis Output (Section 17)
        analysis?.let { result ->
            item {
                AnalysisResultSection(
                    result = result,
                    recordedMeasurements = measurements,
                    onAddMeasurementClick = { showMeasureDialog = true }
                )
            }
        }
    }

    // Bulk Paste Dialog
    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text("لصق عدة أكواد دفعة واحدة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "الصق النص من Launch أو MAN-cats أو واتساب (مثال: EDC 03776-01, EDC 00094 FMI 1, FFR 03063-09، يدعم الأرقام العربية ٠٣٧٧٦):",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        modifier = Modifier.fillMaxWidth().height(150.dp).testTag("bulk_paste_textfield"),
                        placeholder = { Text("EDC 03776-01\nEDC 03779-10\nEDC 00094-01\nFFR 03063-09") }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.pasteBulkFaultText(pasteText)
                    pasteText = ""
                    showPasteDialog = false
                }) { Text("استخراج الأكواد") }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) { Text("إلغاء") }
            }
        )
    }

    // Manual OCR Review Dialog (Section 16 — mandatory technician review before approval!)
    ocrResult?.let { ocr ->
        val selectedIndices = remember(ocr) {
            mutableStateListOf<Boolean>().apply { addAll(List(ocr.candidateRows.size) { true }) }
        }
        AlertDialog(
            onDismissRequest = { viewModel.dismissOcrReview() },
            title = { Text("مراجعة نتائج OCR يدوياً قبل الاعتماد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "النص المقروء محلياً (${ocr.candidateRows.size} كود مكتشف) — راجع كل كود قبل إضافته:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (ocr.candidateRows.isEmpty()) {
                        Text(ocr.rawRecognizedText.ifBlank { "لم يتم العثور على أكواد." }, style = MaterialTheme.typography.bodySmall)
                    } else {
                        ocr.candidateRows.forEachIndexed { idx, row ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = selectedIndices.getOrElse(idx) { true },
                                    onCheckedChange = { checked -> if (idx < selectedIndices.size) selectedIndices[idx] = checked }
                                )
                                Column {
                                    Text("[${row.moduleCode}] ${row.rawCode}${row.fmi?.let { "-FMI $it" } ?: ""}", fontWeight = FontWeight.Bold)
                                    Text(row.autoDescriptionAr, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val approved = ocr.candidateRows.filterIndexed { idx, _ -> selectedIndices.getOrElse(idx) { false } }
                    viewModel.approveOcrCandidates(approved)
                }) { Text("اعتماد المحدد") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissOcrReview() }) { Text("إلغاء") }
            }
        )
    }

    // Record Measurement to Re-rank Hypotheses (Step 9-10 of Section 17)
    if (showMeasureDialog) {
        AlertDialog(
            onDismissRequest = { showMeasureDialog = false },
            title = { Text("إدخال قياس ميداني لإعادة ترتيب الاحتمالات") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = measureKey,
                        onValueChange = { measureKey = it },
                        label = { Text("اسم الفحص (مثال: مقاومة T-CAN / ضغط التغذية)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = measureValue,
                        onValueChange = { measureValue = it },
                        label = { Text("القيمة المقاسة (مثال: 120 ohm أو تسريب راجع)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (measureValue.isNotBlank()) {
                        viewModel.recordMeasurementAndReanalyze(measureKey, measureValue)
                        measureValue = ""
                    }
                    showMeasureDialog = false
                }) { Text("إدخال وإعادة التحليل") }
            },
            dismissButton = { TextButton(onClick = { showMeasureDialog = false }) { Text("إلغاء") } }
        )
    }

    // Save Session Dialog
    if (showSaveSessionDialog) {
        var symptoms by remember { mutableStateOf("") }
        var replaced by remember { mutableStateOf("") }
        var outcome by remember { mutableStateOf("تم التشخيص والإصلاح") }
        var cost by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveSessionDialog = false },
            title = { Text("حفظ جلسة التشخيص في سجل الشاحنة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = symptoms, onValueChange = { symptoms = it }, label = { Text("الأعراض الملحوظة") })
                    OutlinedTextField(value = replaced, onValueChange = { replaced = it }, label = { Text("القطع المستبدلة (مفصولة بفاصلة)") })
                    OutlinedTextField(value = outcome, onValueChange = { outcome = it }, label = { Text("نتيجة الإصلاح") })
                    OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("التكلفة الاختيارية") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.commitActiveSessionToHistory(symptoms, replaced, outcome, cost.toDoubleOrNull())
                    showSaveSessionDialog = false
                }) { Text("حفظ نهائي") }
            },
            dismissButton = { TextButton(onClick = { showSaveSessionDialog = false }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun BatchFaultRowCard(
    row: BatchFaultRow,
    onUpdate: (String?, String?, Int?, Boolean, Int?, FaultStatus?, String?) -> Unit,
    onRemove: () -> Unit
) {
    val modules = listOf("EDC", "FFR", "PTM", "ZBR", "EBS", "ECAS", "TCU", "SCR")
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            when {
                row.isDuplicate -> StatusWarning
                row.isUnknown -> StatusCritical.copy(alpha = 0.6f)
                row.matchedFaultId != null -> TechnicalTeal.copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            }
        )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CodePill(text = "#${row.serial}", accent = AccentBlue)
                    if (row.isDuplicate) CodePill(text = "مكرر", accent = StatusWarning)
                    if (row.isUnknown) CodePill(text = "غير موجود بالقاعدة", accent = StatusCritical)
                    row.severity?.let { SeverityBadge(severity = it) }
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = "حذف السطر", tint = StatusCritical)
                }
            }

            // Module Quick Selector Chips
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                modules.take(5).forEach { mod ->
                    FilterChip(
                        selected = row.moduleCode.equals(mod, true),
                        onClick = { onUpdate(mod, null, null, false, null, null, null) },
                        label = { Text(mod, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            // Code + FMI + Occurrence Count
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = row.rawCode,
                    onValueChange = { onUpdate(null, it, null, false, null, null, null) },
                    label = { Text("الكود") },
                    singleLine = true,
                    modifier = Modifier.weight(1.5f).testTag("fault_code_input_${row.serial}")
                )
                OutlinedTextField(
                    value = row.fmi?.toString().orEmpty(),
                    onValueChange = { txt ->
                        if (txt.isBlank()) onUpdate(null, null, null, true, null, null, null)
                        else txt.toIntOrNull()?.let { onUpdate(null, null, it, false, null, null, null) }
                    },
                    label = { Text("FMI") },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
                OutlinedTextField(
                    value = row.occurrenceCount.toString(),
                    onValueChange = { txt -> txt.toIntOrNull()?.let { onUpdate(null, null, null, false, it.coerceAtLeast(1), null, null) } },
                    label = { Text("تكرار") },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
            }

            // Status Active / Stored
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(FaultStatus.ACTIVE, FaultStatus.STORED, FaultStatus.INTERMITTENT).forEach { st ->
                    FilterChip(
                        selected = row.status == st,
                        onClick = { onUpdate(null, null, null, false, null, st, null) },
                        label = { Text(st.labelAr(), style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            if (row.autoDescriptionAr.isNotBlank()) {
                Text(
                    text = row.autoDescriptionAr,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (row.isUnknown) StatusWarning else MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Medium
                )
            }

            OutlinedTextField(
                value = row.notes,
                onValueChange = { onUpdate(null, null, null, false, null, null, it) },
                label = { Text("ملاحظات الفني") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AnalysisResultSection(
    result: DiagnosticAnalysisResult,
    recordedMeasurements: Map<String, String>,
    onAddMeasurementClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("analysis_results_section")) {
        SectionHeader(
            title = "نتائج محرك التحليل المنطقي (Rule-Based Offline)",
            subtitle = "${result.matchedKnownCodesCount}/${result.totalCodesAnalyzed} كود مطابق | زمن التحليل: ${result.executionTimeMs} مللي ثانية"
        )

        result.safetyAdvisoriesAr.forEach { adv ->
            SafetyWarningBanner(text = adv, isCritical = true)
        }

        // Hypotheses Ranked by Evidence Confidence (No fake %)
        result.hypotheses.forEachIndexed { idx, hyp ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, TechnicalTeal.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ConfidenceBadge(confidence = hyp.confidence)
                        SeverityBadge(severity = hyp.severity)
                    }
                    Text("${idx + 1}. ${hyp.titleAr}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(hyp.rootCauseExplanationAr, style = MaterialTheme.typography.bodyMedium)

                    if (hyp.primaryCodes.isNotEmpty()) {
                        Text(
                            "الأكواد الأولية: ${hyp.primaryCodes.joinToString(", ")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TechnicalTeal
                        )
                    }
                    if (hyp.secondaryCodes.isNotEmpty()) {
                        Text(
                            "أكواد تابعة محتملة: ${hyp.secondaryCodes.joinToString(", ")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = StatusWarning
                        )
                    }
                    hyp.verifiedSharedCircuitId?.let { cid ->
                        Surface(
                            color = StatusSuccess.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                "✓ تم إثبات اشتراك الدائرة ($cid) من المخطط الموثق",
                                modifier = Modifier.padding(8.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = StatusSuccess
                            )
                        }
                    }

                    Text("الفحوصات الأقل تكلفة أولاً:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    hyp.lowCostChecksFirstAr.forEach { step ->
                        Text("• $step", style = MaterialTheme.typography.bodySmall)
                    }

                    Text("تفسير الاستنتاج (Reasoning Trace):", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    hyp.reasoningTraceAr.forEach { tr ->
                        Text("— $tr", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Request Missing Measurements & Dynamic Re-ranking
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("القياسات المطلوبة لتحسين الدقة وإعادة الترتيب", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                result.missingMeasurementsToRequestAr.forEach { m ->
                    Text("• $m", style = MaterialTheme.typography.bodySmall)
                }
                if (recordedMeasurements.isNotEmpty()) {
                    Text("القياسات المدخلة حالياً:", style = MaterialTheme.typography.labelMedium, color = TechnicalTeal)
                    recordedMeasurements.forEach { (k, v) ->
                        Text("✓ $k: $v", style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedButton(
                    onClick = onAddMeasurementClick,
                    modifier = Modifier.fillMaxWidth().testTag("enter_measurement_button")
                ) {
                    Text("إدخال نتيجة قياس ميداني وإعادة ترتيب الاحتمالات")
                }
            }
        }

        // Case-Based Reasoning (CBR) Similar Workshop Cases
        if (result.similarWorkshopCases.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.6f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("حالات إصلاح سابقة مشابهة من خبرات الورشة (CBR — دون ذكاء اصطناعي)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = AccentBlue)
                    result.similarWorkshopCases.forEach { c ->
                        Text("• ${c.title} (${c.truckFamily} ${c.engineCode})", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text("  السبب: ${c.rootCauseFound} | الإصلاح: ${c.repairApplied}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
