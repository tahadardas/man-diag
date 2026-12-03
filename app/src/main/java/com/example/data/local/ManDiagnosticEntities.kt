package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "workshop_trucks",
    indices = [
        Index(value = ["vin"]),
        Index(value = ["plateNumber"]),
        Index(value = ["truckModelId"])
    ]
)
data class WorkshopTruckEntity(
    @PrimaryKey val id: String,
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
    val photoUrisJson: String,
    val notes: String,
    val createdAtMillis: Long
)

@Entity(
    tableName = "diagnostic_sessions",
    indices = [
        Index(value = ["truckRecordId"]),
        Index(value = ["sessionDateMillis"]),
        Index(value = ["isDraft"])
    ]
)
data class DiagnosticSessionEntity(
    @PrimaryKey val id: String,
    val truckRecordId: String?,
    val truckLabel: String,
    val sessionDateMillis: Long,
    val faultsBeforeJson: String,
    val faultsAfterJson: String,
    val symptomsText: String,
    val measurementsJson: String,
    val photoUrisJson: String,
    val inspectionStepsJson: String,
    val replacedPartsJson: String,
    val repairCostOptional: Double?,
    val technicianName: String,
    val repairOutcome: String,
    val guidedTreeId: String?,
    val guidedCurrentNodeId: String?,
    val guidedVisitedNodesJson: String,
    val isDraft: Boolean,
    @ColumnInfo(defaultValue = "DRAFT") val lifecycle: String = "DRAFT",
    @ColumnInfo(defaultValue = "0") val revision: Long = 0,
    @ColumnInfo(defaultValue = "") val notes: String = "",
    @ColumnInfo(defaultValue = "") val selectedEcu: String = "",
    @ColumnInfo(defaultValue = "[]") val structuredMeasurementsJson: String = "[]"
)

@Entity(
    tableName = "workshop_knowledge",
    indices = [
        Index(value = ["category"]),
        Index(value = ["truckFamily"]),
        Index(value = ["moduleCode"])
    ]
)
data class WorkshopKnowledgeEntity(
    @PrimaryKey val id: String,
    val category: String,
    val title: String,
    val truckFamily: String,
    val engineCode: String,
    val moduleCode: String,
    val faultCodesJson: String,
    val symptomsJson: String,
    val fieldMeasurements: String,
    val rootCauseFound: String,
    val repairApplied: String,
    val photoUri: String?,
    val technicianName: String,
    val createdAtMillis: Long
)

@Entity(
    tableName = "technical_documents",
    indices = [Index(value = ["documentType"]), Index(value = ["importedAtMillis"])]
)
data class TechnicalDocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val documentType: String,
    val localPath: String,
    val pageCount: Int,
    val truckFamilyTag: String,
    val moduleTag: String,
    val importedAtMillis: Long,
    val sha256: String
)

@Entity(tableName = "installed_knowledge_packs")
data class InstalledPackEntity(
    @PrimaryKey val packId: String,
    val version: String,
    val schemaVersion: String,
    val manufacturer: String,
    val titleAr: String,
    val installedAtMillis: Long,
    val localJsonPath: String,
    val sha256: String,
    val isActive: Boolean
)

/**
 * SQLite Full-Text Search (FTS4) virtual table for fast offline multilingual search indexing.
 */
@Fts4
@Entity(tableName = "kb_search_fts")
data class KbSearchFtsEntity(
    val entityId: String,
    val entityType: String,
    val primaryCode: String,
    val titleAr: String,
    val subtitle: String,
    val searchableTokens: String
)
