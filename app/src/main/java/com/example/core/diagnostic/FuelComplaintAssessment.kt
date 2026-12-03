package com.example.core.diagnostic

import java.util.Locale

data class FuelComplaintData(
    val litresBefore: Double,
    val kmBefore: Double,
    val litresNow: Double,
    val kmNow: Double,
    val railTargetIdleBar: Double? = null,
    val railActualIdleBar: Double? = null,
    val cylinderCorrectionsMg: Map<Int, Double> = emptyMap(),
    val compressionDeltasRpm: List<Double> = emptyList(),
    val coolantCelsius: Double? = null
)

data class FuelAssessment(
    val observationsAr: List<String>,
    val hypothesesAr: List<String>,
    val requestedTestsAr: List<String>,
    val limitationsAr: List<String>
)

/**
 * Describes a fuel consumption complaint. It computes only what follows arithmetically from the
 * readings, applies no pass/fail limit of its own, and never condemns a component.
 */
object FuelComplaintAssessor {

    private fun f(value: Double) = String.format(Locale.US, "%.1f", value)

    fun assess(data: FuelComplaintData): FuelAssessment {
        require(data.kmBefore > 0 && data.kmNow > 0 && data.litresBefore > 0 && data.litresNow > 0) {
            "كميات الوقود والمسافات يجب أن تكون أكبر من صفر."
        }
        val before = data.litresBefore / data.kmBefore * 100
        val now = data.litresNow / data.kmNow * 100
        val change = (now - before) / before * 100
        val observations = mutableListOf("الاستهلاك: ${f(before)} ← ${f(now)} لتر/100كم (تغير ${f(change)}%).")
        val hypotheses = mutableListOf(
            "اختلاف ظروف التشغيل (الحمولة، الطريق، التبطيء، PTO) أو دقة قياس الكمية والمسافة — يُستبعد أولاً.",
            "احتمال تسريب وقود خارجي أو في دائرة الراجع.",
            "احتمال مقاومة ميكانيكية (فرامل ساحبة، ضغط إطارات، محاور) أو خلل في سحب الهواء/التيربو."
        )
        val tests = mutableListOf(
            "أعد قياس الاستهلاك بطريقة ملء الخزان على نفس المسار والحمولة.",
            "افحص التسريبات وفلتر الهواء ومسار الشحن (تسريب ضغط التيربو).",
            "افحص سحب الفرامل وحرارة المحاور وضغط الإطارات."
        )
        val limitations = mutableListOf("لا تكفي هذه البيانات لإدانة أي قطعة؛ لم تُطبق حدود قبول غير موثقة.")

        val target = data.railTargetIdleBar
        val actual = data.railActualIdleBar
        if (target != null && actual != null) {
            observations.add("ضغط المسطرة عند الرالنتي: مطلوب ${f(target)} / فعلي ${f(actual)} bar (فرق ${f(actual - target)}).")
            limitations.add("توافق ضغط المسطرة عند الرالنتي لا يثبت سلامة نظام الضغط العالي تحت الحمل، ولا يدين المضخة.")
            tests.add("سجل ضغط المسطرة المطلوب والفعلي تحت الحمل الكامل.")
        } else {
            tests.add("سجل ضغط المسطرة المطلوب والفعلي عند الرالنتي وتحت الحمل.")
        }
        data.cylinderCorrectionsMg.entries.maxByOrNull { kotlin.math.abs(it.value) }?.let { (cylinder, value) ->
            observations.add("أكبر تصحيح حقن مسجل: الأسطوانة $cylinder بقيمة ${f(value)} mg/stroke.")
            hypotheses.add(
                "احتمال أن الأسطوانة $cylinder تحتاج تعويضاً إضافياً: بخاخ أو ضغط ميكانيكي أو ضبط صمامات أو توصيل كهربائي — غير محسوم."
            )
            tests.add("قارن تصحيح الأسطوانة $cylinder بحد MAN الموثق لهذا المحرك.")
            tests.add("اختبار راجع البخاخات، وفحص خلوص الصمامات وفيشة البخاخ.")
        }
        if (data.compressionDeltasRpm.size > 1) {
            val spread = data.compressionDeltasRpm.max() - data.compressionDeltasRpm.min()
            observations.add("فروق الضغط النسبي: ${data.compressionDeltasRpm.joinToString("، ") { f(it) }} RPM (المدى ${f(spread)}).")
            limitations.add("اختبار الضغط النسبي مقارنة بين الأسطوانات ولا يقيس قيمة الضغط ولا أداء البخاخ.")
        }
        data.coolantCelsius?.let {
            observations.add("حرارة سائل التبريد أثناء القراءة: ${f(it)} °C.")
            hypotheses.add("إن لم تبلغ الحرارة قيمة التشغيل الموثقة بعد قيادة كافية فاحتمال خلل ثرموستات أو حساس حرارة.")
            tests.add("أعد قراءة التصحيحات عند حرارة التشغيل الموثقة وقارن حساس الحرارة بقياس مستقل.")
        }
        return FuelAssessment(observations, hypotheses, tests, limitations)
    }
}
