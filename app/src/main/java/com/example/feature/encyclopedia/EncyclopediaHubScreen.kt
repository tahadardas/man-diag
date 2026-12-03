package com.example.feature.encyclopedia

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.ElectricMeter
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.core.model.EngineVariant
import com.example.core.model.FaultCodeEntry
import com.example.core.model.SensorSpec
import com.example.core.model.TruckModel
import com.example.feature.controlunits.PinoutAndEcuScreen
import com.example.feature.diagrams.WiringDiagramScreen
import com.example.feature.multimeter.MultimeterAcademyScreen
import com.example.ui.ManAppViewModel
import com.example.ui.components.CodePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KeyValueRow
import com.example.ui.components.SafetyWarningBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.SeverityBadge
import com.example.ui.components.VerificationBadge
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal

enum class EncyclopediaSection(val labelAr: String) {
    SENSORS("الحساسات"),
    CONTROL_UNITS("العقول و Pinout"),
    FAULTS("أكواد الأعطال و FMI"),
    TRUCKS("شاحنات MAN"),
    ENGINES("المحركات"),
    DIAGRAMS("المخططات"),
    MULTIMETER("الأفوميتر")
}

@Composable
fun EncyclopediaHubScreen(
    viewModel: ManAppViewModel,
    initialSection: EncyclopediaSection = EncyclopediaSection.SENSORS,
    initialEntityId: String? = null,
    onLaunchGuidedTree: (String) -> Unit
) {
    var activeSection by remember(initialSection) { mutableStateOf(initialSection) }
    var selectedEntityId by remember(initialEntityId, initialSection) { mutableStateOf(initialEntityId) }

    Column(modifier = Modifier.fillMaxSize().testTag("encyclopedia_hub_screen")) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(EncyclopediaSection.entries) { section ->
                    FilterChip(
                        selected = activeSection == section,
                        onClick = {
                            activeSection = section
                            selectedEntityId = null
                        },
                        label = { Text(section.labelAr, style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = {
                            val icon = when (section) {
                                EncyclopediaSection.SENSORS -> Icons.Filled.Sensors
                                EncyclopediaSection.CONTROL_UNITS -> Icons.Filled.Memory
                                EncyclopediaSection.FAULTS -> Icons.Filled.Warning
                                EncyclopediaSection.TRUCKS -> Icons.Filled.LocalShipping
                                EncyclopediaSection.ENGINES -> Icons.Filled.Build
                                EncyclopediaSection.DIAGRAMS -> Icons.Filled.Cable
                                EncyclopediaSection.MULTIMETER -> Icons.Filled.ElectricMeter
                            }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("enc_tab_${section.name.lowercase()}")
                    )
                }
            }
        }

        when (activeSection) {
            EncyclopediaSection.SENSORS -> SensorsSection(
                viewModel = viewModel,
                selectedSensorId = selectedEntityId,
                onSelectSensor = { selectedEntityId = it }
            )
            EncyclopediaSection.CONTROL_UNITS -> PinoutAndEcuScreen(
                viewModel = viewModel,
                initialUnitId = selectedEntityId,
                openPinoutDirectly = selectedEntityId != null
            )
            EncyclopediaSection.FAULTS -> FaultCodesSection(
                viewModel = viewModel,
                selectedFaultId = selectedEntityId,
                onSelectFault = { selectedEntityId = it },
                onLaunchGuidedTree = onLaunchGuidedTree
            )
            EncyclopediaSection.TRUCKS -> TrucksSection(
                viewModel = viewModel,
                selectedTruckId = selectedEntityId,
                onSelectTruck = { selectedEntityId = it }
            )
            EncyclopediaSection.ENGINES -> EnginesSection(
                viewModel = viewModel,
                selectedEngineId = selectedEntityId,
                onSelectEngine = { selectedEntityId = it }
            )
            EncyclopediaSection.DIAGRAMS -> WiringDiagramScreen(
                viewModel = viewModel,
                initialDiagramId = selectedEntityId,
                onOpenEcuPinout = { ecuId ->
                    selectedEntityId = ecuId
                    activeSection = EncyclopediaSection.CONTROL_UNITS
                },
                onOpenSensorDetail = { sensorId ->
                    selectedEntityId = sensorId
                    activeSection = EncyclopediaSection.SENSORS
                }
            )
            EncyclopediaSection.MULTIMETER -> MultimeterAcademyScreen(viewModel = viewModel)
        }
    }
}

@Composable
private fun SensorsSection(
    viewModel: ManAppViewModel,
    selectedSensorId: String?,
    onSelectSensor: (String?) -> Unit
) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("الكل") }

    val selected = remember(kb.sensors, selectedSensorId) {
        kb.sensors.firstOrNull { it.id == selectedSensorId }
    }
    if (selected != null) {
        BackHandler { onSelectSensor(null) }
        SensorDetailCard(sensor = selected, onBack = { onSelectSensor(null) })
        return
    }

    val categories = remember(kb.sensors) { listOf("الكل") + kb.sensors.map { it.categoryAr }.distinct() }
    val filtered = remember(kb.sensors, query, categoryFilter) {
        kb.sensors.filter { s ->
            val catOk = categoryFilter == "الكل" || s.categoryAr == categoryFilter
            val qOk = query.isBlank() ||
                s.nameAr.contains(query, ignoreCase = true) ||
                s.nameEn.contains(query, ignoreCase = true) ||
                s.manOemPartNumbers.any { it.contains(query, ignoreCase = true) } ||
                s.manufacturerPartNumbers.any { it.contains(query, ignoreCase = true) } ||
                s.relatedFaultCodes.any { it.contains(query, ignoreCase = true) }
            catOk && qOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("sensors_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "موسوعة حساسات MAN (${kb.sensors.size} حساس)",
                subtitle = "أرقام MAN/Bosch، الفولتيات، القيم المرجعية، طرق الفحص بالأفوميتر ومحظورات القياس.",
                icon = Icons.Filled.Sensors
            )
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().testTag("sensors_search_input"),
                placeholder = { Text("ابحث بالاسم، رقم القطعة (51.27421...)، أو رقم العطل...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "بحث") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    FilterChip(
                        selected = categoryFilter == cat,
                        onClick = { categoryFilter = cat },
                        label = { Text(cat) }
                    )
                }
            }
        }
        if (filtered.isEmpty()) {
            item { EmptyStateCard("لا توجد حساسات مطابقة", "عدّل عبارة البحث أو التصنيف.", Icons.Filled.Sensors) }
        } else {
            items(filtered, key = { it.id }) { sensor ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSensor(sensor.id) }
                        .testTag("sensor_card_${sensor.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SensorThumbnailImage(sensor = sensor)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CodePill(text = sensor.sensorType.name, accent = TechnicalTeal)
                                VerificationBadge(status = sensor.verificationStatus)
                            }
                            Text(sensor.nameAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(sensor.nameEn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                sensor.manOemPartNumbers.firstOrNull()?.let { CodePill("MAN $it", AccentBlue) }
                                sensor.manufacturerPartNumbers.firstOrNull()?.let { CodePill("${sensor.manufacturerName} $it", MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SensorDetailCard(sensor: SensorSpec, onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("sensor_detail_${sensor.id}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("sensor_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(sensor.nameAr, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${sensor.nameEn} | ${sensor.nameDe}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CodePill(sensor.sensorType.labelAr(), TechnicalTeal)
                VerificationBadge(sensor.verificationStatus)
            }
        }

        item {
            InteractiveSensorWorkbench(sensor = sensor)
        }

        if (sensor.testProhibitionsAr.isNotEmpty() || !sensor.resistanceCheckAllowed) {
            item {
                val warnText = buildString {
                    if (!sensor.resistanceCheckAllowed) {
                        appendLine("ممنوع فحص المقاومة بالأوم على هذا الحساس (حساس نشط/إلكتروني قد يتلف من جهد الأوميتر).")
                    }
                    sensor.testProhibitionsAr.forEach { appendLine("• $it") }
                }.trim()
                SafetyWarningBanner(text = warnText, isCritical = true)
            }
        }

        item {
            DetailGroupCard("الهوية والموقع وأرقام القطع") {
                KeyValueRow("التصنيف", sensor.categoryAr)
                KeyValueRow("الشركة المصنعة", sensor.manufacturerName)
                KeyValueRow("أرقام MAN OEM", sensor.manOemPartNumbers.joinToString(" ، ").ifBlank { null })
                KeyValueRow("أرقام المصنّع (Bosch/Continental)", sensor.manufacturerPartNumbers.joinToString(" ، ").ifBlank { null })
                KeyValueRow("الوظيفة الهندسية", sensor.functionAr)
                KeyValueRow("موقع التركيب", sensor.locationAr)
                KeyValueRow("المحركات المتوافقة", sensor.compatibleEngineIds.joinToString(" ، ").ifBlank { null })
                KeyValueRow("الشاحنات المتوافقة", sensor.compatibleTruckIds.joinToString(" ، ").ifBlank { null })
            }
        }

        item {
            DetailGroupCard("المواصفات الكهربائية والفيشة (${sensor.connectorPinCount ?: "غير موثق"} أطراف)") {
                KeyValueRow("ملاحظة اتجاه الفيشة", sensor.connectorViewNoteAr)
                KeyValueRow("فولتية التغذية", sensor.supplyVoltageAr)
                KeyValueRow("نوع الأرضي", sensor.groundTypeAr)
                KeyValueRow("نوع الإشارة", sensor.signalTypeAr)
                KeyValueRow("شكل الموجة المتوقع", sensor.expectedWaveformAr)
                KeyValueRow("المدى الطبيعي", sensor.normalRangeAr)
                KeyValueRow("فحص المقاومة", if (sensor.resistanceCheckAllowed) (sensor.resistanceSpecAr ?: "مسموح بعد فصل الفيشة وإطفاء السويتش") else "ممنوع (حساس نشط)")
                KeyValueRow("القيم والمحرك متوقف (Ignition ON)", sensor.engineOffValuesAr)
                KeyValueRow("القيم عند السلانسيه (Idle)", sensor.engineIdleValuesAr)
                KeyValueRow("القيم تحت الحمل (Under Load)", sensor.underLoadValuesAr)
                KeyValueRow("العقل المرتبط وأطرافه", "${sensor.correspondingEcuModuleId ?: "غير محدد"} — ${sensor.correspondingEcuPinsAr ?: "غير موثق"}")
                KeyValueRow("ألوان الأسلاك", sensor.wireColorsAr, missingLabel = "تتغير حسب الجيل والضفيرة — يعتمد رقم السلك في مخطط MAN الخاص بالشاصي")
            }
        }

        if (sensor.pins.isNotEmpty()) {
            item {
                DetailGroupCard("جدول أطراف الحساس (Pinout)") {
                    sensor.pins.forEach { pin ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("طرف #${pin.pinNumber}: ${pin.functionAr ?: "غير موثق"}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "تغذية: ${pin.supplyVoltage ?: "—"} | إشارة: ${pin.signalType ?: "—"} | طرف العقل: ${pin.ecuCorrespondingPin ?: "غير موثق"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            VerificationBadge(pin.verificationStatus)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
            }
        }

        if (sensor.calibrationCurve.isNotEmpty()) {
            item {
                DetailGroupCard("جدول المعايرة الموثق") {
                    sensor.calibrationCurve.forEach { pt ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${pt.inputValue} ${pt.inputUnit}", fontWeight = FontWeight.SemiBold)
                            Text("${pt.outputValue} ${pt.outputUnit} ${pt.tolerance ?: ""}", color = TechnicalTeal, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item { DetailListCard("أعراض تلف الحساس", sensor.failureSymptomsAr) }
        if (!sensor.verificationStatus.isSafeForPinMeasurement()) {
            item {
                SafetyWarningBanner(
                    text = "إجراءات الفحص والقيم أدناه مرجعية عامة وغير معتمدة لرقم قطعة محدد. لا تحقن جهداً خارجياً، ولا تقس المقاومة على دائرة مزودة بالطاقة.",
                    isCritical = false
                )
            }
        }
        item { DetailListCard("خطوات الفحص بالأفوميتر (Multimeter)", sensor.multimeterTestProcedureAr) }
        item { DetailListCard("خطوات الفحص بالأوسيلوسكوب (Oscilloscope)", sensor.oscilloscopeTestProcedureAr) }
        item { DetailListCard("فحص الضفيرة (Harness Verification)", sensor.harnessVerificationAr) }
        item { DetailListCard("فحص الطاولة (Bench Test)", sensor.benchTestProcedureAr) }
        if (sensor.relatedFaultCodes.isNotEmpty()) {
            item {
                DetailGroupCard("الأكواد المرتبطة والمصادر") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(sensor.relatedFaultCodes) { CodePill(it, AccentBlue) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "المصادر: ${sensor.sourceRefs.joinToString(", ").ifBlank { "مرجع عام" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FaultCodesSection(
    viewModel: ManAppViewModel,
    selectedFaultId: String?,
    onSelectFault: (String?) -> Unit,
    onLaunchGuidedTree: (String) -> Unit
) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var showFmiTable by remember { mutableStateOf(false) }

    val selected = remember(kb.faultCodes, selectedFaultId) {
        kb.faultCodes.firstOrNull { it.id == selectedFaultId }
    }
    if (selected != null) {
        BackHandler { onSelectFault(null) }
        FaultCodeDetailCard(
            fault = selected,
            onBack = { onSelectFault(null) },
            onLaunchGuidedTree = onLaunchGuidedTree
        )
        return
    }

    val filtered = remember(kb.faultCodes, query) {
        kb.faultCodes.filter { f ->
            query.isBlank() ||
                f.key.code.contains(query, ignoreCase = true) ||
                f.issuingModuleCode.contains(query, ignoreCase = true) ||
                f.titleAr.contains(query, ignoreCase = true) ||
                f.titleEn.contains(query, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("fault_codes_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "مكتبة أكواد الأعطال (${kb.faultCodes.size} كود + جدول FMI)",
                subtitle = "فصل صريح بين أكواد MAN المصنعية ومعيار SAE J1939 مع الحفاظ على الأصفار البادئة.",
                icon = Icons.Filled.Warning
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !showFmiTable,
                    onClick = { showFmiTable = false },
                    label = { Text("أكواد الأعطال (${kb.faultCodes.size})") }
                )
                FilterChip(
                    selected = showFmiTable,
                    onClick = { showFmiTable = true },
                    label = { Text("جدول SAE J1939 FMI (${kb.fmiDefinitions.size})") },
                    modifier = Modifier.testTag("toggle_fmi_table_chip")
                )
            }
        }
        if (showFmiTable) {
            items(kb.fmiDefinitions, key = { it.fmi }) { fmi ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            CodePill("FMI ${fmi.fmi.toString().padStart(2, '0')}", StatusWarning)
                            Text(fmi.titleAr, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                        }
                        Text(fmi.titleEn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(fmi.electricalMeaningAr, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().testTag("faults_search_input"),
                    placeholder = { Text("ابحث بالكود مثل 03776 أو 00102 أو EDC أو EBS...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "بحث") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
            }
            items(filtered, key = { it.id }) { fault ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectFault(fault.id) }
                        .testTag("fault_card_${fault.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CodePill("${fault.issuingModuleCode} ${fault.key.code}", AccentBlue)
                                fault.key.fmi?.let { CodePill("FMI $it", StatusWarning) }
                            }
                            SeverityBadge(fault.severity)
                        }
                        Text(fault.titleAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(fault.titleEn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CodePill(fault.key.codeSystem.labelAr(), TechnicalTeal)
                            VerificationBadge(fault.verificationStatus)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FaultCodeDetailCard(
    fault: FaultCodeEntry,
    onBack: () -> Unit,
    onLaunchGuidedTree: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("fault_detail_${fault.id}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("fault_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("${fault.issuingModuleCode} ${fault.key.code}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(fault.titleAr, style = MaterialTheme.typography.titleMedium, color = TechnicalTeal)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SeverityBadge(fault.severity)
                VerificationBadge(fault.verificationStatus)
            }
        }
        if (!fault.diagnosticTreeId.isNullOrBlank()) {
            item {
                Button(
                    onClick = { onLaunchGuidedTree(fault.diagnosticTreeId) },
                    modifier = Modifier.fillMaxWidth().testTag("fault_launch_tree_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal)
                ) {
                    Text("فتح شجرة التشخيص التفاعلي لهذا الكود")
                }
            }
        }
        item {
            DetailGroupCard("تعريف الكود ونطاق التطابق") {
                KeyValueRow("النظام القياسي", fault.key.codeSystem.labelAr())
                KeyValueRow("الجيل / المحرك / العقل", "${fault.key.vehicleGeneration} | ${fault.key.engineVariant} | ${fault.key.moduleVariant}")
                KeyValueRow("الوصف الفني", fault.descriptionAr)
                if (!fault.fmiNotesAr.isNullOrBlank()) KeyValueRow("ملاحظات FMI", fault.fmiNotesAr)
                KeyValueRow("العنوان الإنجليزي", fault.titleEn)
            }
        }
        item { DetailListCard("الأعراض المصاحبة", fault.symptomsAr) }
        item { DetailListCard("الأسباب المحتملة", fault.possibleCausesAr) }
        item { DetailListCard("خطوات التشخيص العملية", fault.diagnosticStepsAr) }
        item { DetailListCard("القيم المتوقعة أثناء الفحص", fault.expectedValuesAr) }
        item { DetailListCard("الإصلاحات المحتملة", fault.possibleRepairsAr) }
        item { DetailListCard("التحقق بعد الإصلاح", fault.postRepairVerificationAr) }
    }
}

@Composable
private fun TrucksSection(
    viewModel: ManAppViewModel,
    selectedTruckId: String?,
    onSelectTruck: (String?) -> Unit
) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    val selected = remember(kb.trucks, selectedTruckId) { kb.trucks.firstOrNull { it.id == selectedTruckId } }

    if (selected != null) {
        BackHandler { onSelectTruck(null) }
        TruckDetailView(truck = selected, onBack = { onSelectTruck(null) })
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("trucks_encyclopedia_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "دليل شاحنات MAN (${kb.trucks.size} أجيال وعائلات)",
                subtitle = "الأولوية للعمل الميداني: TGX / TGS / TGA ثم TGL / TGM ثم F2000 / M2000 / L2000 / F90 / NTG.",
                icon = Icons.Filled.LocalShipping
            )
        }
        items(kb.trucks.sortedBy { it.priorityRank }, key = { it.id }) { truck ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectTruck(truck.id) }
                    .testTag("truck_model_${truck.id}"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CodePill("MAN ${truck.family}", AccentBlue)
                        VerificationBadge(truck.verificationStatus)
                    }
                    Text(truck.nameAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${truck.generation} • سنوات الإنتاج: ${truck.productionYears}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("المعايير: ${truck.emissionStandards.joinToString(" / ")}", style = MaterialTheme.typography.bodySmall, color = TechnicalTeal)
                }
            }
        }
    }
}

@Composable
private fun TruckDetailView(truck: TruckModel, onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع") }
                Column(modifier = Modifier.weight(1f)) {
                    Text(truck.nameAr, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${truck.nameEn} (${truck.productionYears})", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { VerificationBadge(truck.verificationStatus) }
        item {
            DetailGroupCard("المواصفات والمنظومات") {
                KeyValueRow("الجيل", truck.generation)
                KeyValueRow("أنواع الشاصي", truck.chassisTypes.joinToString(" ، "))
                KeyValueRow("المحركات المتوافقة", truck.compatibleEngineIds.joinToString(" ، "))
                KeyValueRow("علب التروس (Gearbox)", truck.gearboxTypes.joinToString(" ، "))
                KeyValueRow("معايير الانبعاثات", truck.emissionStandards.joinToString(" ، "))
                KeyValueRow("وحدات التحكم المعتمدة", truck.compatibleModuleIds.joinToString(" ، "))
                KeyValueRow("ملاحظات ميدانية", truck.notesAr)
            }
        }
        item { DetailListCard("الأعطال الشائعة الموثقة", truck.documentedKnownFaultsAr) }
    }
}

@Composable
private fun EnginesSection(
    viewModel: ManAppViewModel,
    selectedEngineId: String?,
    onSelectEngine: (String?) -> Unit
) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    val selected = remember(kb.engines, selectedEngineId) { kb.engines.firstOrNull { it.id == selectedEngineId } }

    if (selected != null) {
        BackHandler { onSelectEngine(null) }
        EngineDetailView(engine = selected, onBack = { onSelectEngine(null) })
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("engines_encyclopedia_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "دليل محركات MAN (${kb.engines.size} محرك)",
                subtitle = "من D2066 و D2676 Common Rail حتى D0834/D0836 و D2866/D2876 و D3876 و D1556.",
                icon = Icons.Filled.Build
            )
        }
        items(kb.engines, key = { it.id }) { engine ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectEngine(engine.id) }
                    .testTag("engine_card_${engine.id}"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CodePill(engine.familyCode, TechnicalTeal)
                        VerificationBadge(engine.verificationStatus)
                    }
                    Text(engine.nameAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "${engine.cylinders} سلندر • ${engine.displacementCc?.let { "$it cc" } ?: "غير موثق"} • ${engine.horsepowerRange} • ${engine.torqueNmRange}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("نظام الحقن: ${engine.injectionSystemAr}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun EngineDetailView(engine: EngineVariant, onBack: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع") }
                Column(modifier = Modifier.weight(1f)) {
                    Text(engine.nameAr, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(engine.fullCode, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { VerificationBadge(engine.verificationStatus) }
        item {
            DetailGroupCard("المواصفات الميكانيكية والحقن") {
                KeyValueRow("الرمز العائلي", engine.familyCode)
                KeyValueRow("السعة / السلندرات", "${engine.displacementCc ?: "غير موثق"} cc — ${engine.cylinders} أسطوانات")
                KeyValueRow("القطر × الشوط", engine.boreStrokeMm)
                KeyValueRow("القدرة والعزم", "${engine.horsepowerRange} | ${engine.torqueNmRange}")
                KeyValueRow("نظام الحقن", engine.injectionSystemAr)
                KeyValueRow("وحدات التحكم المتوافقة", engine.compatibleEcuIds.joinToString(" ، "))
                KeyValueRow("معايير الانبعاثات", engine.emissionStandards.joinToString(" ، "))
                KeyValueRow("دائرة الوقود", engine.fuelSystemAr)
                KeyValueRow("دائرة التيربو والهواء", engine.turboSystemAr)
                KeyValueRow("دائرة التبريد", engine.coolingSystemAr)
                KeyValueRow("دائرة التزييت", engine.lubricationSystemAr)
            }
        }
        item { DetailListCard("المشغلات الرئيسية (Actuators)", engine.actuatorNamesAr) }
        if (engine.relatedFaultCodes.isNotEmpty()) {
            item {
                DetailGroupCard("الأكواد الشائعة لهذا المحرك") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(engine.relatedFaultCodes) { CodePill(it, AccentBlue) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailGroupCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TechnicalTeal)
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun DetailListCard(title: String, items: List<String>) {
    if (items.isEmpty()) return
    DetailGroupCard(title) {
        items.forEachIndexed { i, text ->
            Text("${i + 1}. $text", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
