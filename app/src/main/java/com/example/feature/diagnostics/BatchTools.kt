package com.example.feature.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.TextNormalizer
import com.example.core.diagnostic.BatchExport
import com.example.core.diagnostic.FuelAssessment
import com.example.core.diagnostic.FuelComplaintAssessor
import com.example.core.diagnostic.FuelComplaintData
import com.example.core.model.BatchFaultRow
import com.example.core.model.SessionLifecycle
import com.example.ui.ManAppViewModel
import java.io.File

/** Counts, paste review, sharing, comparison with the last saved session and the fuel complaint tool. */
@Composable
fun BatchToolsSection(viewModel: ManAppViewModel, rows: List<BatchFaultRow>) {
    val context = LocalContext.current
    val review by viewModel.parseReview.collectAsStateWithLifecycle()
    val sessions by viewModel.diagnosticSessions.collectAsStateWithLifecycle()
    val current by viewModel.activeSession.collectAsStateWithLifecycle()
    var showCompare by remember { mutableStateOf(false) }
    var showFuel by rememberSaveable { mutableStateOf(false) }

    val filled = rows.filter { it.rawCode.isNotBlank() }
    val previous = sessions
        .filter { it.lifecycle == SessionLifecycle.COMMITTED && it.truckRecordId == current.truckRecordId }
        .maxByOrNull { it.sessionDateMillis }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "معروف: ${filled.count { !it.isUnknown }} | مجهول: ${filled.count { it.isUnknown }} | مكرر: ${filled.count { it.isDuplicate }}",
                style = MaterialTheme.typography.titleSmall
            )
            filled.mapNotNull { it.matchQuality }.groupingBy { it }.eachCount().forEach { (quality, count) ->
                Text("${quality.labelAr()}: $count", style = MaterialTheme.typography.bodySmall)
            }
            Row {
                TextButton(enabled = filled.isNotEmpty(), onClick = {
                    context.startActivity(
                        viewModel.repository.reportExporter.buildShareTextIntent(BatchExport.text(filled), "مشاركة الأكواد")
                    )
                }) { Text("مشاركة نص") }
                TextButton(enabled = filled.isNotEmpty(), onClick = {
                    val file = File(File(context.cacheDir, "reports").apply { mkdirs() }, "MAN_faults.csv")
                    file.writeText("﻿" + BatchExport.csv(filled), Charsets.UTF_8)
                    context.startActivity(
                        viewModel.repository.reportExporter.buildShareFileIntent(file, "text/csv", "تصدير CSV")
                    )
                }) { Text("CSV") }
                TextButton(enabled = previous != null, onClick = { showCompare = true }) { Text("مقارنة") }
                TextButton(onClick = { showFuel = true }) { Text("صرفية الوقود") }
            }
            review?.let { pending ->
                Text("بحاجة لمراجعتك (لم تُضف كأكواد):", style = MaterialTheme.typography.titleSmall)
                pending.needsReview.take(30).forEach {
                    Text("سطر ${it.lineNumber}: ${it.token} — ${it.reasonAr}", style = MaterialTheme.typography.bodySmall)
                }
                pending.unparsed.take(30).forEach {
                    Text("سطر ${it.lineNumber} غير مفسر: ${it.line}", style = MaterialTheme.typography.bodySmall)
                }
                val hidden = (pending.needsReview.size - 30).coerceAtLeast(0) + (pending.unparsed.size - 30).coerceAtLeast(0)
                if (hidden > 0) Text("و$hidden عنصر آخر.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { viewModel.dismissParseReview() }) { Text("تمت المراجعة") }
            }
        }
    }

    if (showCompare && previous != null) {
        val result = BatchExport.compare(previous.faultsBefore, filled)
        ScrollingDialog("مقارنة مع آخر جلسة محفوظة", { showCompare = false }) {
            Text("اختفت (${result.cleared.size}):\n${BatchExport.text(result.cleared)}")
            Text("ما زالت (${result.remaining.size}):\n${BatchExport.text(result.remaining)}")
            Text("جديدة (${result.appeared.size}):\n${BatchExport.text(result.appeared)}")
            Text("اختفاء الكود لا يثبت الإصلاح دون اختبار تحقق.", style = MaterialTheme.typography.bodySmall)
        }
    }

    if (showFuel) FuelDialog { showFuel = false }
}

@Composable
private fun ScrollingDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) { content() }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("إغلاق") } }
    )
}

private val fuelFields = listOf(
    "لترات قبل", "كم قبل", "لترات الآن", "كم الآن", "ضغط المسطرة المطلوب (bar)", "ضغط المسطرة الفعلي (bar)",
    "رقم الأسطوانة", "تصحيح الحقن (mg)", "فروق الضغط النسبي RPM (مفصولة بمسافة)", "حرارة التبريد °C"
)

private fun number(text: String): Double? =
    TextNormalizer.normalizeDigits(text).replace('٫', '.').trim().toDoubleOrNull()

@Composable
private fun FuelDialog(onClose: () -> Unit) {
    var values by rememberSaveable { mutableStateOf(List(fuelFields.size) { "" }) }
    var result by remember { mutableStateOf<FuelAssessment?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    ScrollingDialog("تقييم شكوى صرفية الوقود", onClose) {
        fuelFields.forEachIndexed { i, label ->
            OutlinedTextField(
                value = values[i],
                onValueChange = { text -> values = values.toMutableList().also { it[i] = text }; result = null },
                label = { Text(label) },
                keyboardOptions = KeyboardOptions(keyboardType = if (i == 8) KeyboardType.Text else KeyboardType.Decimal)
            )
        }
        TextButton(onClick = {
            val n = values.map(::number)
            val cylinder = n[6]?.toInt()
            val correction = n[7]
            val outcome = runCatching {
                require(n.take(4).all { it != null }) { "أدخل كميتي الوقود والمسافتين." }
                FuelComplaintAssessor.assess(
                    FuelComplaintData(
                        n[0]!!, n[1]!!, n[2]!!, n[3]!!, n[4], n[5],
                        if (cylinder != null && correction != null) mapOf(cylinder to correction) else emptyMap(),
                        values[8].split(Regex("[\\s,،]+")).mapNotNull(::number),
                        n[9]
                    )
                )
            }
            result = outcome.getOrNull()
            error = outcome.exceptionOrNull()?.message
        }) { Text("تقييم") }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        result?.let { r ->
            listOf(
                "ملاحظات" to r.observationsAr, "فرضيات (غير مؤكدة)" to r.hypothesesAr,
                "اختبارات مطلوبة" to r.requestedTestsAr, "حدود التقييم" to r.limitationsAr
            ).forEach { (title, lines) -> Text("$title:\n" + lines.joinToString("\n") { "• $it" }) }
        }
    }
}
