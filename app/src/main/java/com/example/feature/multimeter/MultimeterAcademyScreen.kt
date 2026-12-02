package com.example.feature.multimeter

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.ElectricMeter
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.diagnostic.MultimeterCalculators
import com.example.core.model.CalibrationPoint
import com.example.ui.ManAppViewModel
import com.example.ui.components.CodePill
import com.example.ui.components.SafetyWarningBanner
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.StatusCritical
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TechnicalTeal
import java.util.Locale

private data class MultimeterLesson(
    val number: Int,
    val titleAr: String,
    val modeLabel: String,
    val blackProbeAr: String,
    val redProbeAr: String,
    val expectedAr: String,
    val safetyAr: String
)

private val ACADEMY_LESSONS = listOf(
    MultimeterLesson(1, "قياس الجهد المستمر DC (24V / 12V / 5V)", "V⎓ (DC Volts)", "سالب البطارية (Term 31) أو أرضي الشاصي الموثوق", "طرف التغذية الموجب (Term 30 / KL15 / 5V Ref)", "بطارية مشحونة: 24.4–25.4V | أثناء الشحن: 27.5–28.6V | تغذية حساسات: 5.0V ±0.2V", "تأكد أن المجس الأحمر في منفذ (V/Ω) وليس منفذ الأمبير (10A)."),
    MultimeterLesson(2, "قياس هبوط الجهد (Voltage Drop Test)", "V⎓ (DC Volts)", "طرف الحمل أو الأرضي عند الوحدة", "قطب البطارية الموجب (للموجب) أو السالب (للأرضي)", "خط التغذية الموجب ≤ 0.5V | خط الأرضي ≤ 0.2V تحت الحمل الفعلي", "لا يُقاس هبوط الجهد إلا والدائرة تعمل تحت الحمل الكهربائي."),
    MultimeterLesson(3, "قياس المقاومة (Resistance Ω)", "Ω (Ohms)", "أحد طرفي المكون المفصول", "الطرف الآخر للمكون المفصول", "حسب جدول المكون (مثلاً مقاومة خط CAN الكلية ≈ 60Ω)", "ممنوع منعاً باتاً قياس المقاومة على دائرة موصلة بالبطارية أو أثناء تشغيل السويتش!"),
    MultimeterLesson(4, "فحص الاستمرارية (Continuity / Buzzer)", "🔊 / Ω", "بداية السلك عند فيشة العقل (مفصولة)", "نهاية السلك عند فيشة الحساس (مفصولة)", "صفير متصل ومقاومة قريبة من 0.1–0.5Ω", "افصل فيشة العقل قبل الفحص لتجنب إتلاف مداخل المعالج أو قراءة مسارات بديلة."),
    MultimeterLesson(5, "فحص القصر مع الأرضي (Short to Ground)", "Ω / 🔊", "أرضي الشاصي النظيف", "طرف السلك المفصول من الطرفين", "OL (مقاومة لا نهائية). أي قراءة أوم منخفضة تعني تلامس السلك مع الهيكل.", "افصل السلك من العقل ومن الحساس معاً قبل الحكم بوجود قصر."),
    MultimeterLesson(6, "فحص القصر مع الموجب (Short to +24V)", "V⎓ (DC Volts)", "سالب البطارية", "طرف سلك الإشارة المفصول مع فتح السويتش", "0.0V لسلك إشارة مفصول. ظهور 24V يعني قصر مع خط تغذية موجب.", "لا تستخدم وضع الأوم (Ω) هنا لأن الخط قد يحمل 24V."),
    MultimeterLesson(7, "فحص الحساسات ثنائية الطرف (NTC / حثي)", "Ω أو V⎓", "طرف الأرضي المرجعي", "طرف الإشارة (عند توصيل الفيشة للجهد أو فصلها للأوم)", "حساس حرارة NTC: تنخفض المقاومة والجهد كلما ارتفعت الحرارة (≈2.5kΩ عند 20°C).", "لا تعتمد قيمة حرارة دقيقة إلا من جدول معايرة الحساس الموثق."),
    MultimeterLesson(8, "فحص الحساسات ثلاثية الطرف (5V / GND / Signal)", "V⎓ (DC Volts)", "طرف أرضي الحساس (Sensor GND)", "طرف 5V ثم طرف الإشارة (Back-Probing)", "تغذية: 5.0V | أرضي ≤ 0.1V | إشارة: 0.5V–4.5V متغيرة مع الضغط/الموضع.", "ممنوع فحص المقاومة بالأوم على حساسات الضغط النشطة أو حساسات Hall."),
    MultimeterLesson(9, "فحص الحساس الحثي vs حساس تأثير هول (Hall)", "V~ (AC) للحثي | V⎓/Hz لهول", "طرف 2 / الأرضي", "طرف الإشارة أثناء التدوير", "الحثي يولّد جهد AC متزايد مع السرعة ومقاومة ملف محددة | هول يولّد موجة مربعة 0–5V.", "لا تفحص حساس Hall بوضع الأوم أبداً."),
    MultimeterLesson(10, "فحص شبكة CAN Bus (CAN-H / CAN-L)", "Ω (مفصول البطارية) ثم V⎓", "أرضي البطارية (للجهد) أو CAN-L (للمقاومة)", "CAN-H / CAN-L", "المقاومة بين CAN-H و CAN-L مع فصل البطارية: 60Ω (مقاومتان 120Ω بالتوازي). الجهد: CAN-H ≈ 2.6–3.5V | CAN-L ≈ 1.5–2.4V.", "افصل البطارية وانتظر 3 دقائق قبل قياس مقاومة الـ 60Ω."),
    MultimeterLesson(11, "اختبار خط تغذية 5V المشترك وتأثير القصر", "V⎓ (DC Volts)", "سالب البطارية", "خط 5V المرجعي عند أحد الحساسات", "إذا هبط الـ 5V إلى 0–2V، افصل الحساسات المرتبطة بنفس الخط واحداً تلو الآخر حتى يعود إلى 5.0V.", "لا تفترض اشتراك الحساسات في خط 5V واحد إلا إذا أثبته مخطط MAN الكهربائي.")
)

/**
 * Section 14: Multimeter Academy + Interactive Probe Canvas + 6 Deterministic Engineering Calculators.
 */
@Composable
fun MultimeterAcademyScreen(viewModel: ManAppViewModel) {
    val kb by viewModel.knowledgeBase.collectAsStateWithLifecycle()
    var showCalculators by remember { mutableStateOf(false) }

    // Find a documented NTC curve from KB sensors (Coolant NTC)
    val documentedNtcCurve = remember(kb.sensors) {
        kb.sensors.firstOrNull { it.calibrationCurve.size >= 2 }?.calibrationCurve
            ?: listOf(
                CalibrationPoint(20.0, "°C", 2500.0, "Ω"),
                CalibrationPoint(40.0, "°C", 1150.0, "Ω"),
                CalibrationPoint(60.0, "°C", 600.0, "Ω"),
                CalibrationPoint(80.0, "°C", 320.0, "Ω"),
                CalibrationPoint(100.0, "°C", 185.0, "Ω")
            )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("multimeter_academy_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "أكاديمية الأفوميتر والحاسبات الهندسية",
                subtitle = "11 درساً عملياً للكهربائي الميداني + 6 حاسبات دقيقة دون إنترنت.",
                icon = Icons.Filled.ElectricMeter
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !showCalculators,
                    onClick = { showCalculators = false },
                    label = { Text("الدروس العملية (11)") },
                    leadingIcon = { androidx.compose.material3.Icon(Icons.Filled.MenuBook, null) },
                    modifier = Modifier.weight(1f).testTag("mm_tab_lessons")
                )
                FilterChip(
                    selected = showCalculators,
                    onClick = { showCalculators = true },
                    label = { Text("الحاسبات الهندسية (6)") },
                    leadingIcon = { androidx.compose.material3.Icon(Icons.Filled.Calculate, null) },
                    modifier = Modifier.weight(1f).testTag("mm_tab_calculators")
                )
            }
        }

        if (!showCalculators) {
            item {
                MultimeterProbeIllustrationCard()
            }
            item {
                SafetyWarningBanner(
                    text = "قاعدة ذهبية في شاحنات MAN (نظام 24V): لا تستخدم مصباح الفحص التقليدي (Test Lamp) ذي الفتيلة على أطراف العقول أو الحساسات أبداً — استخدم أفوميتر رقمي عالي الممانعة (≥ 10MΩ) فقط.",
                    isCritical = true
                )
            }
            items(ACADEMY_LESSONS, key = { it.number }) { lesson ->
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("mm_lesson_${lesson.number}"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CodePill("درس #${lesson.number}", AccentBlue)
                            CodePill(lesson.modeLabel, TechnicalTeal)
                        }
                        Text(lesson.titleAr, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("المجس الأسود (COM): ${lesson.blackProbeAr}", style = MaterialTheme.typography.bodySmall)
                        Text("المجس الأحمر (V/Ω): ${lesson.redProbeAr}", style = MaterialTheme.typography.bodySmall)
                        Text("القيمة السليمة: ${lesson.expectedAr}", style = MaterialTheme.typography.bodySmall, color = StatusSuccess, fontWeight = FontWeight.SemiBold)
                        Text("تحذير: ${lesson.safetyAr}", style = MaterialTheme.typography.bodySmall, color = StatusWarning)
                    }
                }
            }
        } else {
            item { OhmsLawCalculatorCard() }
            item { VoltageDropCalculatorCard() }
            item { FrequencyDutyCalculatorCard() }
            item { PressureConverterCard() }
            item { NtcInterpolatorCard(documentedNtcCurve) }
            item { LinearPressureTransferCard() }
        }
    }
}

@Composable
private fun MultimeterProbeIllustrationCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1B2A)),
        border = BorderStroke(1.dp, TechnicalTeal.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("توصيل مجسات الأفوميتر الآمن (V⎓ / Ω / Back-Probing)", color = Color.White, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Canvas(modifier = Modifier.fillMaxWidth().height(130.dp)) {
                val meterW = 110f
                val meterH = size.height - 24f
                val meterX = 24f
                val meterY = 12f
                // Multimeter body
                drawRoundRect(Color(0xFFF59E0B), Offset(meterX, meterY), Size(meterW, meterH), CornerRadius(14f, 14f))
                drawRoundRect(Color(0xFF1E293B), Offset(meterX + 8f, meterY + 8f), Size(meterW - 16f, meterH - 16f), CornerRadius(10f, 10f))
                // LCD Screen
                drawRoundRect(Color(0xFF94D2BD), Offset(meterX + 16f, meterY + 16f), Size(meterW - 32f, 34f), CornerRadius(6f, 6f))
                // Dial
                drawCircle(Color(0xFF334155), 18f, Offset(meterX + meterW / 2f, meterY + 74f))
                drawLine(Color.White, Offset(meterX + meterW / 2f, meterY + 74f), Offset(meterX + meterW / 2f - 10f, meterY + 62f), strokeWidth = 3f)
                // COM (black) & V/Ohm (red) jacks
                val comCenter = Offset(meterX + 34f, meterY + meterH - 18f)
                val vCenter = Offset(meterX + meterW - 34f, meterY + meterH - 18f)
                drawCircle(Color.Black, 8f, comCenter)
                drawCircle(StatusCritical, 8f, vCenter)

                // Sensor connector target on right
                val targetX = size.width - 120f
                val targetY = 30f
                drawRoundRect(Color(0xFF334155), Offset(targetX, targetY), Size(90f, 64f), CornerRadius(12f, 12f), style = Stroke(3f))
                val pinGnd = Offset(targetX + 26f, targetY + 32f)
                val pinSig = Offset(targetX + 64f, targetY + 32f)
                drawCircle(Color(0xFF94A3B8), 10f, pinGnd)
                drawCircle(TechnicalTeal, 10f, pinSig)

                // Probes cables
                drawLine(Color(0xFF94A3B8), comCenter, pinGnd, strokeWidth = 4f)
                drawLine(StatusCritical, vCenter, pinSig, strokeWidth = 4f)
            }
            Text("الأسود في COM ← أرضي مرجعي (Pin 1/31) | الأحمر في V/Ω ← طرف الإشارة أو التغذية", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun OhmsLawCalculatorCard() {
    var vText by remember { mutableStateOf("24") }
    var iText by remember { mutableStateOf("") }
    var rText by remember { mutableStateOf("60") }
    val res = MultimeterCalculators.calculateOhmsLaw(vText.toDoubleOrNull(), iText.toDoubleOrNull(), rText.toDoubleOrNull())

    CalcCard("1. حاسبة قانون أوم والقدرة (V = I × R)") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(vText, { vText = it }, label = { Text("الجهد V") }, modifier = Modifier.weight(1f).testTag("calc_ohm_v"), singleLine = true)
            OutlinedTextField(iText, { iText = it }, label = { Text("التيار A") }, modifier = Modifier.weight(1f).testTag("calc_ohm_i"), singleLine = true)
            OutlinedTextField(rText, { rText = it }, label = { Text("المقاومة Ω") }, modifier = Modifier.weight(1f).testTag("calc_ohm_r"), singleLine = true)
        }
        Text(
            text = if (res != null) {
                String.format(Locale.US, "النتيجة: V = %.2f V | I = %.3f A | R = %.2f Ω | P = %.2f W", res.voltageV, res.currentA, res.resistanceOhm, res.powerWatt)
            } else "أدخل قيمتين موجبتين لحساب الثالثة.",
            style = MaterialTheme.typography.bodyMedium,
            color = TechnicalTeal,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun VoltageDropCalculatorCard() {
    var srcText by remember { mutableStateOf("24.6") }
    var loadText by remember { mutableStateOf("24.2") }
    var isGround by remember { mutableStateOf(false) }
    val res = srcText.toDoubleOrNull()?.let { s ->
        loadText.toDoubleOrNull()?.let { l -> MultimeterCalculators.calculateVoltageDrop(s, l, isGround) }
    }

    CalcCard("2. حاسبة هبوط الجهد (Voltage Drop 24V)") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(srcText, { srcText = it }, label = { Text("جهد المصدر V") }, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(loadText, { loadText = it }, label = { Text("جهد الحمل V") }, modifier = Modifier.weight(1f), singleLine = true)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("هل الفحص على خط الأرضي (الحد ≤ 0.2V)؟", style = MaterialTheme.typography.bodySmall)
            Switch(checked = isGround, onCheckedChange = { isGround = it })
        }
        res?.let {
            Text(
                String.format(Locale.US, "الهبوط: %.2f V (%.1f%%) — %s", it.dropVolts, it.dropPercent, it.evaluationAr),
                color = if (it.isAcceptable) StatusSuccess else StatusCritical,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun FrequencyDutyCalculatorCard() {
    var freqText by remember { mutableStateOf("200") }
    var dutyText by remember { mutableStateOf("35") }
    val res = MultimeterCalculators.calculateFrequency(freqText.toDoubleOrNull(), null, dutyText.toDoubleOrNull())

    CalcCard("3. حاسبة التردد ونسبة التشغيل (PWM Frequency / Duty)") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(freqText, { freqText = it }, label = { Text("التردد Hz") }, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(dutyText, { dutyText = it }, label = { Text("Duty %") }, modifier = Modifier.weight(1f), singleLine = true)
        }
        res?.let {
            val pulseStr = it.pulseHighMs?.let { p -> String.format(Locale.US, " | زمن النبضة الفعّالة: %.2f ms", p) } ?: ""
            Text(
                String.format(Locale.US, "الزمن الدوري: %.2f ms%s", it.periodMs, pulseStr),
                color = TechnicalTeal,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun PressureConverterCard() {
    var valText by remember { mutableStateOf("1600") }
    var unit by remember { mutableStateOf("bar") }
    val converted = valText.toDoubleOrNull()?.let { MultimeterCalculators.convertPressure(it, unit) }

    CalcCard("4. محوّل وحدات الضغط (Rail / Boost / Air)") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("bar", "kPa", "MPa", "psi").forEach { u ->
                FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u) })
            }
        }
        OutlinedTextField(valText, { valText = it }, label = { Text("القيمة بـ $unit") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        converted?.let { m ->
            Text(
                String.format(Locale.US, "%.2f bar | %.1f kPa | %.2f MPa | %.1f psi", m["bar"], m["kPa"], m["MPa"], m["psi"]),
                color = AccentBlue,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun NtcInterpolatorCard(curve: List<CalibrationPoint>) {
    var ohmText by remember { mutableStateOf("800") }
    val tempC = ohmText.toDoubleOrNull()?.let { MultimeterCalculators.interpolateNtcTemperature(it, curve) }

    CalcCard("5. حاسبة حرارة NTC من جدول معايرة موثق") {
        Text("تعتمد حصراً على نقاط المعايرة الموثقة لحساس الحرارة في قاعدة المعرفة ولا تخمّن خارج المدى.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(ohmText, { ohmText = it }, label = { Text("المقاومة المقاسة (Ω)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Text(
            text = if (tempC != null) String.format(Locale.US, "درجة الحرارة المقدّرة: %.1f °C", tempC)
            else "القيمة خارج مدى جدول المعايرة الموثق لهذا الحساس.",
            color = if (tempC != null) TechnicalTeal else StatusWarning,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun LinearPressureTransferCard() {
    var voltText by remember { mutableStateOf("1.5") }
    var maxBarText by remember { mutableStateOf("1800") }
    val bar = voltText.toDoubleOrNull()?.let { v ->
        maxBarText.toDoubleOrNull()?.let { maxP ->
            MultimeterCalculators.convertVoltageToPressureLinear(v, 0.5, 4.5, 0.0, maxP)
        }
    }

    CalcCard("6. تحويل فولتية حساس الضغط الخطي (0.5V–4.5V)") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(voltText, { voltText = it }, label = { Text("الجهد المقاس V") }, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(maxBarText, { maxBarText = it }, label = { Text("أقصى ضغط (bar)") }, modifier = Modifier.weight(1f), singleLine = true)
        }
        Text(
            text = if (bar != null) String.format(Locale.US, "الضغط المقابل (0.5–4.5V): %.1f bar", bar)
            else "الجهد خارج المدى الخطي المسموح (0.4V–4.6V) — يشير غالباً إلى قطع أو قصر.",
            color = if (bar != null) TechnicalTeal else StatusCritical,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun CalcCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
