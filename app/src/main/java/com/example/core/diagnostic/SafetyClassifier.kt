package com.example.core.diagnostic

import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultSeverity
import com.example.core.model.SafetyPriority

/**
 * Safety priority is independent of diagnostic confidence: a brake fault must lead the
 * action plan even when its root cause is still only a weak hypothesis.
 */
object SafetyClassifier {
    private val brakeSteeringFamilies = setOf("EBS", "ABS", "ESP", "EMOS", "ACC", "ADAS")
    // SAE J1939 SPN 100 = engine oil pressure; MAN EDC 03779 = HP leakage via quantity compensation.
    private val criticalCodes = setOf("100", "3779")

    fun classify(entry: FaultCodeEntry): SafetyPriority {
        val family = ModuleAliasRegistry.resolveOrPreserve(entry.key.moduleVariant.ifBlank { entry.issuingModuleCode }).family
        val canon = FaultMatcher.canonicalCode(entry.key.code)
        return when {
            family in brakeSteeringFamilies -> SafetyPriority.CRITICAL_SAFETY
            canon in criticalCodes && family == "EDC" -> SafetyPriority.CRITICAL_SAFETY
            entry.severity == FaultSeverity.CRITICAL -> SafetyPriority.CRITICAL_SAFETY
            entry.severity == FaultSeverity.HIGH -> SafetyPriority.ELEVATED
            else -> SafetyPriority.NORMAL
        }
    }
}
