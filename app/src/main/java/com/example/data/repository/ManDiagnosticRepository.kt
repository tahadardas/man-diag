package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.core.ai.DiagnosticContext
import com.example.core.ai.OfflineStubVehicleTransport
import com.example.core.ai.VehicleDiagnosticTransport
import com.example.core.common.TextNormalizer
import com.example.core.diagnostic.FaultCatalogIndex
import com.example.core.diagnostic.RuleBasedDiagnosticProvider
import com.example.core.model.FaultCodeEntry
import com.example.core.model.BatchFaultRow
import com.example.core.model.DataCoverageSummary
import com.example.core.model.DiagnosticAnalysisResult
import com.example.core.model.DiagnosticSessionRecord
import com.example.core.model.DiagnosticMeasurement
import com.example.core.model.SessionLifecycle
import com.example.core.session.SessionStore
import com.example.core.model.FullBackupArchive
import com.example.core.model.KnowledgeBaseBundle
import com.example.core.model.KnowledgePackCoverage
import com.example.core.model.KnowledgePackManifest
import com.example.core.model.MeasurementLogRecord
import com.example.core.model.TechnicalDocumentRecord
import com.example.core.model.WorkshopKnowledgeEntry
import com.example.core.model.WorkshopNoteCategory
import com.example.core.model.WorkshopTruckRecord
import com.example.core.search.GlobalSearchEngine
import com.example.core.search.GlobalSearchResponse
import com.example.core.validation.KnowledgeBaseValidator
import com.example.core.validation.ValidationReport
import com.example.data.local.AppPreferencesStore
import com.example.data.local.DiagnosticSessionEntity
import com.example.data.local.InstalledPackEntity
import com.example.data.local.KbSearchFtsEntity
import com.example.data.local.ManDiagnosticDatabase
import com.example.data.local.UserPreferences
import com.example.data.local.WorkshopKnowledgeEntity
import com.example.data.local.WorkshopTruckEntity
import com.example.data.ocr.OcrExtractionResult
import com.example.data.ocr.OfflineFaultOcrService
import com.example.data.pack.KnowledgePackManager
import com.example.data.pack.PackImportOutcome
import com.example.data.report.DiagnosticReportExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ManDiagnosticRepository(private val context: Context) : SessionStore {

    private val database = ManDiagnosticDatabase.getInstance(context)
    private val dao = database.dao()
    val preferencesStore = AppPreferencesStore(context)
    val packManager = KnowledgePackManager(context, dao)
    val reportExporter = DiagnosticReportExporter(context)
    val vehicleTransport: VehicleDiagnosticTransport = OfflineStubVehicleTransport()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val emptyManifest = KnowledgePackManifest(
        packId = "loading",
        schemaVersion = "1.0.0",
        version = "1.0.0",
        manufacturer = "MAN",
        titleAr = "جاري تحميل قاعدة المعرفة…",
        createdAt = "",
        coverage = KnowledgePackCoverage(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
    )

    private val _knowledgeBase = MutableStateFlow(KnowledgeBaseBundle(manifest = emptyManifest))
    val knowledgeBase: StateFlow<KnowledgeBaseBundle> = _knowledgeBase.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private val _validationReport = MutableStateFlow<ValidationReport?>(null)
    val validationReport: StateFlow<ValidationReport?> = _validationReport.asStateFlow()

    private val _cachedWorkshopNotes = MutableStateFlow<List<WorkshopKnowledgeEntry>>(emptyList())

    val diagnosticEngine = RuleBasedDiagnosticProvider(
        faultCatalog = { _knowledgeBase.value.faultCodes },
        rulesCatalog = { _knowledgeBase.value.diagnosticRules },
        sensorsCatalog = { _knowledgeBase.value.sensors },
        diagramsCatalog = { _knowledgeBase.value.diagrams },
        workshopCasesCatalog = { _cachedWorkshopNotes.value },
        sourcesCatalog = { _knowledgeBase.value.sources },
        specsCatalog = { _knowledgeBase.value.measurementSpecs },
        indexProvider = { faultIndex() }
    )

    @Volatile
    private var cachedIndex: Pair<List<FaultCodeEntry>, FaultCatalogIndex>? = null

    /** Built once per catalog so that lookups stay constant-time with large knowledge bases. */
    fun faultIndex(): FaultCatalogIndex {
        val catalog = _knowledgeBase.value.faultCodes
        cachedIndex?.let { if (it.first === catalog) return it.second }
        return FaultCatalogIndex(catalog).also { cachedIndex = catalog to it }
    }

    val searchEngine = GlobalSearchEngine(
        bundleProvider = { _knowledgeBase.value },
        workshopNotesProvider = { _cachedWorkshopNotes.value }
    )

    val ocrService = OfflineFaultOcrService(
        context = context,
        catalogProvider = { _knowledgeBase.value.faultCodes }
    )

    val preferencesFlow: Flow<UserPreferences> = preferencesStore.preferencesFlow

    val workshopTrucksFlow: Flow<List<WorkshopTruckRecord>> =
        dao.observeAllTrucks().map { list -> list.map { it.toDomain() } }

    val diagnosticSessionsFlow: Flow<List<DiagnosticSessionRecord>> =
        dao.observeAllSessions().map { list -> list.map { it.toDomain() } }

    val workshopNotesFlow: Flow<List<WorkshopKnowledgeEntry>> =
        dao.observeAllWorkshopNotes().map { list ->
            val domain = list.map { it.toDomain() }
            _cachedWorkshopNotes.value = domain
            domain
        }

    val technicalDocumentsFlow: Flow<List<TechnicalDocumentRecord>> =
        dao.observeAllDocuments().map { list ->
            list.map {
                TechnicalDocumentRecord(
                    id = it.id,
                    title = it.title,
                    documentType = it.documentType,
                    localPath = it.localPath,
                    pageCount = it.pageCount,
                    truckFamilyTag = it.truckFamilyTag,
                    moduleTag = it.moduleTag,
                    importedAtMillis = it.importedAtMillis,
                    sha256 = it.sha256
                )
            }
        }

    val installedPacksFlow: Flow<List<InstalledPackEntity>> = dao.observeInstalledPacks()

    suspend fun initializeOfflineKnowledgeBase() = withContext(Dispatchers.IO) {
        if (_isLoaded.value) return@withContext
        val activeBundle = packManager.loadEffectiveKnowledgeBase()
        _knowledgeBase.value = activeBundle
        _validationReport.value = KnowledgeBaseValidator.validateBundle(activeBundle)
        _cachedWorkshopNotes.value = dao.getAllWorkshopNotesOnce().map { it.toDomain() }
        rebuildSqliteFtsIndex(activeBundle)
        _isLoaded.value = true
    }

    private suspend fun rebuildSqliteFtsIndex(bundle: KnowledgeBaseBundle) {
        val entries = mutableListOf<KbSearchFtsEntity>()
        bundle.faultCodes.forEach { fc ->
            entries.add(
                KbSearchFtsEntity(
                    entityId = fc.id,
                    entityType = "FAULT_CODE",
                    primaryCode = fc.key.code,
                    titleAr = fc.titleAr,
                    subtitle = "${fc.issuingModuleCode} ${fc.titleEn}",
                    searchableTokens = TextNormalizer.normalizeForSearch(
                        "${fc.issuingModuleCode} ${fc.key.code} ${fc.titleAr} ${fc.titleEn} ${fc.descriptionAr}"
                    )
                )
            )
        }
        bundle.sensors.forEach { s ->
            entries.add(
                KbSearchFtsEntity(
                    entityId = s.id,
                    entityType = "SENSOR",
                    primaryCode = s.manOemPartNumbers.firstOrNull().orEmpty(),
                    titleAr = s.nameAr,
                    subtitle = "${s.nameEn} | ${s.nameDe}",
                    searchableTokens = TextNormalizer.normalizeForSearch(
                        "${s.nameAr} ${s.nameEn} ${s.nameDe} ${s.manOemPartNumbers.joinToString(" ")} ${s.manufacturerPartNumbers.joinToString(" ")}"
                    )
                )
            )
        }
        bundle.controlUnits.forEach { ecu ->
            entries.add(
                KbSearchFtsEntity(
                    entityId = ecu.id,
                    entityType = "CONTROL_UNIT",
                    primaryCode = ecu.code,
                    titleAr = ecu.officialNameAr,
                    subtitle = ecu.officialNameEn,
                    searchableTokens = TextNormalizer.normalizeForSearch(
                        "${ecu.code} ${ecu.officialNameAr} ${ecu.officialNameEn} ${ecu.officialNameDe} ${ecu.manOemPartNumbers.joinToString(" ")}"
                    )
                )
            )
        }
        dao.rebuildSearchIndex(entries)
    }

    suspend fun searchGlobal(query: String): GlobalSearchResponse = withContext(Dispatchers.Default) {
        searchEngine.searchDetailed(query)
    }

    suspend fun analyzeFaults(context: DiagnosticContext): DiagnosticAnalysisResult =
        withContext(Dispatchers.Default) {
            diagnosticEngine.analyze(context)
        }

    suspend fun extractCodesFromImage(uri: Uri, defaultModule: String = "EDC"): OcrExtractionResult =
        ocrService.extractFromImageUri(uri, defaultModule)

    // Truck Records CRUD
    suspend fun saveTruck(record: WorkshopTruckRecord) = withContext(Dispatchers.IO) {
        dao.upsertTruck(record.toEntity())
    }

    suspend fun deleteTruck(id: String) = withContext(Dispatchers.IO) {
        dao.deleteTruck(id)
    }

    // Diagnostic Sessions CRUD (Auto-draft + History)
    suspend fun saveSession(session: DiagnosticSessionRecord) = withContext(Dispatchers.IO) {
        dao.upsertSession(session.toEntity())
    }

    suspend fun getLatestDraftSession(): DiagnosticSessionRecord? = withContext(Dispatchers.IO) {
        dao.getLatestDraftSession()?.toDomain()
    }

    override suspend fun latestDraft(truckId: String?): DiagnosticSessionRecord? = withContext(Dispatchers.IO) {
        dao.getLatestDraftForTruck(truckId)?.toDomain()
    }

    override suspend fun saveIfNewer(record: DiagnosticSessionRecord): Boolean = withContext(Dispatchers.IO) {
        dao.saveSessionIfNewer(record.toEntity())
    }

    suspend fun deleteSession(id: String) = withContext(Dispatchers.IO) {
        dao.deleteSession(id)
    }

    // Workshop Knowledge Base CRUD
    suspend fun saveWorkshopNote(note: WorkshopKnowledgeEntry) = withContext(Dispatchers.IO) {
        dao.upsertWorkshopNote(note.toEntity())
    }

    suspend fun deleteWorkshopNote(id: String) = withContext(Dispatchers.IO) {
        dao.deleteWorkshopNote(id)
    }

    // Documents
    suspend fun deleteDocument(id: String) = withContext(Dispatchers.IO) {
        dao.deleteDocument(id)
    }

    // Knowledge Pack Import
    suspend fun importKnowledgeFile(uri: Uri, displayName: String): PackImportOutcome {
        val outcome = packManager.importFileViaSaf(uri, displayName, _knowledgeBase.value)
        if (outcome.success && outcome.importedBundle != null) {
            _knowledgeBase.value = outcome.importedBundle
            _validationReport.value = KnowledgeBaseValidator.validateBundle(outcome.importedBundle)
            rebuildSqliteFtsIndex(outcome.importedBundle)
        }
        return outcome
    }

    // Atomic Backup Export & Restore
    suspend fun createBackupFile(): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val backup = FullBackupArchive(
                exportedAtMillis = System.currentTimeMillis(),
                trucks = dao.getAllTrucksOnce().map { it.toDomain() },
                sessions = dao.getAllSessionsOnce().map { it.toDomain() },
                workshopNotes = dao.getAllWorkshopNotesOnce().map { it.toDomain() }
            )
            val jsonStr = reportExporter.exportBackupToJsonString(backup)
            val backupDir = File(context.filesDir, "backups").apply { mkdirs() }
            val outFile = File(backupDir, "MAN_Diagnostic_Backup_${System.currentTimeMillis()}.json")
            outFile.writeText(jsonStr, Charsets.UTF_8)
            outFile
        }
    }

    suspend fun restoreBackupFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("تعذر فتح ملف النسخة الاحتياطية")
            val archive = reportExporter.parseBackupJson(raw).getOrThrow()
            dao.restoreFullBackupAtomically(
                trucks = archive.trucks.map { it.toEntity() },
                sessions = archive.sessions.map { it.toEntity() },
                notes = archive.workshopNotes.map { it.toEntity() }
            )
            "تمت الاستعادة بنجاح: ${archive.trucks.size} شاحنة، ${archive.sessions.size} جلسة تشخيص، ${archive.workshopNotes.size} ملاحظة ورشة."
        }
    }

    fun getCurrentCoverage(): DataCoverageSummary =
        KnowledgeBaseValidator.computeCoverage(_knowledgeBase.value)

    // Entity <-> Domain Mappers
    private fun WorkshopTruckRecord.toEntity() = WorkshopTruckEntity(
        id = id,
        vin = vin,
        plateNumber = plateNumber,
        internalFleetNumber = internalFleetNumber,
        truckModelId = truckModelId,
        truckModelName = truckModelName,
        productionYear = productionYear,
        engineCode = engineCode,
        gearboxType = gearboxType,
        emissionStandard = emissionStandard,
        ecuPartNumber = ecuPartNumber,
        odometerKm = odometerKm,
        operatingHours = operatingHours,
        photoUrisJson = json.encodeToString(photoUris),
        notes = notes,
        createdAtMillis = createdAtMillis
    )

    private fun WorkshopTruckEntity.toDomain() = WorkshopTruckRecord(
        id = id,
        vin = vin,
        plateNumber = plateNumber,
        internalFleetNumber = internalFleetNumber,
        truckModelId = truckModelId,
        truckModelName = truckModelName,
        productionYear = productionYear,
        engineCode = engineCode,
        gearboxType = gearboxType,
        emissionStandard = emissionStandard,
        ecuPartNumber = ecuPartNumber,
        odometerKm = odometerKm,
        operatingHours = operatingHours,
        photoUris = runCatching { json.decodeFromString<List<String>>(photoUrisJson) }.getOrDefault(emptyList()),
        notes = notes,
        createdAtMillis = createdAtMillis
    )

    private fun DiagnosticSessionRecord.toEntity() = DiagnosticSessionEntity(
        id = id,
        truckRecordId = truckRecordId,
        truckLabel = truckLabel,
        sessionDateMillis = sessionDateMillis,
        faultsBeforeJson = json.encodeToString(faultsBefore),
        faultsAfterJson = json.encodeToString(faultsAfter),
        symptomsText = symptomsText,
        measurementsJson = json.encodeToString(measurements),
        photoUrisJson = json.encodeToString(photoUris),
        inspectionStepsJson = json.encodeToString(inspectionStepsDone),
        replacedPartsJson = json.encodeToString(replacedParts),
        repairCostOptional = repairCostOptional,
        technicianName = technicianName,
        repairOutcome = repairOutcome,
        guidedTreeId = guidedTreeId,
        guidedCurrentNodeId = guidedCurrentNodeId,
        guidedVisitedNodesJson = json.encodeToString(guidedVisitedNodeIds),
        isDraft = isDraft,
        lifecycle = lifecycle.name,
        revision = revision,
        notes = notes,
        selectedEcu = selectedEcu,
        structuredMeasurementsJson = json.encodeToString(structuredMeasurements)
    )

    private fun DiagnosticSessionEntity.toDomain() = DiagnosticSessionRecord(
        id = id,
        truckRecordId = truckRecordId,
        truckLabel = truckLabel,
        sessionDateMillis = sessionDateMillis,
        faultsBefore = runCatching { json.decodeFromString<List<BatchFaultRow>>(faultsBeforeJson) }.getOrDefault(emptyList()),
        faultsAfter = runCatching { json.decodeFromString<List<BatchFaultRow>>(faultsAfterJson) }.getOrDefault(emptyList()),
        symptomsText = symptomsText,
        measurements = runCatching { json.decodeFromString<List<MeasurementLogRecord>>(measurementsJson) }.getOrDefault(emptyList()),
        photoUris = runCatching { json.decodeFromString<List<String>>(photoUrisJson) }.getOrDefault(emptyList()),
        inspectionStepsDone = runCatching { json.decodeFromString<List<String>>(inspectionStepsJson) }.getOrDefault(emptyList()),
        replacedParts = runCatching { json.decodeFromString<List<String>>(replacedPartsJson) }.getOrDefault(emptyList()),
        repairCostOptional = repairCostOptional,
        technicianName = technicianName,
        repairOutcome = repairOutcome,
        guidedTreeId = guidedTreeId,
        guidedCurrentNodeId = guidedCurrentNodeId,
        guidedVisitedNodeIds = runCatching { json.decodeFromString<List<String>>(guidedVisitedNodesJson) }.getOrDefault(emptyList()),
        isDraft = isDraft,
        lifecycle = runCatching { SessionLifecycle.valueOf(lifecycle) }.getOrDefault(SessionLifecycle.DRAFT),
        revision = revision,
        notes = notes,
        selectedEcu = selectedEcu,
        structuredMeasurements = runCatching { json.decodeFromString<List<DiagnosticMeasurement>>(structuredMeasurementsJson) }.getOrDefault(emptyList())
    )

    private fun WorkshopKnowledgeEntry.toEntity() = WorkshopKnowledgeEntity(
        id = id,
        category = category.name,
        title = title,
        truckFamily = truckFamily,
        engineCode = engineCode,
        moduleCode = moduleCode,
        faultCodesJson = json.encodeToString(faultCodes),
        symptomsJson = json.encodeToString(symptoms),
        fieldMeasurements = fieldMeasurements,
        rootCauseFound = rootCauseFound,
        repairApplied = repairApplied,
        photoUri = photoUri,
        technicianName = technicianName,
        createdAtMillis = createdAtMillis
    )

    private fun WorkshopKnowledgeEntity.toDomain() = WorkshopKnowledgeEntry(
        id = id,
        category = runCatching { WorkshopNoteCategory.valueOf(category) }.getOrDefault(WorkshopNoteCategory.TECHNICAL_NOTE),
        title = title,
        truckFamily = truckFamily,
        engineCode = engineCode,
        moduleCode = moduleCode,
        faultCodes = runCatching { json.decodeFromString<List<String>>(faultCodesJson) }.getOrDefault(emptyList()),
        symptoms = runCatching { json.decodeFromString<List<String>>(symptomsJson) }.getOrDefault(emptyList()),
        fieldMeasurements = fieldMeasurements,
        rootCauseFound = rootCauseFound,
        repairApplied = repairApplied,
        photoUri = photoUri,
        technicianName = technicianName,
        createdAtMillis = createdAtMillis
    )
}
