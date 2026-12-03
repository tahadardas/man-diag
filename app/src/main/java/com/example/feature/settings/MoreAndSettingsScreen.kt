package com.example.feature.settings

import androidx.compose.foundation.verticalScroll
import com.example.core.backup.RestoreMode
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.TechnicalDocumentRecord
import com.example.ui.ManAppViewModel
import com.example.ui.components.CodePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KeyValueRow
import com.example.ui.components.SafetyWarningBanner
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal
import java.io.File

/**
 * Sections 20, 23, 24, 29, 30 & 31: Technical Documents + Native PdfRenderer Viewer,
 * Knowledge Pack Manager (SAF .json/.zip/.pdf/.csv/.dbc), Live Data Coverage Audit,
 * Offline Backup/Restore, Workshop Settings (Dark/Light, RTL/LTR, Font Scale),
 * and Read-Only Future Extension Architecture Info.
 */
@Composable
fun MoreAndSettingsScreen(viewModel: ManAppViewModel) {
    val context = LocalContext.current
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val documents by viewModel.technicalDocuments.collectAsStateWithLifecycle()
    val packs by viewModel.installedPacks.collectAsStateWithLifecycle()
    val validation by viewModel.validationReport.collectAsStateWithLifecycle()
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()

    var technicianInput by remember(prefs.technicianName) { mutableStateOf(prefs.technicianName) }
    var activePdfDoc by remember { mutableStateOf<TechnicalDocumentRecord?>(null) }

    val importPackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var name = "imported_file"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    name = cursor.getString(idx) ?: name
                }
            }
            viewModel.importKnowledgeFile(uri, name)
        }
    }

    RestorePreviewDialog(viewModel)

    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.previewRestore(uri)
        }
    }

    activePdfDoc?.let { doc ->
        OfflinePdfViewerDialog(doc = doc, onDismiss = { activePdfDoc = null })
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("more_settings_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Settings Card
        item {
            SectionHeader(
                title = "إعدادات التطبيق وبيئة الورشة",
                subtitle = "يعمل 100% دون إنترنت — تحكم بالمظهر الليلي، اللغة، وحجم الخط.",
                icon = Icons.Filled.Settings
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("الوضع الداكن للورشة (Dark Workshop Mode)", fontWeight = FontWeight.Bold)
                            Text("تباين عالٍ ومريح للعين تحت إضاءة الورشة", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.isDarkTheme,
                            onCheckedChange = { viewModel.setDarkTheme(it) },
                            modifier = Modifier.testTag("switch_dark_theme")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("واجهة عربية (RTL)", fontWeight = FontWeight.Bold)
                            Text("أطفئه للتبديل إلى اتجاه LTR الإنجليزي", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = prefs.isArabicRtl,
                            onCheckedChange = { viewModel.setArabicRtl(it) },
                            modifier = Modifier.testTag("switch_rtl")
                        )
                    }

                    Column {
                        Text("مقياس الخط: ${(prefs.fontScaleMultiplier * 100).toInt()}%", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = prefs.fontScaleMultiplier,
                            onValueChange = { viewModel.setFontScale(it) },
                            valueRange = 0.9f..1.25f,
                            steps = 6,
                            modifier = Modifier.testTag("slider_font_scale")
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = technicianInput,
                            onValueChange = { technicianInput = it },
                            label = { Text("اسم الفني الافتراضي للتقارير") },
                            modifier = Modifier.weight(1f).testTag("technician_name_input"),
                            singleLine = true
                        )
                        Button(
                            onClick = { viewModel.setTechnicianName(technicianInput.trim()) },
                            colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal)
                        ) { Text("حفظ") }
                    }
                }
            }
        }

        // 2. Knowledge Pack Manager
        item {
            SectionHeader(
                title = "إدارة حزم المعرفة والمستندات (Offline SAF)",
                subtitle = "استيراد ملفات .json / .zip / .pdf / .csv / .dbc مع فحص Zip Slip و SHA-256 دون مسح بيانات الورشة.",
                icon = Icons.Filled.Inventory2
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, TechnicalTeal.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("الحزمة المدمجة الحالية:", fontWeight = FontWeight.Bold)
                        CodePill("${kb.manifest.packId} v${kb.manifest.version}", TechnicalTeal)
                    }
                    Text(kb.manifest.titleAr, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = {
                            importPackLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth().testTag("import_knowledge_pack_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal)
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("استيراد حزمة معرفة أو ملف فني (JSON/ZIP/PDF/CSV/DBC)")
                    }
                    if (packs.isNotEmpty()) {
                        Text("الحزم المثبتة محلياً (${packs.size}):", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        packs.forEach { p ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${p.titleAr} (v${p.version})", style = MaterialTheme.typography.bodySmall)
                                CodePill(if (p.isActive) "نشطة" else "مؤرشفة", if (p.isActive) StatusSuccess else AccentBlue)
                            }
                        }
                    }
                }
            }
        }

        // 3. Technical Documents & Native PDF Viewer
        item {
            SectionHeader(
                title = "المستندات والكتالوجات الفنية (${documents.size})",
                subtitle = "فتح ملفات PDF المستوردة محلياً باستخدام Android PdfRenderer دون الحاجة لتطبيقات خارجية.",
                icon = Icons.Filled.Description
            )
        }
        if (documents.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد مستندات PDF مستوردة بعد",
                    subtitle = "استخدم زر «استيراد حزمة معرفة أو ملف فني» أعلاه لإضافة مخططات أو كتالوجات MAN بصيغة PDF.",
                    icon = Icons.Filled.PictureAsPdf
                )
            }
        } else {
            items(documents, key = { it.id }) { doc ->
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("doc_card_${doc.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                CodePill(doc.documentType, AccentBlue)
                                Text(doc.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            }
                            Text("SHA-256: ${doc.sha256.take(16)}...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row {
                            if (doc.documentType.equals("PDF", ignoreCase = true)) {
                                OutlinedButton(onClick = { activePdfDoc = doc }) { Text("عرض") }
                            }
                            IconButton(onClick = { viewModel.deleteDocument(doc.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "حذف المستند", tint = StatusCritical)
                            }
                        }
                    }
                }
            }
        }

        // 4. Backup & Restore
        item {
            SectionHeader(
                title = "النسخ الاحتياطي والاستعادة المحلية",
                subtitle = "تصدير واستعادة ملفات الشاحنات وجلسات التشخيص وخبرات الورشة بملف JSON آمن.",
                icon = Icons.Filled.Backup
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            viewModel.createBackupFile { file ->
                                val intent = viewModel.repository.reportExporter.buildShareFileIntent(
                                    file,
                                    "application/zip",
                                    "مشاركة النسخة الاحتياطية لـ MAN Diagnostic Pro"
                                )
                                context.startActivity(intent)
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("export_backup_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal)
                    ) {
                        Icon(Icons.Filled.Backup, null)
                        Spacer(Modifier.width(6.dp))
                        Text("تصدير نسخة")
                    }
                    OutlinedButton(
                        onClick = { restoreBackupLauncher.launch(arrayOf("application/zip", "application/json", "*/*")) },
                        modifier = Modifier.weight(1f).testTag("restore_backup_btn")
                    ) {
                        Icon(Icons.Filled.Restore, null)
                        Spacer(Modifier.width(6.dp))
                        Text("استعادة نسخة")
                    }
                }
            }
        }

        // 5. Live Data Coverage & Verification Audit
        item {
            SectionHeader(
                title = "تقرير التغطية وجودة البيانات (الشفافية الفنية)",
                subtitle = "يُحدّث تلقائياً من KnowledgeBaseValidator للتحقق من سلامة الروابط والمصادر.",
                icon = Icons.Filled.VerifiedUser
            )
            val cov = validation?.coverage
            Card(
                modifier = Modifier.fillMaxWidth().testTag("coverage_audit_card"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (cov != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CodePill(
                                if (validation?.isValid == true) "سلامة البيانات: سليم" else "تنبيهات تحقق",
                                if (validation?.isValid == true) StatusSuccess else StatusWarning
                            )
                            CodePill("أطراف موثقة: ${cov.verifiedPinsCount}", TechnicalTeal)
                            CodePill("أطراف غير موثقة: ${cov.unverifiedOrMissingPinsCount}", StatusWarning)
                        }
                        KeyValueRow("الشاحنات / المحركات / العقول", "${cov.trucksCount} شاحنة • ${cov.enginesCount} محرك • ${cov.controlUnitsCount} وحدة تحكم")
                        KeyValueRow("الحساسات / الأكواد / القواعد", "${cov.sensorsCount} حساس • ${cov.faultCodesCount} كود عطل • ${cov.diagnosticRulesCount} قاعدة تحليل")
                        KeyValueRow("الأعراض / الأشجار / المخططات", "${cov.symptomsCount} عرض • ${cov.diagnosticTreesCount} شجرة تفاعلية • ${cov.diagramsCount} مخططات")
                        KeyValueRow("إجراءات فحص ECU / سجلات متعارضة", "${cov.testProceduresCount} إجراء فحص • ${cov.conflictingRecordsCount} تعارض")
                    }
                    SafetyWarningBanner(
                        text = "التزام الأمانة الفنية: لا يختلق التطبيق أرقام أطراف أو ألوان أسلاك أو قيم قياس غير موثقة. المخططات التفصيلية الكاملة لبوابة MAN Service Portal المدفوعة تُستكمل عبر استيراد حزم المعرفة الرسمية.",
                        isCritical = false
                    )
                }
            }
        }

        // 6. Future Extension Architecture Card (Sections 30 & 31 Read-Only)
        item {
            SectionHeader(
                title = "البنية المعمارية والقابلية للتوسع المستقبلي",
                subtitle = "طبقات Pure Kotlin جاهزة للتوسع دون إنترنت أو سحابة حالياً.",
                icon = Icons.Filled.Architecture
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    KeyValueRow("محرك التشخيص الحالي", "RuleBasedDiagnosticProvider (100% محلي، 12 خطوة، بلا إنترنت، مع CBR لخبرات الورشة)")
                    KeyValueRow("واجهة التوسع الذكي المستقبلية", "DiagnosticProvider Interface — معزولة وجاهزة في core/ai دون أي استدعاء سحابي")
                    KeyValueRow("واجهة الاتصال بالمركبة المستقبلية", "VehicleTransport / J1939CanFrameParser — جاهزة لتكامل RP1210 / J2534 / Bluetooth VCI مستقبلاً")
                }
            }
        }
    }
}

@Composable
private fun OfflinePdfViewerDialog(
    doc: TechnicalDocumentRecord,
    onDismiss: () -> Unit
) {
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(0) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(doc.localPath, pageIndex) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            val file = File(doc.localPath)
            if (!file.exists()) {
                errorMsg = "ملف PDF غير موجود في التخزين المحلي."
            } else {
                pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(pfd)
                pageCount = renderer.pageCount
                val safeIndex = pageIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                renderer.openPage(safeIndex).use { page ->
                    val bmp = Bitmap.createBitmap(
                        (page.width * 1.5f).toInt().coerceAtLeast(200),
                        (page.height * 1.5f).toInt().coerceAtLeast(200),
                        Bitmap.Config.ARGB_8888
                    )
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    renderedBitmap = bmp
                }
            }
        } catch (ex: Exception) {
            errorMsg = "تعذر فتح ملف PDF: ${ex.localizedMessage}"
        }
        onDispose {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(doc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "إغلاق") }
                }
                if (errorMsg != null) {
                    SafetyWarningBanner(errorMsg!!, isCritical = true)
                } else {
                    renderedBitmap?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "صفحة PDF ${pageIndex + 1}",
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { if (pageIndex > 0) pageIndex-- },
                            enabled = pageIndex > 0
                        ) { Text("الصفحة السابقة") }
                        Text("صفحة ${pageIndex + 1} من $pageCount", fontWeight = FontWeight.Bold)
                        OutlinedButton(
                            onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                            enabled = pageIndex < pageCount - 1
                        ) { Text("الصفحة التالية") }
                    }
                }
            }
        }
    }
}

@Composable
private fun RestorePreviewDialog(viewModel: ManAppViewModel) {
    val pending by viewModel.pendingRestore.collectAsStateWithLifecycle()
    val prepared = pending ?: return
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { viewModel.cancelRestore() },
        title = { Text("معاينة الاستعادة") },
        text = {
            Column(
                modifier = androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())
            ) {
                Text(prepared.preview.summaryAr())
                prepared.preview.conflicts.take(10).forEach { Text("تعارض ${it.entityType}: ${it.label}") }
                prepared.content.archive.trucks.forEach { truck ->
                    androidx.compose.material3.TextButton(
                        onClick = { viewModel.confirmRestore(RestoreMode.SELECTED_TRUCK, truck.id) }
                    ) { Text("استعادة الشاحنة ${truck.plateNumber} فقط") }
                }
                androidx.compose.material3.TextButton(onClick = { viewModel.confirmRestore(RestoreMode.REPLACE) }) {
                    Text("استبدال كل البيانات الحالية", color = androidx.compose.material3.MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { viewModel.confirmRestore(RestoreMode.MERGE) }) { Text("دمج") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { viewModel.cancelRestore() }) { Text("إلغاء") }
        }
    )
}
