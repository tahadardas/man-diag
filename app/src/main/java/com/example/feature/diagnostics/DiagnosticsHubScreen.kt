package com.example.feature.diagnostics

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
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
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
import com.example.core.model.SymptomGuide
import com.example.ui.ManAppViewModel
import com.example.ui.components.CodePill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SafetyWarningBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.VerificationBadge
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.TechnicalTeal

enum class DiagnosticsSubTab(val labelAr: String) {
    BATCH_FAULTS("تحليل الأكواد"),
    GUIDED_TREE("التشخيص التفاعلي"),
    SYMPTOMS("أعراض الأعطال")
}

@Composable
fun DiagnosticsHubScreen(
    viewModel: ManAppViewModel,
    initialSubTab: DiagnosticsSubTab = DiagnosticsSubTab.BATCH_FAULTS,
    initialTreeId: String? = null,
    initialSymptomId: String? = null
) {
    var activeSubTab by remember(initialSubTab) { mutableStateOf(initialSubTab) }
    var selectedTreeId by remember(initialTreeId) { mutableStateOf(initialTreeId) }
    var selectedSymptomId by remember(initialSymptomId) { mutableStateOf(initialSymptomId) }

    Column(modifier = Modifier.fillMaxSize().testTag("diagnostics_hub_screen")) {
        // Sub-navigation Segmented Row
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DiagnosticsSubTab.entries.forEach { tab ->
                    val selected = activeSubTab == tab
                    FilterChip(
                        selected = selected,
                        onClick = {
                            activeSubTab = tab
                            if (tab != DiagnosticsSubTab.SYMPTOMS) selectedSymptomId = null
                        },
                        label = { Text(tab.labelAr, style = MaterialTheme.typography.labelMedium) },
                        leadingIcon = {
                            val icon = when (tab) {
                                DiagnosticsSubTab.BATCH_FAULTS -> Icons.Filled.Analytics
                                DiagnosticsSubTab.GUIDED_TREE -> Icons.Filled.AccountTree
                                DiagnosticsSubTab.SYMPTOMS -> Icons.Filled.MedicalServices
                            }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("diag_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (activeSubTab) {
            DiagnosticsSubTab.BATCH_FAULTS -> BatchFaultEntryScreen(viewModel = viewModel)
            DiagnosticsSubTab.GUIDED_TREE -> GuidedDiagnosisScreen(
                viewModel = viewModel,
                initialTreeId = selectedTreeId
            )
            DiagnosticsSubTab.SYMPTOMS -> SymptomsEncyclopediaContent(
                viewModel = viewModel,
                selectedSymptomId = selectedSymptomId,
                onSelectSymptom = { selectedSymptomId = it },
                onStartGuidedTree = { treeId ->
                    selectedTreeId = treeId
                    activeSubTab = DiagnosticsSubTab.GUIDED_TREE
                }
            )
        }
    }
}

@Composable
private fun SymptomsEncyclopediaContent(
    viewModel: ManAppViewModel,
    selectedSymptomId: String?,
    onSelectSymptom: (String?) -> Unit,
    onStartGuidedTree: (String) -> Unit
) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    var filterQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("الكل") }

    val selectedSymptom = remember(kb.symptoms, selectedSymptomId) {
        kb.symptoms.firstOrNull { it.id == selectedSymptomId }
    }

    if (selectedSymptom != null) {
        BackHandler { onSelectSymptom(null) }
        SymptomDetailView(
            symptom = selectedSymptom,
            onBack = { onSelectSymptom(null) },
            onStartGuidedTree = onStartGuidedTree
        )
        return
    }

    val categories = remember(kb.symptoms) {
        listOf("الكل") + kb.symptoms.map { it.systemCategoryAr }.distinct()
    }
    val filtered = remember(kb.symptoms, filterQuery, selectedCategory) {
        kb.symptoms.filter { s ->
            val catOk = selectedCategory == "الكل" || s.systemCategoryAr == selectedCategory
            val qOk = filterQuery.isBlank() ||
                s.titleAr.contains(filterQuery, ignoreCase = true) ||
                s.titleEn.contains(filterQuery, ignoreCase = true) ||
                s.descriptionAr.contains(filterQuery, ignoreCase = true) ||
                s.relatedFaultCodes.any { it.contains(filterQuery, ignoreCase = true) }
            catOk && qOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("symptoms_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "موسوعة أعراض الأعطال (${kb.symptoms.size} حالة ميدانية)",
                subtitle = "منهجيّة فحص واقعية تبدأ بالأبسط والأقل تكلفة قبل استبدال القطع.",
                icon = Icons.Filled.MedicalServices
            )
        }

        item {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                modifier = Modifier.fillMaxWidth().testTag("symptoms_search_input"),
                placeholder = { Text("ابحث بالعرض مثل: لا يدور، ضعف عزم، دخان أسود، 03776...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "بحث") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp)
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "لا توجد أعراض مطابقة",
                    subtitle = "جرّب البحث بكلمة أخرى أو اختر تصنيف «الكل».",
                    icon = Icons.Filled.Search
                )
            }
        } else {
            items(filtered, key = { it.id }) { symptom ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectSymptom(symptom.id) }
                        .testTag("symptom_card_${symptom.id}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CodePill(text = symptom.systemCategoryAr, accent = TechnicalTeal)
                            VerificationBadge(status = symptom.verificationStatus)
                        }
                        Text(
                            text = symptom.titleAr,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = symptom.descriptionAr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                        if (symptom.relatedFaultCodes.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(symptom.relatedFaultCodes.take(5)) { code ->
                                    CodePill(text = code, accent = AccentBlue)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SymptomDetailView(
    symptom: SymptomGuide,
    onBack: () -> Unit,
    onStartGuidedTree: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("symptom_detail_${symptom.id}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("symptom_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(symptom.titleAr, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(symptom.titleEn, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CodePill(text = symptom.systemCategoryAr, accent = TechnicalTeal)
                VerificationBadge(status = symptom.verificationStatus)
            }
        }

        if (symptom.safetyNotesAr.isNotEmpty()) {
            item {
                SafetyWarningBanner(text = symptom.safetyNotesAr.joinToString("\n"))
            }
        }

        if (!symptom.diagnosticTreeId.isNullOrBlank()) {
            item {
                Button(
                    onClick = { onStartGuidedTree(symptom.diagnosticTreeId) },
                    modifier = Modifier.fillMaxWidth().testTag("start_symptom_tree_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("بدء شجرة التشخيص التفاعلي لهذه الحالة")
                }
            }
        }

        item {
            SymptomSectionCard("الوصف الفني للعرض", listOf(symptom.descriptionAr))
        }
        item {
            SymptomSectionCard("الأسباب المحتملة (مرتبة منطقياً)", symptom.possibleCausesAr)
        }
        item {
            SymptomSectionCard("الأدوات المطلوبة للفحص", symptom.requiredToolsAr)
        }
        item {
            SymptomSectionCard("خطوات الفحص المنهجية", symptom.inspectionStepsAr)
        }
        item {
            SymptomSectionCard("التحقق بعد الإصلاح", symptom.postRepairVerificationAr)
        }
        if (symptom.relatedFaultCodes.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("الأكواد المرتبطة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(symptom.relatedFaultCodes) { code ->
                                CodePill(text = code, accent = AccentBlue)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SymptomSectionCard(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            items.forEachIndexed { idx, line ->
                Text(
                    text = if (items.size > 1) "${idx + 1}. $line" else line,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
