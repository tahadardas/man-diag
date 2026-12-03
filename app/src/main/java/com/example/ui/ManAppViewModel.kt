package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.DiagnosticContext
import com.example.core.diagnostic.FaultCatalogIndex
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.diagnostic.FaultCodeParser.forRow
import com.example.core.diagnostic.FaultCodeParser.withMatch
import com.example.core.model.FaultLookupContext
import com.example.core.model.BatchFaultRow
import com.example.core.model.DiagnosticAnalysisResult
import com.example.core.model.DiagnosticSessionRecord
import com.example.core.model.FaultStatus
import com.example.core.model.MeasurementLogRecord
import com.example.core.model.WorkshopKnowledgeEntry
import com.example.core.model.WorkshopTruckRecord
import com.example.core.search.GlobalSearchResponse
import com.example.data.local.UserPreferences
import com.example.data.ocr.OcrExtractionResult
import com.example.data.repository.ManDiagnosticRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.example.core.model.ParseResult
import com.example.core.backup.RestoreMode
import com.example.data.repository.PreparedRestore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.Job
import com.example.core.session.DiagnosticSessionCoordinator
import com.example.core.model.SessionLifecycle
import java.io.File
import java.util.UUID

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class ManAppViewModel(application: Application) : AndroidViewModel(application) {

    val repository = ManDiagnosticRepository(application.applicationContext)

    val knowledgeBase = repository.knowledgeBase
    val isLoaded = repository.isLoaded
    val validationReport = repository.validationReport

    val preferences = repository.preferencesFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences()
    )

    val workshopTrucks = repository.workshopTrucksFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val diagnosticSessions = repository.diagnosticSessionsFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val workshopNotes = repository.workshopNotesFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val technicalDocuments = repository.technicalDocumentsFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    val installedPacks = repository.installedPacksFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
    )

    // Global Search with debouncing (Section 32)
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _searchResponse = MutableStateFlow<GlobalSearchResponse?>(null)
    val searchResponse: StateFlow<GlobalSearchResponse?> = _searchResponse.asStateFlow()

    // Working diagnostic session: rows, measurements and truck binding live in the coordinator.
    private val coordinator = DiagnosticSessionCoordinator(repository, viewModelScope)

    private fun <T> sessionState(select: (DiagnosticSessionRecord) -> T): StateFlow<T> =
        coordinator.session.map(select).stateIn(viewModelScope, SharingStarted.Eagerly, select(coordinator.session.value))

    val batchRows: StateFlow<List<BatchFaultRow>> = sessionState { it.faultsBefore }
    val activeSessionId: StateFlow<String> = sessionState { it.id }
    val recordedMeasurements: StateFlow<Map<String, String>> =
        sessionState { s -> s.measurements.associate { it.stepTitle to it.measuredValue } }
    val activeSession: StateFlow<DiagnosticSessionRecord> = coordinator.session

    private val _analysisResult = MutableStateFlow<DiagnosticAnalysisResult?>(null)
    val analysisResult: StateFlow<DiagnosticAnalysisResult?> = _analysisResult.asStateFlow()
    private var analysisJob: Job? = null

    private val rows: List<BatchFaultRow> get() = coordinator.session.value.faultsBefore

    private val _ocrReviewResult = MutableStateFlow<OcrExtractionResult?>(null)
    val ocrReviewResult: StateFlow<OcrExtractionResult?> = _ocrReviewResult.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        viewModelScope.launch {
            repository.initializeOfflineKnowledgeBase()
            combine(repository.preferencesFlow, repository.workshopTrucksFlow) { prefs, trucks ->
                trucks.firstOrNull { it.id == prefs.selectedTruckRecordId } ?: trucks.firstOrNull()
            }.distinctUntilChangedBy { it?.id }.collect { truck ->
                val previous = coordinator.session.value.id
                coordinator.switchTruck(truck?.id, truck?.let { "${it.truckModelName} (${it.plateNumber})" } ?: "جلسة سريعة")
                if (coordinator.session.value.id != previous) {
                    analysisJob?.cancel()
                    _analysisResult.value = null
                    _isBusy.value = false
                }
                if (rows.isEmpty()) addEmptyBatchRow()
            }
        }

        viewModelScope.launch {
            _searchQuery
                .debounce(160L)
                .mapLatest { q -> if (q.isBlank()) null else repository.searchGlobal(q) }
                .collect { _searchResponse.value = it }
        }
    }

    /** Called when the app leaves the foreground so that nothing waits on the debounce timer. */
    fun flushSession() {
        viewModelScope.launch { coordinator.flush() }
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun updateSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { repository.preferencesStore.setDarkTheme(enabled) }
    }

    fun setArabicRtl(enabled: Boolean) {
        viewModelScope.launch { repository.preferencesStore.setArabicRtl(enabled) }
    }

    fun setSelectedTruckId(truckId: String?) {
        viewModelScope.launch { repository.preferencesStore.setSelectedTruckId(truckId) }
    }

    fun setTechnicianName(name: String) {
        viewModelScope.launch { repository.preferencesStore.setTechnicianName(name) }
    }

    fun setFontScale(scale: Float) {
        viewModelScope.launch { repository.preferencesStore.setFontScale(scale) }
    }

    fun getSelectedTruck(): WorkshopTruckRecord? {
        val id = preferences.value.selectedTruckRecordId ?: return workshopTrucks.value.firstOrNull()
        return workshopTrucks.value.firstOrNull { it.id == id } ?: workshopTrucks.value.firstOrNull()
    }

    /** The truck the working session belongs to, which analysis and reports must use. */
    private fun sessionTruck(): WorkshopTruckRecord? =
        coordinator.session.value.truckRecordId?.let { id -> workshopTrucks.value.firstOrNull { it.id == id } }

    fun lookupContext(): FaultLookupContext {
        val truck = sessionTruck()
        return FaultLookupContext(
            truckFamilyId = truck?.truckModelId,
            vehicleGenerationId = truck?.truckModelName,
            engineVariantId = truck?.engineCode,
            moduleVariantId = truck?.ecuPartNumber?.takeIf { it.uppercase().startsWith("EDC") },
            hardwarePartNumber = truck?.ecuPartNumber?.takeUnless { it.uppercase().startsWith("EDC") },
            vehicleVin = truck?.vin
        )
    }

    // Batch Fault Table Operations
    fun addEmptyBatchRow(moduleCode: String = "EDC") {
        val current = rows
        val nextSerial = (current.maxOfOrNull { it.serial } ?: 0) + 1
        coordinator.setRows(
            current + BatchFaultRow(rowId = UUID.randomUUID().toString(), serial = nextSerial, moduleCode = moduleCode)
        )
    }

    fun updateBatchRow(
        rowId: String,
        moduleCode: String? = null,
        rawCode: String? = null,
        fmi: Int? = null,
        clearFmi: Boolean = false,
        occurrenceCount: Int? = null,
        status: FaultStatus? = null,
        notes: String? = null
    ) {
        val index = repository.faultIndex()
        val updated = rows.map { row ->
            if (row.rowId != rowId) row
            else {
                val newMod = moduleCode ?: row.moduleCode
                val newCode = rawCode ?: row.rawCode
                val newFmi = if (clearFmi) null else (fmi ?: row.fmi)
                val edited = row.copy(
                    moduleCode = newMod,
                    rawCode = newCode,
                    fmi = newFmi,
                    occurrenceCount = occurrenceCount ?: row.occurrenceCount,
                    status = status ?: row.status,
                    notes = notes ?: row.notes,
                    canonicalCode = FaultCatalogIndex.canonicalCode(newCode)
                )
                if (newCode.isBlank()) edited.copy(matchedFaultId = null, severity = null, isUnknown = false, autoDescriptionAr = "", matchQuality = null)
                else edited.withMatch(index.lookup(newCode, newFmi, lookupContext().forRow(newMod, edited.codeSystem)))
            }
        }
        coordinator.setRows(recomputeDuplicates(updated))
    }

    fun removeBatchRow(rowId: String) {
        val filtered = rows.filterNot { it.rowId == rowId }.mapIndexed { idx, r -> r.copy(serial = idx + 1) }
        coordinator.setRows(recomputeDuplicates(filtered))
        if (rows.isEmpty()) addEmptyBatchRow()
    }

    fun clearBatchTable() {
        analysisJob?.cancel()
        _analysisResult.value = null
        _isBusy.value = false
        viewModelScope.launch {
            coordinator.startNew()
            addEmptyBatchRow()
        }
    }

    private val _parseReview = MutableStateFlow<ParseResult?>(null)
    /** Pasted tokens and lines that were not turned into codes; nothing is dropped silently. */
    val parseReview: StateFlow<ParseResult?> = _parseReview.asStateFlow()

    fun pasteBulkFaultText(rawText: String, defaultModule: String = "EDC") {
        val existing = rows.filter { it.rawCode.isNotBlank() }
        val result = FaultCodeParser.parse(
            rawText = rawText,
            faultCatalog = knowledgeBase.value.faultCodes,
            defaultModule = defaultModule,
            startSerial = existing.size + 1,
            context = lookupContext()
        )
        _parseReview.value = result.takeIf { it.needsReview.isNotEmpty() || it.unparsed.isNotEmpty() }
        if (result.rows.isNotEmpty()) coordinator.setRows(recomputeDuplicates(existing + result.rows))
        _statusBanner.value =
            "أُضيف ${result.rows.size} كود. بحاجة لمراجعة: ${result.needsReview.size}، أسطر غير مفسرة: ${result.unparsed.size}."
    }

    fun dismissParseReview() {
        _parseReview.value = null
    }

    fun runOcrOnImage(uri: Uri, defaultModule: String = "EDC") {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.extractCodesFromImage(uri, defaultModule)
            _ocrReviewResult.value = result
            _isBusy.value = false
            if (result.errorMessageAr != null) {
                _statusBanner.value = result.errorMessageAr
            }
        }
    }

    fun approveOcrCandidates(approvedRows: List<BatchFaultRow>) {
        val existing = rows.filter { it.rawCode.isNotBlank() }
        val reindexed = (existing + approvedRows).mapIndexed { idx, row -> row.copy(serial = idx + 1) }
        coordinator.setRows(recomputeDuplicates(reindexed))
        _ocrReviewResult.value = null
        _statusBanner.value = "تم اعتماد ${approvedRows.size} كود بعد المراجعة اليدوية."
    }

    fun dismissOcrReview() {
        _ocrReviewResult.value = null
    }

    fun recordMeasurementAndReanalyze(key: String, value: String) {
        coordinator.edit { s ->
            s.copy(measurements = s.measurements.filterNot { it.stepTitle == key } + MeasurementLogRecord(key, value, "", "مسجل"))
        }
        runMultiFaultAnalysis()
    }

    fun runMultiFaultAnalysis(symptoms: List<String> = emptyList()) {
        if (symptoms.isNotEmpty()) coordinator.edit { it.copy(symptomsText = symptoms.joinToString("\u000A")) }
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _isBusy.value = true
            val snapshot = coordinator.session.value
            val truck = sessionTruck()
            val ctx = DiagnosticContext(
                truckFamily = truck?.truckModelName,
                engineCode = truck?.engineCode,
                ecuVariantCode = truck?.ecuPartNumber?.takeIf { it.uppercase().startsWith("EDC") },
                lookup = lookupContext(),
                faults = snapshot.faultsBefore.filter { it.rawCode.isNotBlank() },
                symptoms = snapshot.symptomsText.lines().filter { it.isNotBlank() },
                measurements = snapshot.structuredMeasurements,
                recordedMeasurements = snapshot.measurements.associate { it.stepTitle to it.measuredValue }
            )
            val result = repository.analyzeFaults(ctx)
            // A result for a session that has since changed or moved to another truck is dropped.
            if (coordinator.isCurrent(snapshot)) _analysisResult.value = result
            _isBusy.value = false
        }
    }

    private fun recomputeDuplicates(rows: List<BatchFaultRow>): List<BatchFaultRow> {
        val seen = mutableSetOf<String>()
        return rows.map { row ->
            if (row.rawCode.isBlank()) row.copy(isDuplicate = false)
            else {
                val key = "${row.moduleCode.uppercase()}|${row.codeSystem}|${FaultCatalogIndex.canonicalCode(row.rawCode)}|${row.fmi ?: -1}"
                row.copy(isDuplicate = !seen.add(key))
            }
        }
    }

    fun commitActiveSessionToHistory(
        symptomsText: String,
        replacedPartsText: String,
        outcome: String,
        costOptional: Double?
    ) {
        viewModelScope.launch {
            val saved = coordinator.commit { s ->
                s.copy(
                    faultsBefore = s.faultsBefore.filter { it.rawCode.isNotBlank() },
                    symptomsText = symptomsText,
                    replacedParts = replacedPartsText.split(",", "،", "\u000A").map { it.trim() }.filter { it.isNotBlank() },
                    repairCostOptional = costOptional,
                    technicianName = preferences.value.technicianName,
                    repairOutcome = outcome.ifBlank { "تم الفحص" }
                )
            }
            if (saved != null) {
                _analysisResult.value = null
                addEmptyBatchRow()
                _statusBanner.value = "تم حفظ جلسة التشخيص نهائياً في سجل الورشة."
            } else {
                _statusBanner.value = "تعذر اعتماد الجلسة؛ لم يتم حذف أي بيانات."
            }
        }
    }

    fun saveGuidedSessionProgress(
        treeId: String,
        treeTitle: String,
        currentNodeId: String,
        visitedNodeIds: List<String>,
        measurements: List<MeasurementLogRecord>,
        conclusion: String?
    ) {
        val truck = getSelectedTruck()
        val faults = rows.filter { it.rawCode.isNotBlank() }
        viewModelScope.launch {
            val record = DiagnosticSessionRecord(
                id = "guided_${treeId}_${truck?.id ?: "gen"}",
                truckRecordId = truck?.id,
                truckLabel = truck?.let { "${it.truckModelName} (${it.plateNumber})" } ?: "تشخيص تفاعلي",
                sessionDateMillis = System.currentTimeMillis(),
                faultsBefore = faults,
                symptomsText = treeTitle,
                measurements = measurements,
                inspectionStepsDone = visitedNodeIds,
                technicianName = preferences.value.technicianName,
                repairOutcome = conclusion ?: "قيد الاستكمال (محفوظ)",
                guidedTreeId = treeId,
                guidedCurrentNodeId = currentNodeId,
                guidedVisitedNodeIds = visitedNodeIds,
                isDraft = conclusion == null,
                lifecycle = if (conclusion == null) SessionLifecycle.DRAFT else SessionLifecycle.COMMITTED,
                revision = System.currentTimeMillis()
            )
            // A finished guided run keeps its record; a later run is stored beside it.
            if (!repository.saveIfNewer(record)) repository.saveIfNewer(record.copy(id = "${record.id}_${record.revision}"))
            _statusBanner.value = "تم حفظ مرحلة التشخيص التفاعلي بنجاح ويمكن استئنافها لاحقاً."
        }
    }

    // Truck & Workshop Knowledge CRUD
    fun saveTruckRecord(record: WorkshopTruckRecord) {
        viewModelScope.launch {
            repository.saveTruck(record)
            repository.preferencesStore.setSelectedTruckId(record.id)
            _statusBanner.value = "تم حفظ بطاقة الشاحنة (${record.plateNumber}) وتحديدها كشاحنة نشطة."
        }
    }

    fun deleteTruckRecord(id: String) {
        viewModelScope.launch {
            repository.deleteTruck(id)
            _statusBanner.value = "تم حذف بطاقة الشاحنة."
        }
    }

    fun saveWorkshopNote(note: WorkshopKnowledgeEntry) {
        viewModelScope.launch {
            repository.saveWorkshopNote(note)
            _statusBanner.value = "تم حفظ خبرة الورشة في قاعدة المعرفة الميدانية المنفصلة."
        }
    }

    fun deleteWorkshopNote(id: String) {
        viewModelScope.launch { repository.deleteWorkshopNote(id) }
    }

    fun deleteSession(id: String) {
        viewModelScope.launch { repository.deleteSession(id) }
    }

    fun deleteDocument(id: String) {
        viewModelScope.launch { repository.deleteDocument(id) }
    }

    // Knowledge Pack & Backup Operations
    fun importKnowledgeFile(uri: Uri, displayName: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = repository.importKnowledgeFile(uri, displayName)
            _statusBanner.value = outcome.messageAr
            _isBusy.value = false
        }
    }

    fun createBackupFile(onReady: (File) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.createBackupFile()
                .onSuccess { file ->
                    _statusBanner.value = "تم إنشاء النسخة الاحتياطية المحلية: ${file.name}"
                    onReady(file)
                }
                .onFailure { ex ->
                    _statusBanner.value = "فشل إنشاء النسخة الاحتياطية: ${ex.localizedMessage}"
                }
            _isBusy.value = false
        }
    }

    private val _pendingRestore = MutableStateFlow<PreparedRestore?>(null)
    val pendingRestore: StateFlow<PreparedRestore?> = _pendingRestore.asStateFlow()

    /** Verifies a backup and shows what it would change before anything is written. */
    fun previewRestore(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.backups.prepare(uri)
                .onSuccess { _pendingRestore.value = it }
                .onFailure { _statusBanner.value = "ملف النسخة غير صالح: ${it.localizedMessage}" }
            _isBusy.value = false
        }
    }

    fun confirmRestore(mode: RestoreMode, truckId: String? = null) {
        val prepared = _pendingRestore.value ?: return
        _pendingRestore.value = null
        viewModelScope.launch {
            _isBusy.value = true
            coordinator.flush()
            repository.backups.apply(prepared, mode, truckId)
                .onSuccess { coordinator.reload(); _statusBanner.value = it }
                .onFailure { _statusBanner.value = "فشلت الاستعادة ولم تتغير بياناتك: ${it.localizedMessage}" }
            _isBusy.value = false
        }
    }

    fun cancelRestore() {
        _pendingRestore.value?.let { repository.backups.discard(it) }
        _pendingRestore.value = null
    }

    fun exportPdfReport(onFileReady: (File) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val truck = sessionTruck()
            val label = truck?.let { "${it.truckModelName} | ${it.plateNumber} | ${it.engineCode}" } ?: "MAN Truck"
            repository.reportExporter.generatePdfReport(
                truckLabel = label,
                rows = this@ManAppViewModel.rows.filter { it.rawCode.isNotBlank() },
                analysis = _analysisResult.value,
                technicianName = preferences.value.technicianName
            ).onSuccess { file ->
                _statusBanner.value = "تم إنشاء تقرير PDF بنجاح."
                onFileReady(file)
            }.onFailure { ex ->
                _statusBanner.value = "تعذر إنشاء PDF: ${ex.localizedMessage}"
            }
            _isBusy.value = false
        }
    }

    fun exportJsonReport(onFileReady: (File) -> Unit) {
        viewModelScope.launch {
            val session = coordinator.session.value
            val jsonStr = repository.reportExporter.exportSessionToJsonString(session)
            repository.reportExporter.writeJsonToCacheFile("MAN_Session_${System.currentTimeMillis()}.json", jsonStr)
                .onSuccess { onFileReady(it) }
                .onFailure { _statusBanner.value = "فشل تصدير JSON: ${it.localizedMessage}" }
        }
    }
}
