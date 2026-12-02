package com.example.hardening

import com.example.core.model.FaultCodeEntry
import com.example.core.model.FaultCodeKey
import com.example.core.model.FaultCodeSystem
import com.example.core.model.FaultSeverity
import com.example.core.model.VerificationStatus

fun fault(
    module: String,
    code: String,
    fmi: Int? = null,
    system: FaultCodeSystem = FaultCodeSystem.MAN_MANUFACTURER,
    variant: String = module,
    engine: String = "ALL",
    generation: String = "ALL",
    sw: String = "ALL",
    title: String = "$module $code",
    severity: FaultSeverity = FaultSeverity.MEDIUM,
    sensors: List<String> = emptyList()
) = FaultCodeEntry(
    id = "t_${module}_${variant}_${code}_${fmi}_${system}_${engine}",
    key = FaultCodeKey("MAN", generation, engine, variant, system, code, fmi, sw),
    issuingModuleCode = module,
    titleAr = title, titleEn = title, descriptionAr = "desc $title",
    severity = severity,
    symptomsAr = emptyList(), possibleCausesAr = emptyList(), relatedSensorIds = sensors,
    relatedComponentNamesAr = emptyList(), relatedDiagramIds = emptyList(),
    diagnosticStepsAr = listOf("step1", "step2"), expectedValuesAr = listOf("ev"),
    possibleRepairsAr = emptyList(), postRepairVerificationAr = emptyList(), relatedFaultCodes = emptyList(),
    verificationStatus = VerificationStatus.REFERENCE_ONLY
)
