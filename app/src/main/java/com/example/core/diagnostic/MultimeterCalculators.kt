package com.example.core.diagnostic

import com.example.core.model.CalibrationPoint
import kotlin.math.abs

/**
 * Section 14: Offline deterministic electrical engineering calculators for Multimeter Academy.
 * NTC and Pressure calculators operate strictly on provided verified calibration tables.
 */
object MultimeterCalculators {

    data class OhmsLawResult(
        val voltageV: Double,
        val currentA: Double,
        val resistanceOhm: Double,
        val powerWatt: Double
    )

    fun calculateOhmsLaw(voltageV: Double?, currentA: Double?, resistanceOhm: Double?): OhmsLawResult? {
        return when {
            voltageV != null && resistanceOhm != null && resistanceOhm > 0.0 -> {
                val i = voltageV / resistanceOhm
                OhmsLawResult(voltageV, i, resistanceOhm, voltageV * i)
            }
            voltageV != null && currentA != null && currentA > 0.0 -> {
                val r = voltageV / currentA
                OhmsLawResult(voltageV, currentA, r, voltageV * currentA)
            }
            currentA != null && resistanceOhm != null && currentA >= 0.0 && resistanceOhm >= 0.0 -> {
                val v = currentA * resistanceOhm
                OhmsLawResult(v, currentA, resistanceOhm, v * currentA)
            }
            else -> null
        }
    }

    data class VoltageDropResult(
        val dropVolts: Double,
        val dropPercent: Double,
        val evaluationAr: String,
        val isAcceptable: Boolean
    )

    fun calculateVoltageDrop(sourceVoltageV: Double, loadVoltageV: Double, isGroundCircuit: Boolean = false): VoltageDropResult? {
        if (sourceVoltageV <= 0.0) return null
        val drop = sourceVoltageV - loadVoltageV
        val pct = (drop / sourceVoltageV) * 100.0
        val maxAllowedV = if (isGroundCircuit) 0.2 else 0.5
        val acceptable = drop in 0.0..maxAllowedV
        val eval = when {
            drop < 0.0 -> "قيمة غير منطقية: جهد الحمل أعلى من جهد المصدر، راجع موضع المجسات."
            isGroundCircuit && drop <= 0.2 -> "سليم: هبوط جهد الأرضي ضمن الحد المقبول (≤ 0.2V)."
            !isGroundCircuit && drop <= 0.5 -> "سليم: هبوط جهد التغذية ضمن الحد المقبول لنظام 24V (≤ 0.5V)."
            drop <= 1.5 -> "تحذير: مقاومة عالية في الضفيرة أو تآكل في الفيشة أو نقطة الأرضي."
            else -> "خلل حرج: هبوط جهد مرتفع جداً يمنع عمل الوحدة أو المشغل بشكل صحيح."
        }
        return VoltageDropResult(drop, pct, eval, acceptable)
    }

    data class FrequencyResult(
        val frequencyHz: Double,
        val periodMs: Double,
        val pulseHighMs: Double?
    )

    fun calculateFrequency(frequencyHz: Double?, periodMs: Double?, dutyCyclePercent: Double?): FrequencyResult? {
        val freq = when {
            frequencyHz != null && frequencyHz > 0.0 -> frequencyHz
            periodMs != null && periodMs > 0.0 -> 1000.0 / periodMs
            else -> return null
        }
        val period = 1000.0 / freq
        val highMs = dutyCyclePercent?.takeIf { it in 0.0..100.0 }?.let { period * (it / 100.0) }
        return FrequencyResult(freq, period, highMs)
    }

    fun convertPressure(value: Double, fromUnit: String): Map<String, Double> {
        val bar = when (fromUnit.lowercase()) {
            "bar" -> value
            "kpa" -> value / 100.0
            "mpa" -> value * 10.0
            "psi" -> value * 0.0689476
            else -> value
        }
        return linkedMapOf(
            "bar" to bar,
            "kPa" to bar * 100.0,
            "MPa" to bar / 10.0,
            "psi" to bar * 14.5038
        )
    }

    /**
     * Interpolates temperature from measured NTC resistance ONLY using a provided documented calibration curve.
     */
    fun interpolateNtcTemperature(
        measuredOhm: Double,
        calibrationCurve: List<CalibrationPoint>
    ): Double? {
        if (calibrationCurve.size < 2 || measuredOhm <= 0.0) return null
        // Curve inputValue = Temp (°C), outputValue = Resistance (Ohm)
        val sortedByOhm = calibrationCurve.sortedBy { it.outputValue }
        if (measuredOhm < sortedByOhm.first().outputValue || measuredOhm > sortedByOhm.last().outputValue) {
            return null // Outside documented calibration domain
        }
        for (i in 0 until sortedByOhm.lastIndex) {
            val low = sortedByOhm[i]
            val high = sortedByOhm[i + 1]
            if (measuredOhm in low.outputValue..high.outputValue) {
                val span = high.outputValue - low.outputValue
                if (abs(span) < 1e-6) return low.inputValue
                val ratio = (measuredOhm - low.outputValue) / span
                return low.inputValue + ratio * (high.inputValue - low.inputValue)
            }
        }
        return null
    }

    /**
     * Converts voltage to pressure ONLY using a verified linear transfer function (vMin..vMax -> pMin..pMax).
     */
    fun convertVoltageToPressureLinear(
        measuredVolt: Double,
        vMin: Double,
        vMax: Double,
        pMinBar: Double,
        pMaxBar: Double
    ): Double? {
        if (vMax <= vMin || measuredVolt < vMin - 0.1 || measuredVolt > vMax + 0.1) return null
        val clamped = measuredVolt.coerceIn(vMin, vMax)
        val ratio = (clamped - vMin) / (vMax - vMin)
        return pMinBar + ratio * (pMaxBar - pMinBar)
    }
}
