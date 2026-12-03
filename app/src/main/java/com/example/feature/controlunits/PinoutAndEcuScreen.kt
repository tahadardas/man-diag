package com.example.feature.controlunits

import com.example.core.model.SourceReference
import com.example.core.validation.GateContext
import com.example.core.validation.SafetyDecision
import com.example.core.validation.TechnicalSafetyGate
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.ConnectorSpec
import com.example.core.model.ConnectorViewType
import com.example.core.model.ControlUnitVariant
import com.example.core.model.EcuTestStep
import com.example.core.model.PinSpec
import com.example.core.model.SignalDirection
import com.example.core.model.VerificationStatus
import com.example.ui.ManAppViewModel
import com.example.ui.components.CodePill
import com.example.ui.components.KeyValueRow
import com.example.ui.components.SafetyWarningBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.VerificationBadge
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal

/**
 * Sections 9, 10 & 11: Control Units Encyclopedia + Pin-Numbered Interactive Pinout Explorer Canvas
 * (with Mating Face / Wire Side mirroring, pin search highlight, and synchronized Pin Function table)
 * + Structured ECU Electrical Testing Checklist.
 */
@Composable
fun PinoutAndEcuScreen(
    viewModel: ManAppViewModel,
    initialUnitId: String? = null,
    openPinoutDirectly: Boolean = false
) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    var selectedUnitId by remember(initialUnitId) { mutableStateOf(initialUnitId) }

    val selectedUnit = remember(kb.controlUnits, selectedUnitId) {
        kb.controlUnits.firstOrNull { it.id == selectedUnitId }
    }

    if (selectedUnit != null) {
        BackHandler { selectedUnitId = null }
        val unitConnectors = remember(kb.connectors, selectedUnit.id) {
            kb.connectors.filter { it.moduleVariantId == selectedUnit.id || it.id in selectedUnit.connectorIds }
        }
        val documents by viewModel.technicalDocuments.collectAsStateWithLifecycle()
        ControlUnitDetailScreen(
            documents = documents,
            sources = kb.sources,
            hardwarePartNumber = viewModel.getSelectedTruck()?.ecuPartNumber,
            unit = selectedUnit,
            connectors = unitConnectors,
            defaultTab = if (openPinoutDirectly && unitConnectors.isNotEmpty()) EcuDetailTab.PINOUT else EcuDetailTab.PINOUT.takeIf { unitConnectors.isNotEmpty() } ?: EcuDetailTab.OVERVIEW,
            onBack = { selectedUnitId = null }
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("control_units_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "العقول والوحدات الإلكترونية (${kb.controlUnits.size} وحدة)",
                subtitle = "EDC7C32, EDC17CV42, FFR, PTM, ZBR2, EBS5, ECAS, TCU, DCU — مع مخططات Pinout تفاعلية بأرقام البنات ووظيفة كل بن.",
                icon = Icons.Filled.Memory
            )
        }
        item {
            SafetyWarningBanner(
                text = "تحذير: يختلف ترتيب الأطراف (Pinout) باختلاف إصدار العقل ورقم الشاصي (VIN). الأطراف الموثقة تُعرض بالشارة الخضراء/الزرقاء، والمرجعية بالصفراء للتحقق قبل القياس.",
                isCritical = false
            )
        }
        items(kb.controlUnits, key = { it.id }) { unit ->
            val unitPinCount = remember(kb.connectors, unit.id) {
                kb.connectors
                    .filter { it.moduleVariantId == unit.id || it.id in unit.connectorIds }
                    .sumOf { it.pins.size }
            }
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { selectedUnitId = unit.id }
                    .testTag("ecu_card_${unit.id}"),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CodePill(unit.code, AccentBlue)
                        VerificationBadge(unit.verificationStatus)
                    }
                    Text(unit.officialNameAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${unit.officialNameEn} • ${unit.manufacturer}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(unit.roleAr, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        unit.manOemPartNumbers.firstOrNull()?.let { CodePill("MAN $it", TechnicalTeal) }
                        if (unitPinCount > 0) {
                            CodePill("Pinout تفاعلي ($unitPinCount بن)", StatusSuccess)
                        }
                    }
                }
            }
        }
    }
}

private enum class EcuDetailTab(val labelAr: String) {
    PINOUT("مخطط البنات Pinout"),
    OVERVIEW("المواصفات"),
    ELECTRICAL_TEST("الفحص الكهربائي")
}

@Composable
private fun ControlUnitDetailScreen(
    documents: List<com.example.core.model.TechnicalDocumentRecord>,
    sources: List<SourceReference>,
    hardwarePartNumber: String?,
    unit: ControlUnitVariant,
    connectors: List<ConnectorSpec>,
    defaultTab: EcuDetailTab = EcuDetailTab.PINOUT,
    onBack: () -> Unit
) {
    var activeTab by remember(unit.id) { mutableStateOf(defaultTab) }
    var selectedConnectorId by remember(connectors) { mutableStateOf(connectors.firstOrNull()?.id) }
    var currentView by remember { mutableStateOf(ConnectorViewType.MATING_FACE) }
    var selectedPin by remember(connectors) { mutableStateOf(connectors.firstOrNull()?.pins?.firstOrNull()) }
    var pinQuery by remember(unit.id) { mutableStateOf("") }
    val completedSteps = remember(unit.id) { mutableStateMapOf<Int, Boolean>() }

    val activeConnector = remember(connectors, selectedConnectorId) {
        connectors.firstOrNull { it.id == selectedConnectorId } ?: connectors.firstOrNull()
    }
    val filteredPins = remember(activeConnector, pinQuery) {
        val pins = activeConnector?.pins.orEmpty()
        if (pinQuery.isBlank()) pins
        else pins.filter { p ->
            p.pinNumber.orEmpty().contains(pinQuery, ignoreCase = true) ||
                p.functionAr.orEmpty().contains(pinQuery, ignoreCase = true) ||
                p.functionEn.orEmpty().contains(pinQuery, ignoreCase = true) ||
                p.signalType.orEmpty().contains(pinQuery, ignoreCase = true) ||
                p.wireNumber.orEmpty().contains(pinQuery, ignoreCase = true)
        }
    }
    val highlightedPinIds = remember(filteredPins, pinQuery) {
        if (pinQuery.isBlank()) emptySet() else filteredPins.map { it.id }.toSet()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("ecu_detail_${unit.id}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("ecu_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("${unit.code} — ${unit.officialNameAr}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${unit.officialNameEn} | ${unit.officialNameDe}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (!unit.safetySystemWarningAr.isNullOrBlank()) {
            item { SafetyWarningBanner(text = unit.safetySystemWarningAr, isCritical = true) }
        }

        if (!unit.similarAliasesNoteAr.isNullOrBlank()) {
            item { SafetyWarningBanner(text = unit.similarAliasesNoteAr, isCritical = false) }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EcuDetailTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        label = { Text(tab.labelAr, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.weight(1f).testTag("ecu_subtab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (activeTab) {
            EcuDetailTab.OVERVIEW -> {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            VerificationBadge(unit.verificationStatus)
                            KeyValueRow("الشركة المصنعة", unit.manufacturer)
                            KeyValueRow("الوظيفة الرئيسية", unit.roleAr)
                            KeyValueRow("أرقام MAN OEM", unit.manOemPartNumbers.joinToString(" ، ").ifBlank { null })
                            KeyValueRow("أرقام المورّد (Bosch/WABCO/ZF)", unit.supplierPartNumbers.joinToString(" ، ").ifBlank { null })
                            KeyValueRow("موقع التركيب في الشاحنة", unit.truckLocationAr)
                            KeyValueRow("الأجيال المتوافقة", unit.compatibleTruckGenerations.joinToString(" ، "))
                            KeyValueRow("بروتوكولات الاتصال", unit.protocols.joinToString(" ، "))
                            KeyValueRow("خطوط التغذية (Term 30/15)", unit.powerSupplyLinesAr.joinToString("\n").ifBlank { null })
                            KeyValueRow("خطوط الأرضي (Term 31)", unit.groundLinesAr.joinToString("\n").ifBlank { null })
                            KeyValueRow("خطوط CAN Bus", unit.canLinesAr.joinToString("\n").ifBlank { null })
                            KeyValueRow("الفيوزات والريليهات", unit.fusesAndRelaysAr.joinToString("\n").ifBlank { null })
                            KeyValueRow("الأعطال الشائعة", unit.commonFaultsAr.joinToString("\n").ifBlank { null })
                        }
                    }
                }
            }

            EcuDetailTab.PINOUT -> {
                if (connectors.isEmpty()) {
                    item {
                        SafetyWarningBanner(
                            text = "مخطط الأطراف (Pinout) التفصيلي لهذه الوحدة (${unit.code}) غير متوفر في حزمة المعرفة الحالية — غير موثق. يمكنك استيراد مخطط MAN الرسمي بصيغة JSON/PDF من قسم «المزيد ← حزم المعرفة».",
                            isCritical = false
                        )
                    }
                } else {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(connectors, key = { it.id }) { conn ->
                                FilterChip(
                                    selected = selectedConnectorId == conn.id,
                                    onClick = {
                                        selectedConnectorId = conn.id
                                        selectedPin = conn.pins.firstOrNull()
                                        currentView = conn.defaultView
                                    },
                                    label = { Text("${conn.name.substringBefore("—").trim()} (${conn.pins.size} بن)") },
                                    modifier = Modifier.testTag("connector_chip_${conn.id}")
                                )
                            }
                        }
                    }

                    if (activeConnector != null) {
                        item {
                            OutlinedTextField(
                                value = pinQuery,
                                onValueChange = { pinQuery = it },
                                modifier = Modifier.fillMaxWidth().testTag("pinout_search_input"),
                                placeholder = { Text("ابحث برقم البن أو الوظيفة: A01, B36, X1/4, CAN, 5V, أرضي...") },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "بحث") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp)
                            )
                        }

                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("اتجاه عرض الفيشة (تُعكس الأعمدة أفقياً تلقائياً عند التبديل بين وجه التلامس وجهة الأسلاك):", style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(ConnectorViewType.entries) { viewType ->
                                    FilterChip(
                                        selected = currentView == viewType,
                                        onClick = { currentView = viewType },
                                        label = { Text(viewType.labelAr()) },
                                        modifier = Modifier.testTag("pinout_view_${viewType.name.lowercase()}")
                                    )
                                }
                            }
                            val mirrored = currentView.isMirroredRelativeTo(activeConnector.defaultView)
                            Text(
                                text = "${activeConnector.lockOrientationAr} • ${activeConnector.numberingNoteAr}" +
                                    if (mirrored) " (عرض معكوس أفقياً — Mirror Mode)" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (mirrored) StatusWarning else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    item {
                        InteractiveConnectorCanvas(
                            connector = activeConnector,
                            viewType = currentView,
                            selectedPinId = selectedPin?.id,
                            highlightedPinIds = highlightedPinIds,
                            onPinSelected = { selectedPin = it }
                        )
                    }

                    item {
                        PinDetailInspectorCard(
                            pin = selectedPin,
                            decision = selectedPin?.let {
                                TechnicalSafetyGate.evaluatePin(
                                    it, activeConnector, unit, sources,
                                    GateContext(unit.id, hardwarePartNumber)
                                )
                            }
                        )
                    }

                    selectedPin?.let { pin ->
                        item { com.example.ui.components.SourcePageButton(pin.sourceRefs, sources, documents) }
                    }

                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "جدول أرقام البنات ووظيفة كل بن — ${activeConnector.name} (${filteredPins.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TechnicalTeal
                                )
                                filteredPins.forEach { pin ->
                                    val isSel = pin.id == selectedPin?.id
                                    Surface(
                                        color = if (isSel) TechnicalTeal.copy(alpha = 0.14f) else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedPin = pin }
                                            .testTag("pin_row_${pin.id}")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                CodePill(pin.pinNumber ?: "?", pinColor(pin))
                                                Column {
                                                    Text(
                                                        pin.functionAr ?: "غير موثق (يتطلب مخطط VIN)",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                                    )
                                                    if (!pin.expectedVoltageAr.isNullOrBlank()) {
                                                        Text(
                                                            "قيمة مرجعية: ${pin.expectedVoltageAr}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                            VerificationBadge(pin.verificationStatus)
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                }
                            }
                        }
                    }
                    }
                }
            }

            EcuDetailTab.ELECTRICAL_TEST -> {
                if (unit.testSteps.isEmpty()) {
                    item {
                        SafetyWarningBanner(
                            text = "خطوات الفحص الكهربائي المفصلة لهذه الوحدة غير موثقة حالياً — راجع دليل MAN الرسمي لرقم القطعة.",
                            isCritical = false
                        )
                    }
                } else {
                    item {
                        SafetyWarningBanner(
                            text = "قاعدة أمان إلزامية: يمنع منعاً باتاً فحص المقاومة (Ω) على أي دائرة موصلة بالبطارية أو عند فتح السويتش (KL15).",
                            isCritical = true
                        )
                    }
                    items(unit.testSteps, key = { it.stepNumber }) { step ->
                        EcuTestStepCard(
                            step = step,
                            checked = completedSteps[step.stepNumber] == true,
                            onCheckedChange = { completedSteps[step.stepNumber] = it }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InteractiveConnectorCanvas(
    connector: ConnectorSpec,
    viewType: ConnectorViewType,
    selectedPinId: String?,
    highlightedPinIds: Set<String>,
    onPinSelected: (PinSpec) -> Unit
) {
    val textMeasurer = rememberTextMeasurer()
    val mirrored = viewType.isMirroredRelativeTo(connector.defaultView)
    val rows = connector.rows.coerceAtLeast(1)
    val cols = connector.cols.coerceAtLeast(1)
    val pinByCell = remember(connector, mirrored) {
        connector.pins.associateBy { pin ->
            val mappedCol = if (mirrored) (cols - 1 - pin.col).coerceIn(0, cols - 1) else pin.col.coerceIn(0, cols - 1)
            pin.row.coerceIn(0, rows - 1) to mappedCol
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1728)),
        border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "${connector.name.substringBefore("—").trim()} — ${viewType.labelAr()}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text("اضغط على رقم البن", color = TechnicalTeal, style = MaterialTheme.typography.labelSmall)
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((rows * 62 + 54).coerceIn(170, 320).dp)
                    .testTag("pinout_canvas_${connector.id}")
                    .pointerInput(connector.id, mirrored) {
                        detectTapGestures { offset ->
                            val padX = 20f
                            val padY = 26f
                            val cellW = (size.width - padX * 2f) / cols
                            val cellH = (size.height - padY * 2f) / rows
                            val col = ((offset.x - padX) / cellW).toInt()
                            val row = ((offset.y - padY) / cellH).toInt()
                            pinByCell[row to col]?.let(onPinSelected)
                        }
                    }
            ) {
                val padX = 20f
                val padY = 26f
                // Outer industrial Bosch/MAN connector housing + top latch tab
                drawRoundRect(
                    color = Color(0xFF13243B),
                    topLeft = Offset(8f, 12f),
                    size = Size(size.width - 16f, size.height - 20f),
                    cornerRadius = CornerRadius(18f, 18f)
                )
                drawRoundRect(
                    color = Color(0xFF2B4A6F),
                    topLeft = Offset(8f, 12f),
                    size = Size(size.width - 16f, size.height - 20f),
                    cornerRadius = CornerRadius(18f, 18f),
                    style = Stroke(width = 3f)
                )
                drawRoundRect(
                    color = TechnicalTeal,
                    topLeft = Offset(size.width * 0.40f, 4f),
                    size = Size(size.width * 0.20f, 12f),
                    cornerRadius = CornerRadius(4f, 4f)
                )

                val cellW = (size.width - padX * 2f) / cols
                val cellH = (size.height - padY * 2f) / rows
                val slotW = (cellW * 0.84f).coerceAtMost(78f)
                val slotH = (cellH * 0.72f).coerceAtMost(44f)

                for (r in 0 until rows) {
                    for (c in 0 until cols) {
                        val cx = padX + c * cellW + cellW / 2f
                        val cy = padY + r * cellH + cellH / 2f
                        val pin = pinByCell[r to c]
                        val fill = if (pin != null) pinColor(pin) else Color(0xFF1E2F44)
                        val isSel = pin != null && pin.id == selectedPinId
                        val isSearchMatch = pin != null && highlightedPinIds.isNotEmpty() && pin.id in highlightedPinIds
                        val dim = highlightedPinIds.isNotEmpty() && !isSearchMatch && !isSel

                        drawRoundRect(
                            color = fill.copy(alpha = when {
                                pin == null -> 0.35f
                                dim -> 0.25f
                                isSel -> 1.0f
                                else -> 0.88f
                            }),
                            topLeft = Offset(cx - slotW / 2f, cy - slotH / 2f),
                            size = Size(slotW, slotH),
                            cornerRadius = CornerRadius(10f, 10f)
                        )
                        if (isSel || isSearchMatch) {
                            drawRoundRect(
                                color = if (isSel) Color.White else Color(0xFFFACC15),
                                topLeft = Offset(cx - slotW / 2f - 3f, cy - slotH / 2f - 3f),
                                size = Size(slotW + 6f, slotH + 6f),
                                cornerRadius = CornerRadius(12f, 12f),
                                style = Stroke(width = if (isSel) 3.2f else 2.2f)
                            )
                        }

                        // Draw actual Pin Number directly inside every pin slot!
                        val pinText = pin?.pinNumber ?: "—"
                        val fontSp = when {
                            pinText.length >= 6 -> 8.5.sp
                            pinText.length >= 4 -> 9.5.sp
                            else -> 11.sp
                        }
                        val layout = textMeasurer.measure(
                            text = pinText,
                            style = TextStyle(
                                color = if (pin != null) Color(0xFF07111E) else Color(0xFF64748B),
                                fontSize = fontSp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace
                            )
                        )
                        drawText(
                            textLayoutResult = layout,
                            topLeft = Offset(cx - layout.size.width / 2f, cy - layout.size.height / 2f)
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LegendDot("تغذية +30/+5V", StatusCritical)
                LegendDot("أرضي 31", Color(0xFF94A3B8))
                LegendDot("CAN", AccentBlue)
                LegendDot("إشارة/مخرج", TechnicalTeal)
                LegendDot("غير موثق", StatusWarning)
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(color = color, shape = RoundedCornerShape(50), modifier = Modifier.padding(1.dp).height(8.dp).width(8.dp)) {}
        Text(label, color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelSmall)
    }
}

private fun pinColor(pin: PinSpec): Color {
    if (pin.verificationStatus == VerificationStatus.MISSING || pin.verificationStatus == VerificationStatus.UNVERIFIED) {
        return StatusWarning
    }
    return when (pin.direction) {
        SignalDirection.POWER -> StatusCritical
        SignalDirection.GROUND -> Color(0xFF94A3B8)
        SignalDirection.BIDIRECTIONAL -> AccentBlue
        SignalDirection.INPUT, SignalDirection.OUTPUT -> TechnicalTeal
        else -> StatusWarning
    }
}

@Composable
private fun PinDetailInspectorCard(pin: PinSpec?, decision: SafetyDecision?) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("pin_inspector_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, TechnicalTeal.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (pin == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Cable, contentDescription = null, tint = TechnicalTeal)
                    Text("اضغط على أي رقم بن في مخطط الفيشة لعرض وظيفته وفولتيته المرجعية.", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    CodePill("بن رقم ${pin.pinNumber ?: "غير موثق"}", pinColor(pin))
                    VerificationBadge(pin.verificationStatus)
                }
                val approved = decision?.allowed == true
                if (!approved) {
                    SafetyWarningBanner(
                        text = SafetyDecision.REFERENCE_NOTICE_AR + "\n• " + decision?.missingAr.orEmpty().joinToString("\n• "),
                        isCritical = pin.verificationStatus == VerificationStatus.MISSING ||
                            pin.verificationStatus == VerificationStatus.CONFLICTING
                    )
                }
                KeyValueRow("وظيفة البن", pin.functionAr)
                KeyValueRow("الوظيفة (EN)", pin.functionEn)
                KeyValueRow("نوع الإشارة / الاتجاه", "${pin.signalType ?: "غير موثق"} • ${pin.direction?.labelAr() ?: "غير موثق"}")
                KeyValueRow("رقم/لون السلك", "${pin.wireNumber ?: "غير موثق"} / ${pin.wireColor ?: "راجع رقم السلك"}")
                KeyValueRow("الفيوز / الريليه", pin.fuseOrRelay)
                if (approved) {
                    KeyValueRow("القيمة والجهد المتوقع", pin.expectedVoltageAr)
                    KeyValueRow("نقطة القياس المرجعية", pin.referencePointAr)
                    KeyValueRow("الكونتاك / المحرك / الفيشة", "${pin.ignitionStateAr} | ${pin.engineStateAr} | ${pin.connectorStateAr}")
                    KeyValueRow("شرط القياس", pin.measurementConditionAr)
                    if (pin.multimeterCheckStepsAr.isNotEmpty()) {
                        Text("خطوات الفحص بالأفوميتر:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        pin.multimeterCheckStepsAr.forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodySmall) }
                    }
                } else {
                    KeyValueRow("قيمة مرجعية (ليست تعليمات قياس)", pin.expectedVoltageAr)
                }
            }
        }
    }
}

@Composable
private fun EcuTestStepCard(
    step: EcuTestStep,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("ecu_test_step_${step.stepNumber}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, if (checked) StatusSuccess.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checked, onCheckedChange = onCheckedChange)
                Column(modifier = Modifier.weight(1f)) {
                    Text("الخطوة ${step.stepNumber}: ${step.titleAr}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text("${step.categoryAr} • الفيشة: ${step.requiredConnector} • الطرف: ${step.pinNumber ?: "غير محدد"}", style = MaterialTheme.typography.bodySmall, color = TechnicalTeal)
                }
                VerificationBadge(step.verificationStatus)
            }
            if (step.isPoweredResistanceProhibited) {
                SafetyWarningBanner("ممنوع وضع الأوم (Ω) هنا أثناء توصيل الكهرباء!", isCritical = true)
            }
            if (!step.verificationStatus.isSafeForPinMeasurement()) {
                SafetyWarningBanner(SafetyDecision.REFERENCE_NOTICE_AR + " طابق مخطط المركبة قبل لمس أي طرف.", isCritical = false)
            }
            KeyValueRow("مكان القياس", step.measurementLocationAr)
            KeyValueRow("المجس الأسود (COM)", step.blackProbeLocationAr)
            KeyValueRow("المجس الأحمر (V/Ω)", step.redProbeLocationAr)
            KeyValueRow("وضع الأفوميتر", step.multimeterModeAr)
            KeyValueRow("حالة السويتش / المحرك / الفيشة", "${step.ignitionStateAr} | ${step.engineStateAr} | ${step.connectorStateAr}")
            KeyValueRow("القيمة المتوقعة", step.expectedValueAr)
            KeyValueRow("في حال النجاح", step.passResultAr)
            KeyValueRow("في حال الفشل", step.failResultAr)
            KeyValueRow("الفحص التالي", step.nextCheckAr)
            if (step.safetyWarningsAr.isNotEmpty()) {
                Text("تحذيرات: ${step.safetyWarningsAr.joinToString(" • ")}", style = MaterialTheme.typography.bodySmall, color = StatusWarning)
            }
        }
    }
}
