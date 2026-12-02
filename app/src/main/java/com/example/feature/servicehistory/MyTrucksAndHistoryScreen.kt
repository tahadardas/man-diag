package com.example.feature.servicehistory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.DiagnosticSessionRecord
import com.example.core.model.VerificationStatus
import com.example.core.model.WorkshopKnowledgeEntry
import com.example.core.model.WorkshopNoteCategory
import com.example.core.model.WorkshopTruckRecord
import com.example.ui.ManAppViewModel
import com.example.ui.components.CodePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.VerificationBadge
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private enum class WorkshopTab(val labelAr: String) {
    TRUCKS("شاحنات الورشة"),
    SESSIONS("سجل التشخيص"),
    WORKSHOP_KB("خبرات الورشة")
}

/**
 * Sections 21 & 22: Workshop Truck Records CRUD + Diagnostic Session History (with Before/After)
 * + Isolated Workshop Knowledge Base (feeding offline Case-Based Reasoning).
 */
@Composable
fun MyTrucksAndHistoryScreen(viewModel: ManAppViewModel) {
    val trucks by viewModel.workshopTrucks.collectAsStateWithLifecycle()
    val sessions by viewModel.diagnosticSessions.collectAsStateWithLifecycle()
    val notes by viewModel.workshopNotes.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()

    var activeTab by remember { mutableStateOf(WorkshopTab.TRUCKS) }
    var showAddTruckDialog by remember { mutableStateOf(false) }
    var showAddNoteDialog by remember { mutableStateOf(false) }
    var searchHistory by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().testTag("my_trucks_screen")) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WorkshopTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.labelAr, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.weight(1f).testTag("workshop_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (activeTab) {
            WorkshopTab.TRUCKS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionHeader(
                                title = "ملفات شاحنات الورشة (${trucks.size})",
                                subtitle = "اضغط على أي شاحنة لتحديدها كشاحنة نشطة للتشخيص.",
                                icon = Icons.Filled.LocalShipping,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { showAddTruckDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal),
                                modifier = Modifier.testTag("add_truck_btn")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("إضافة")
                            }
                        }
                    }

                    if (trucks.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "لا توجد شاحنات مسجلة بعد",
                                subtitle = "أضف شاحنات الورشة برقم الشاصي VIN والمحرك والعقل لربط جلسات الفحص بها تلقائياً.",
                                icon = Icons.Filled.LocalShipping
                            )
                        }
                    } else {
                        items(trucks, key = { it.id }) { truck ->
                            val isSelected = truck.id == prefs.selectedTruckRecordId
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.setSelectedTruckId(truck.id) }
                                    .testTag("truck_record_${truck.id}"),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) TechnicalTeal else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                )
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (isSelected) Icon(Icons.Filled.CheckCircle, "نشطة", tint = TechnicalTeal)
                                            Text(truck.truckModelName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        }
                                        IconButton(onClick = { viewModel.deleteTruckRecord(truck.id) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "حذف الشاحنة", tint = StatusCritical)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        CodePill("لوحة: ${truck.plateNumber}", AccentBlue)
                                        CodePill(truck.engineCode, TechnicalTeal)
                                        CodePill(truck.emissionStandard, StatusWarning)
                                    }
                                    Text("VIN: ${truck.vin} | العقل: ${truck.ecuPartNumber}", style = MaterialTheme.typography.bodySmall)
                                    Text("العداد: ${truck.odometerKm} كم • ساعات التشغيل: ${truck.operatingHours} س • الجير: ${truck.gearboxType}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (truck.notes.isNotBlank()) Text("ملاحظات: ${truck.notes}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            WorkshopTab.SESSIONS -> {
                val filteredSessions = remember(sessions, searchHistory) {
                    sessions.filter { s ->
                        searchHistory.isBlank() ||
                            s.truckLabel.contains(searchHistory, ignoreCase = true) ||
                            s.symptomsText.contains(searchHistory, ignoreCase = true) ||
                            s.faultsBefore.any { it.rawCode.contains(searchHistory, ignoreCase = true) }
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        SectionHeader(
                            title = "سجل جلسات التشخيص (${sessions.size})",
                            subtitle = "توثيق الأكواد قبل وبعد الإصلاح، القياسات المسجلة، والقطع المستبدلة.",
                            icon = Icons.Filled.History
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = searchHistory,
                            onValueChange = { searchHistory = it },
                            modifier = Modifier.fillMaxWidth().testTag("sessions_search_input"),
                            placeholder = { Text("ابحث باللوحة أو رقم العطل أو العرض...") },
                            singleLine = true
                        )
                    }
                    if (filteredSessions.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "لا توجد جلسات محفوظة",
                                subtitle = "أدخل أكواداً في تبويب «التشخيص» وسيتم حفظ الجلسة تلقائياً هنا.",
                                icon = Icons.Filled.History
                            )
                        }
                    } else {
                        items(filteredSessions, key = { it.id }) { session ->
                            SessionHistoryCard(session = session, onDelete = { viewModel.deleteSession(session.id) })
                        }
                    }
                }
            }

            WorkshopTab.WORKSHOP_KB -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SectionHeader(
                                title = "قاعدة خبرات الورشة (${notes.size})",
                                subtitle = "منفصلة تماماً عن البيانات الرسمية وتغذّي مطابقة الحالات المشابهة (CBR) دون إنترنت.",
                                icon = Icons.Filled.Lightbulb,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { showAddNoteDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal),
                                modifier = Modifier.testTag("add_workshop_note_btn")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("خبرة جديدة")
                            }
                        }
                    }
                    if (notes.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "لا توجد خبرات ميدانية مسجلة",
                                subtitle = "سجّل تجارب الإصلاح والقياسات الميدانية ليقترحها محرك التحليل تلقائياً عند تكرار نفس الأكواد.",
                                icon = Icons.Filled.Lightbulb
                            )
                        }
                    } else {
                        items(notes, key = { it.id }) { note ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.4f))
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            CodePill(note.category.labelAr(), AccentBlue)
                                            VerificationBadge(note.verificationStatus)
                                        }
                                        IconButton(onClick = { viewModel.deleteWorkshopNote(note.id) }) {
                                            Icon(Icons.Filled.Delete, "حذف الخبرة", tint = StatusCritical)
                                        }
                                    }
                                    Text(note.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("${note.truckFamily} • ${note.engineCode} • ${note.moduleCode}", style = MaterialTheme.typography.bodySmall, color = TechnicalTeal)
                                    if (note.faultCodes.isNotEmpty()) {
                                        Text("الأكواد: ${note.faultCodes.joinToString(" ، ")}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text("السبب الجذري المكتشف: ${note.rootCauseFound}", style = MaterialTheme.typography.bodyMedium)
                                    Text("الإصلاح المنفذ: ${note.repairApplied}", style = MaterialTheme.typography.bodySmall, color = StatusSuccess)
                                    if (note.fieldMeasurements.isNotBlank()) {
                                        Text("قياسات الورشة: ${note.fieldMeasurements}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddTruckDialog) {
        AddTruckDialog(
            onDismiss = { showAddTruckDialog = false },
            onSave = {
                viewModel.saveTruckRecord(it)
                showAddTruckDialog = false
            }
        )
    }

    if (showAddNoteDialog) {
        AddWorkshopNoteDialog(
            technicianDefault = viewModel.preferences.collectAsStateWithLifecycle().value.technicianName,
            onDismiss = { showAddNoteDialog = false },
            onSave = {
                viewModel.saveWorkshopNote(it)
                showAddNoteDialog = false
            }
        )
    }
}

@Composable
private fun SessionHistoryCard(session: DiagnosticSessionRecord, onDelete: () -> Unit) {
    val dateStr = remember(session.sessionDateMillis) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(session.sessionDateMillis))
    }
    Card(
        modifier = Modifier.fillMaxWidth().testTag("session_card_${session.id}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(session.truckLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("$dateStr • الفني: ${session.technicianName.ifBlank { "غير محدد" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CodePill(if (session.isDraft) "مسودة" else session.repairOutcome, if (session.isDraft) StatusWarning else StatusSuccess)
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = "حذف الجلسة", tint = StatusCritical)
                    }
                }
            }
            if (session.faultsBefore.isNotEmpty()) {
                Text(
                    "الأكواد قبل الإصلاح (${session.faultsBefore.size}): ${session.faultsBefore.joinToString(" ، ") { "${it.moduleCode} ${it.rawCode}" }}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (session.faultsAfter.isNotEmpty()) {
                Text(
                    "الأكواد بعد الإصلاح (${session.faultsAfter.size}): ${session.faultsAfter.joinToString(" ، ") { "${it.moduleCode} ${it.rawCode}" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusSuccess
                )
            }
            if (session.symptomsText.isNotBlank()) Text("الأعراض: ${session.symptomsText}", style = MaterialTheme.typography.bodySmall)
            if (session.replacedParts.isNotEmpty()) Text("القطع المستبدلة: ${session.replacedParts.joinToString(" ، ")}", style = MaterialTheme.typography.bodySmall)
            session.repairCostOptional?.let { Text("التكلفة المسجلة: $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun AddTruckDialog(onDismiss: () -> Unit, onSave: (WorkshopTruckRecord) -> Unit) {
    var model by remember { mutableStateOf("MAN TGX 18.440") }
    var plate by remember { mutableStateOf("") }
    var vin by remember { mutableStateOf("WMA06XZZ...") }
    var fleet by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("2016") }
    var engine by remember { mutableStateOf("D2066 LF40") }
    var gearbox by remember { mutableStateOf("ZF TipMatic 12AS") }
    var emission by remember { mutableStateOf("Euro 5") }
    var ecu by remember { mutableStateOf("EDC7C32") }
    var km by remember { mutableStateOf("450000") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة بطاقة شاحنة MAN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(model, { model = it }, label = { Text("الموديل (مثال MAN TGX 18.440)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(plate, { plate = it }, label = { Text("رقم اللوحة") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(year, { year = it }, label = { Text("السنة") }, modifier = Modifier.weight(0.6f), singleLine = true)
                }
                OutlinedTextField(vin, { vin = it }, label = { Text("رقم الشاصي VIN") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(engine, { engine = it }, label = { Text("كود المحرك") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(ecu, { ecu = it }, label = { Text("العقل ECU") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(emission, { emission = it }, label = { Text("الانبعاثات") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(km, { km = it }, label = { Text("العداد كم") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("ملاحظات (اختياري)") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    WorkshopTruckRecord(
                        id = UUID.randomUUID().toString(),
                        vin = vin.trim().ifBlank { "غير مسجل" },
                        plateNumber = plate.trim().ifBlank { "بدون لوحة" },
                        internalFleetNumber = fleet.trim(),
                        truckModelId = "truck_tgx",
                        truckModelName = model.trim().ifBlank { "MAN Truck" },
                        productionYear = year.toIntOrNull() ?: 2015,
                        engineCode = engine.trim(),
                        gearboxType = gearbox.trim(),
                        emissionStandard = emission.trim(),
                        ecuPartNumber = ecu.trim(),
                        odometerKm = km.toLongOrNull() ?: 0L,
                        operatingHours = 0L,
                        notes = notes.trim(),
                        createdAtMillis = System.currentTimeMillis()
                    )
                )
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AddWorkshopNoteDialog(
    technicianDefault: String,
    onDismiss: () -> Unit,
    onSave: (WorkshopKnowledgeEntry) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var truckFamily by remember { mutableStateOf("TGX / TGS") }
    var engineCode by remember { mutableStateOf("D2066") }
    var moduleCode by remember { mutableStateOf("EDC") }
    var codesText by remember { mutableStateOf("") }
    var rootCause by remember { mutableStateOf("") }
    var repair by remember { mutableStateOf("") }
    var measurements by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تسجيل خبرة ورشة ميدانية (CBR)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("عنوان الحالة") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(engineCode, { engineCode = it }, label = { Text("المحرك") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(moduleCode, { moduleCode = it }, label = { Text("العقل") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(codesText, { codesText = it }, label = { Text("الأكواد (افصل بفاصلة مثل 03776, 00094)") }, singleLine = true)
                OutlinedTextField(rootCause, { rootCause = it }, label = { Text("السبب الجذري المكتشف") })
                OutlinedTextField(repair, { repair = it }, label = { Text("الإصلاح المنفذ") })
                OutlinedTextField(measurements, { measurements = it }, label = { Text("قياسات الأفوميتر الميدانية") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isBlank() && rootCause.isBlank()) return@Button
                onSave(
                    WorkshopKnowledgeEntry(
                        id = UUID.randomUUID().toString(),
                        category = WorkshopNoteCategory.REPAIR_EXPERIENCE,
                        title = title.trim().ifBlank { "تجربة إصلاح ميدانية" },
                        truckFamily = truckFamily.trim(),
                        engineCode = engineCode.trim(),
                        moduleCode = moduleCode.trim(),
                        faultCodes = codesText.split(",", "،", " ").map { it.trim() }.filter { it.isNotBlank() },
                        symptoms = emptyList(),
                        fieldMeasurements = measurements.trim(),
                        rootCauseFound = rootCause.trim(),
                        repairApplied = repair.trim(),
                        technicianName = technicianDefault,
                        createdAtMillis = System.currentTimeMillis(),
                        verificationStatus = VerificationStatus.VERIFIED_WORKSHOP
                    )
                )
            }) { Text("حفظ الخبرة") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
