package com.example.feature.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ElectricMeter
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.model.SearchResultItem
import com.example.core.model.SearchResultType
import com.example.ui.ManAppViewModel
import com.example.ui.components.CodePill
import com.example.ui.components.SafetyWarningBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.VerificationBadge
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.PrimaryNavy
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal

@Composable
fun DashboardScreen(
    viewModel: ManAppViewModel,
    onOpenBatchDiagnosis: () -> Unit,
    onOpenGuidedDiagnosis: () -> Unit,
    onOpenSensors: () -> Unit,
    onOpenControlUnits: () -> Unit,
    onOpenDiagrams: () -> Unit,
    onOpenFaultLibrary: () -> Unit,
    onOpenMultimeter: () -> Unit,
    onOpenSymptoms: () -> Unit,
    onOpenMyTrucks: () -> Unit,
    onSearchResultClick: (SearchResultItem) -> Unit
) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    val trucks by viewModel.workshopTrucks.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val searchResponse by viewModel.searchResponse.collectAsStateWithLifecycle()
    val activeTruck = trucks.firstOrNull { it.id == prefs.selectedTruckRecordId } ?: trucks.firstOrNull()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Technical Status Header (Industrial Navy Gradient)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(DeepNavy, PrimaryNavy, Color(0xFF163A59))
                        )
                    )
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "MAN Diagnostic Pro",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "الموسوعة الفنية ونظام التشخيص المحلي لشاحنات MAN",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }
                        Surface(
                            color = StatusSuccess.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StatusSuccess.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.OfflinePin, contentDescription = "وضع محلي", tint = StatusSuccess, modifier = Modifier.size(14.dp))
                                Text("أوفلاين 100%", style = MaterialTheme.typography.labelMedium, color = Color.White)
                            }
                        }
                    }

                    // Active Selected Truck Card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenMyTrucks)
                            .testTag("active_truck_card"),
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, AccentBlue.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.LocalShipping,
                                contentDescription = "الشاحنة المحددة",
                                tint = AccentBlue,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeTruck?.let { "${it.truckModelName} — ${it.plateNumber}" }
                                        ?: "لم يتم تحديد شاحنة من الورشة بعد",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = activeTruck?.let { "المحرك: ${it.engineCode} | VIN: ${it.vin.ifBlank { "غير مسجل" }}" }
                                        ?: "اضغط هنا لإضافة شاحنة وتفعيل سياق التشخيص التلقائي",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF94A3B8)
                                )
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = AccentBlue)
                        }
                    }

                    // Primary Action CTA
                    Button(
                        onClick = onOpenBatchDiagnosis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("start_batch_diagnosis_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = TechnicalTeal, contentColor = Color.White)
                    ) {
                        Icon(Icons.Filled.Analytics, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "تحليل الأعطال المتعددة (إدخال جماعي + OCR)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Global Multilingual Search Bar (Section 24)
        item {
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::updateSearchQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("global_search_input"),
                placeholder = {
                    Text(
                        "ابحث عن كود (03776)، FMI، حساس، وحدة (EDC/FFR/ZBR2)، طرف (B36)...",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "بحث") },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = "مسح البحث")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface
                )
            )
        }

        // Alias guardrail warning (e.g. ZPR -> ZBR)
        searchResponse?.aliasSuggestionAr?.let { suggestion ->
            item {
                SafetyWarningBanner(
                    text = "تنبيه مطابقة الاختصار: هل تقصد $suggestion",
                    isCritical = false
                )
            }
        }

        // Live Search Results
        if (query.isNotBlank() && searchResponse != null) {
            val response = searchResponse!!
            item {
                Text(
                    text = "نتائج البحث (${response.results.size}) — زمن البحث: ${response.executionTimeMs} مللي ثانية",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            if (response.results.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Text(
                            text = "لم يتم العثور على \"$query\" في قاعدة المعرفة الحالية. لا يتم توليد تفسيرات تخمينية للأكواد أو الأطراف غير الموثقة.",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                items(response.results, key = { "${it.type}_${it.id}" }) { item ->
                    SearchResultCard(item = item, onClick = { onSearchResultClick(item) })
                }
            }
        } else {
            // Quick-Access 2-Column Industrial Action Grid (inspired by diagnostic dashboard)
            item {
                SectionHeader(
                    title = "الوصول السريع للورشة",
                    subtitle = "${kb.trucks.size} طرازات | ${kb.engines.size} محركاً | ${kb.sensors.size} حساساً | ${kb.controlUnits.size} وحدة تحكم",
                    icon = Icons.Filled.Build
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardTile(
                            title = "موسوعة الحساسات",
                            subtitle = "${kb.sensors.size} حساساً ببطاقة فنية",
                            icon = Icons.Filled.Sensors,
                            accent = TechnicalTeal,
                            tag = "tile_sensors",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenSensors
                        )
                        DashboardTile(
                            title = "العقول وPinout",
                            subtitle = "${kb.controlUnits.size} وحدة + فحص أفوميتر",
                            icon = Icons.Filled.Memory,
                            accent = AccentBlue,
                            tag = "tile_control_units",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenControlUnits
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardTile(
                            title = "المخططات الكهربائية",
                            subtitle = "${kb.diagrams.size} مخططات تفاعلية CAN",
                            icon = Icons.Filled.Cable,
                            accent = Color(0xFF8B5CF6),
                            tag = "tile_diagrams",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenDiagrams
                        )
                        DashboardTile(
                            title = "مكتبة أكواد الأعطال",
                            subtitle = "${kb.faultCodes.size} كوداً + FMI 0–31",
                            icon = Icons.Filled.Warning,
                            accent = StatusWarning,
                            tag = "tile_fault_codes",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenFaultLibrary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardTile(
                            title = "التشخيص التفاعلي",
                            subtitle = "${kb.diagnosticTrees.size} أشجار قرار Flowchart",
                            icon = Icons.Filled.AccountTree,
                            accent = StatusSuccess,
                            tag = "tile_guided",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenGuidedDiagnosis
                        )
                        DashboardTile(
                            title = "أكاديمية الأفوميتر",
                            subtitle = "11 درساً + 6 حاسبات",
                            icon = Icons.Filled.ElectricMeter,
                            accent = Color(0xFF0EA5E9),
                            tag = "tile_multimeter",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenMultimeter
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DashboardTile(
                            title = "تشخيص بالأعراض",
                            subtitle = "${kb.symptoms.size} حالة عطل شائعة",
                            icon = Icons.Filled.MenuBook,
                            accent = Color(0xFFEC4899),
                            tag = "tile_symptoms",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenSymptoms
                        )
                        DashboardTile(
                            title = "شاحناتي وخبرات الورشة",
                            subtitle = "${trucks.size} شاحنة مسجلة",
                            icon = Icons.Filled.LocalShipping,
                            accent = TechnicalTeal,
                            tag = "tile_my_trucks",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenMyTrucks
                        )
                    }
                }
            }

            // Priority MAN Trucks Strip (TGA / TGS / TGX)
            item {
                SectionHeader(
                    title = "أولوية الورش: TGA / TGS / TGX",
                    subtitle = "محركات D2066 وD2676 الأكثر انتشاراً"
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    kb.trucks.sortedBy { it.priorityRank }.take(3).forEach { truck ->
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenFaultLibrary() },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                CodePill(text = truck.family, accent = AccentBlue)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = truck.productionYears,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(22.dp))
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    item: SearchResultItem,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (item.isExactMatch) TechnicalTeal.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CodePill(text = item.badgeText, accent = AccentBlue)
                    Text(item.type.labelAr(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                }
                if (item.isExactMatch) {
                    CodePill(text = "مطابقة تامة", accent = StatusSuccess)
                } else if (item.isApproximateWarning && (item.type == SearchResultType.PIN || item.type == SearchResultType.FAULT_CODE)) {
                    CodePill(text = "تقريبي — غير مؤكد", accent = StatusWarning)
                }
            }
            Text(item.titleAr, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(item.subtitleAr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            VerificationBadge(status = item.verificationStatus)
        }
    }
}
