package com.example.core.model

import kotlinx.serialization.Serializable

@Serializable
data class KnowledgePackCoverage(
    val trucksCount: Int,
    val enginesCount: Int,
    val controlUnitsCount: Int,
    val connectorsCount: Int,
    val pinsCount: Int,
    val sensorsCount: Int,
    val faultCodesCount: Int,
    val diagnosticRulesCount: Int,
    val diagnosticTreesCount: Int,
    val symptomsCount: Int,
    val diagramsCount: Int
)

@Serializable
data class KnowledgePackManifest(
    val packId: String,
    val schemaVersion: String,
    val version: String,
    val manufacturer: String,
    val titleAr: String,
    val createdAt: String,
    val coverage: KnowledgePackCoverage,
    val sha256Checksums: Map<String, String> = emptyMap(),
    val sourceManifestIds: List<String> = emptyList()
)

@Serializable
data class KnowledgeBaseBundle(
    val manifest: KnowledgePackManifest,
    val sources: List<SourceReference> = emptyList(),
    val trucks: List<TruckModel> = emptyList(),
    val engines: List<EngineVariant> = emptyList(),
    val sensors: List<SensorSpec> = emptyList(),
    val controlUnits: List<ControlUnitVariant> = emptyList(),
    val connectors: List<ConnectorSpec> = emptyList(),
    val faultCodes: List<FaultCodeEntry> = emptyList(),
    val fmiDefinitions: List<FmiDefinition> = emptyList(),
    val diagnosticRules: List<DiagnosticRule> = emptyList(),
    val diagnosticTrees: List<DiagnosticTree> = emptyList(),
    val symptoms: List<SymptomGuide> = emptyList(),
    val diagrams: List<WiringDiagram> = emptyList(),
    val measurementSpecs: List<MeasurementSpec> = emptyList(),
    val assets: List<AssetMeta> = emptyList()
)

@Serializable
data class WorkshopTruckRecord(
    val id: String,
    val vin: String,
    val plateNumber: String,
    val internalFleetNumber: String,
    val truckModelId: String,
    val truckModelName: String,
    val productionYear: Int,
    val engineCode: String,
    val gearboxType: String,
    val emissionStandard: String,
    val ecuPartNumber: String,
    val odometerKm: Long,
    val operatingHours: Long,
    val photoUris: List<String> = emptyList(),
    val notes: String = "",
    val createdAtMillis: Long = 0L
)

@Serializable
data class MeasurementLogRecord(
    val stepTitle: String,
    val measuredValue: String,
    val unit: String,
    val resultStatus: String,
    val note: String = ""
)

@Serializable
data class DiagnosticSessionRecord(
    val id: String,
    val truckRecordId: String?,
    val truckLabel: String,
    val sessionDateMillis: Long,
    val faultsBefore: List<BatchFaultRow>,
    val faultsAfter: List<BatchFaultRow> = emptyList(),
    val symptomsText: String = "",
    val measurements: List<MeasurementLogRecord> = emptyList(),
    val photoUris: List<String> = emptyList(),
    val inspectionStepsDone: List<String> = emptyList(),
    val replacedParts: List<String> = emptyList(),
    val repairCostOptional: Double? = null,
    val technicianName: String = "",
    val repairOutcome: String = "قيد الفحص",
    val guidedTreeId: String? = null,
    val guidedCurrentNodeId: String? = null,
    val guidedVisitedNodeIds: List<String> = emptyList(),
    val isDraft: Boolean = true,
    val lifecycle: SessionLifecycle = SessionLifecycle.DRAFT,
    val revision: Long = 0,
    val notes: String = "",
    val selectedEcu: String = "",
    val structuredMeasurements: List<DiagnosticMeasurement> = emptyList()
)

@Serializable
enum class SessionLifecycle { DRAFT, COMMITTED, ARCHIVED }

@Serializable
enum class WorkshopNoteCategory {
    NEW_SENSOR,
    PART_PHOTO,
    TECHNICAL_NOTE,
    REPAIR_EXPERIENCE,
    FAULT_EXPLANATION,
    FIELD_MEASUREMENT,
    LOCAL_DIAGRAM,
    ECU_NOTE;

    fun labelAr(): String = when (this) {
        NEW_SENSOR -> "حساس ميداني"
        PART_PHOTO -> "صورة قطعة"
        TECHNICAL_NOTE -> "ملاحظة فنية"
        REPAIR_EXPERIENCE -> "تجربة إصلاح"
        FAULT_EXPLANATION -> "تفسير كود ميداني"
        FIELD_MEASUREMENT -> "قياسات ميدانية"
        LOCAL_DIAGRAM -> "مخطط محلي"
        ECU_NOTE -> "ملاحظة وحدة تحكم"
    }
}

/**
 * Strictly isolated from official OEM encyclopedia records.
 * Used by offline Case-Based Reasoning (CBR) without AI/LLM.
 */
@Serializable
data class WorkshopKnowledgeEntry(
    val id: String,
    val category: WorkshopNoteCategory,
    val title: String,
    val truckFamily: String,
    val engineCode: String,
    val moduleCode: String,
    val faultCodes: List<String>,
    val symptoms: List<String>,
    val fieldMeasurements: String,
    val rootCauseFound: String,
    val repairApplied: String,
    val photoUri: String? = null,
    val technicianName: String = "",
    val createdAtMillis: Long = 0L,
    val verificationStatus: VerificationStatus = VerificationStatus.VERIFIED_WORKSHOP,
    val fmis: List<Int> = emptyList(),
    /** null = outcome of the repair was never confirmed. */
    val repairSuccessful: Boolean? = null
)

@Serializable
data class TechnicalDocumentRecord(
    val id: String,
    val title: String,
    val documentType: String, // PDF, JSON, CSV, DBC, ZIP
    val localPath: String,
    val pageCount: Int = 0,
    val truckFamilyTag: String = "",
    val moduleTag: String = "",
    val importedAtMillis: Long = 0L,
    val sha256: String = ""
)

@Serializable
data class FullBackupArchive(
    val schemaVersion: String = "1.0.0",
    val exportedAtMillis: Long,
    val trucks: List<WorkshopTruckRecord>,
    val sessions: List<DiagnosticSessionRecord>,
    val workshopNotes: List<WorkshopKnowledgeEntry>,
    val documents: List<TechnicalDocumentRecord> = emptyList(),
    val preferences: Map<String, String> = emptyMap()
)
