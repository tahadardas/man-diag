package com.example.core.model

import kotlinx.serialization.Serializable

@Serializable
data class SensorPinInfo(
    val pinNumber: String,
    val functionAr: String?,
    val functionEn: String?,
    val supplyVoltage: String? = null,
    val groundType: String? = null,
    val signalType: String? = null,
    val ecuCorrespondingPin: String? = null,
    val wireColor: String? = null,
    val verificationStatus: VerificationStatus = VerificationStatus.MISSING
)

@Serializable
data class CalibrationPoint(
    val inputValue: Double,
    val inputUnit: String,
    val outputValue: Double,
    val outputUnit: String,
    val tolerance: String? = null
)

@Serializable
data class SensorSpec(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val nameDe: String,
    val categoryAr: String,
    val manOemPartNumbers: List<String>,
    val manufacturerName: String,
    val manufacturerPartNumbers: List<String>,
    val sensorType: SensorType,
    val functionAr: String,
    val compatibleEngineIds: List<String>,
    val compatibleTruckIds: List<String>,
    val locationAr: String,
    val connectorPinCount: Int?,
    val connectorViewNoteAr: String,
    val pins: List<SensorPinInfo>,
    val supplyVoltageAr: String?,
    val groundTypeAr: String?,
    val signalTypeAr: String?,
    val expectedWaveformAr: String?,
    val normalRangeAr: String?,
    val resistanceCheckAllowed: Boolean,
    val resistanceSpecAr: String?,
    val engineOffValuesAr: String?,
    val engineIdleValuesAr: String?,
    val underLoadValuesAr: String?,
    val correspondingEcuModuleId: String?,
    val correspondingEcuPinsAr: String?,
    val wireColorsAr: String?,
    val failureSymptomsAr: List<String>,
    val relatedFaultCodes: List<String>,
    val multimeterTestProcedureAr: List<String>,
    val oscilloscopeTestProcedureAr: List<String>,
    val benchTestProcedureAr: List<String>,
    val harnessVerificationAr: List<String>,
    val testProhibitionsAr: List<String>,
    val calibrationCurve: List<CalibrationPoint> = emptyList(),
    val assetId: String? = null,
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY
)

@Serializable
data class PinSpec(
    val id: String,
    val moduleVariantId: String? = null,
    val connectorId: String? = null,
    val pinNumber: String? = null,
    val row: Int = 0,
    val col: Int = 0,
    val connectorView: ConnectorViewType? = null,
    val functionAr: String? = null,
    val functionEn: String? = null,
    val signalType: String? = null,
    val direction: SignalDirection? = null,
    val wireColor: String? = null,
    val wireNumber: String? = null,
    val expectedVoltageAr: String? = null,
    val measurementConditionAr: String? = null,
    val referencePointAr: String? = null,
    val ignitionStateAr: String? = null,
    val engineStateAr: String? = null,
    val connectorStateAr: String? = null,
    val connectedComponentId: String? = null,
    val connectedPinId: String? = null,
    val fuseOrRelay: String? = null,
    val relatedFaultCodes: List<String> = emptyList(),
    val multimeterCheckStepsAr: List<String> = emptyList(),
    val measurementSpecIds: List<String> = emptyList(),
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.MISSING
)

@Serializable
data class ConnectorSpec(
    val id: String,
    val moduleVariantId: String,
    val name: String, // e.g. "Connector A (X1550)", "Connector B"
    val roleAr: String,
    val pinCount: Int,
    val rows: Int,
    val cols: Int,
    val defaultView: ConnectorViewType = ConnectorViewType.MATING_FACE,
    val lockOrientationAr: String,
    val numberingNoteAr: String,
    val pins: List<PinSpec>,
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY
)

@Serializable
data class EcuTestStep(
    val stepNumber: Int,
    val titleAr: String,
    val categoryAr: String, // Visual, Fuse, Relay, Term 30, Term 15, Term 31, Voltage Drop, CAN, etc.
    val measurementLocationAr: String,
    val requiredConnector: String,
    val pinNumber: String?,
    val blackProbeLocationAr: String,
    val redProbeLocationAr: String,
    val multimeterModeAr: String,
    val ignitionStateAr: String,
    val engineStateAr: String,
    val connectorStateAr: String, // متصل / مفصول
    val expectedValueAr: String,
    val passResultAr: String,
    val failResultAr: String,
    val nextCheckAr: String,
    val safetyWarningsAr: List<String>,
    val isPoweredResistanceProhibited: Boolean = false,
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY
)

@Serializable
data class ControlUnitVariant(
    val id: String,
    val code: String, // EDC7C32, EDC17CV42, FFR, ZBR2, PTM, EBS5, ECAS, TCU, DCU
    val officialNameAr: String,
    val officialNameEn: String,
    val officialNameDe: String,
    val roleAr: String,
    val manufacturer: String,
    val manOemPartNumbers: List<String>,
    val supplierPartNumbers: List<String>,
    val hardwareVersion: String? = null,
    val softwareVersion: String? = null,
    val truckLocationAr: String,
    val compatibleTruckGenerations: List<String>,
    val compatibleEngineIds: List<String>,
    val connectorIds: List<String>,
    val protocols: List<String>,
    val powerSupplyLinesAr: List<String>,
    val groundLinesAr: List<String>,
    val canLinesAr: List<String>,
    val connectedSensorIds: List<String>,
    val connectedActuatorsAr: List<String>,
    val fusesAndRelaysAr: List<String>,
    val relatedFaultCodes: List<String>,
    val commonFaultsAr: List<String>,
    val testSteps: List<EcuTestStep>,
    val safetySystemWarningAr: String? = null,
    val diagramIds: List<String> = emptyList(),
    val similarAliasesNoteAr: String? = null,
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.UNVERIFIED
)
