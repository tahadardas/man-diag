package com.example.core.model

import kotlinx.serialization.Serializable

@Serializable
data class TruckModel(
    val id: String,
    val family: String, // F90, F2000, M2000, L2000, TGA, TGL, TGM, TGS, TGX, NTG
    val nameAr: String,
    val nameEn: String,
    val generation: String,
    val productionYears: String,
    val chassisTypes: List<String>,
    val compatibleEngineIds: List<String>,
    val gearboxTypes: List<String>,
    val emissionStandards: List<String>,
    val compatibleModuleIds: List<String>,
    val availableDiagramIds: List<String>,
    val documentedKnownFaultsAr: List<String>,
    val notesAr: String,
    val assetId: String? = null,
    val priorityRank: Int = 10,
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.VERIFIED_OEM
)

@Serializable
data class EngineVariant(
    val id: String,
    val familyCode: String, // D2066, D2676, D0836, etc.
    val fullCode: String,   // e.g. D2066 LF36 / D2676 LF07
    val nameAr: String,
    val nameEn: String,
    val displacementCc: Int?,
    val cylinders: Int,
    val boreStrokeMm: String? = null,
    val horsepowerRange: String,
    val torqueNmRange: String,
    val injectionSystemAr: String,
    val injectionSystemEn: String,
    val compatibleEcuIds: List<String>,
    val emissionStandards: List<String>,
    val fuelSystemAr: String,
    val turboSystemAr: String,
    val coolingSystemAr: String,
    val lubricationSystemAr: String,
    val sensorIds: List<String>,
    val actuatorNamesAr: List<String>,
    val measurementSpecIds: List<String>,
    val diagramIds: List<String>,
    val relatedFaultCodes: List<String>,
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.VERIFIED_OEM
)

@Serializable
data class MeasurementSpec(
    val id: String,
    val titleAr: String,
    val titleEn: String,
    val parameter: String, // Voltage, Resistance, Pressure, Frequency, DutyCycle
    val conditionAr: String, // Ignition ON / Idle / Full Load / Engine OFF
    val minExpected: Double? = null,
    val maxExpected: Double? = null,
    val unit: String,
    val referencePointAr: String? = null,
    val safetyWarningAr: String? = null,
    val applicableEngineIds: List<String> = emptyList(),
    val applicableModuleIds: List<String> = emptyList(),
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY,
    val conditionId: String? = null
)
