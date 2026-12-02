package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.DiagnosticContext
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.diagnostic.FaultMatcher
import com.example.core.diagnostic.ModuleAliasRegistry
import com.example.core.model.FaultLookupContext
import com.example.core.model.FaultMatchQuality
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
import java.io.File
import java.util.UUID

@OptIn(FlowPreview::class)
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

    // Batch Fault Entry Table State (Section 16)
    private val _batchRows = MutableStateFlow<List<BatchFaultRow>>(emptyList())
    val batchRows: StateFlow<List<BatchFaultRow>> = _batchRows.asStateFlow()

    private val _activeSessionId = MutableStateFlow<String>(UUID.randomUUID().toString())
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    private val _analysisResult = MutableStateFlow<DiagnosticAnalysisResult?>(null)
    val analysisResult: StateFlow<DiagnosticAnalysisResult?> = _analysisResult.asStateFlow()

    private val _recordedMeasurements = MutableStateFlow<Map<String, String>>(emptyMap())
    val recordedMeasurements: StateFlow<Map<String, String>> = _recordedMeasurements.asStateFlow()

    private val _ocrReviewResult = MutableStateFlow<OcrExtractionResult?>(null)
    val ocrReviewResult: StateFlow<OcrExtractionResult?> = _ocrReviewResult.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        viewModelScope.launch {
            repository.initializeOfflineKnowledgeBase()
            // Restore latest draft session if exists
            repository.getLatestDraftSession()?.let { draft ->
                _activeSessionId.value = draft.id
                if (draft.faultsBefore.isNotEmpty()) {
                    _batchRows.value = draft.faultsBefore
                }
            }
            if (_batchRows.value.isEmpty()) {
                addEmptyBatchRow()
            }
        }

        viewModelScope.launch {
            _searchQuery
                .debounce(160L)
                .collect { q ->
                    if (q.isBlank()) {
                        _searchResponse.value = null
                    } else {
                        _searchResponse.value = repository.searchGlobal(q)
                    }
                }
        }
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

    // Batch Fault Table Operations
    fun addEmptyBatchRow(moduleCode: String = "EDC") {
        val current = _batchRows.value
        val nextSerial = (current.maxOfOrNull { it.serial } ?: 0) + 1
        _batchRows.value = current + BatchFaultRow(
            rowId = UUID.randomUUID().toString(),
            serial = nextSerial,
            moduleCode = moduleCode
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
        val catalog = knowledgeBase.value.faultCodes
        val updated = _batchRows.value.map { row ->
            if (row.rowId != rowId) row
            else {
                val newMod = moduleCode ?: row.moduleCode
                val newCode = rawCode ?: row.rawCode
                val newFmi = if (clearFmi) null else (fmi ?: row.fmi)
                val ref = ModuleAliasRegistry.resolveOrPreserve(newMod)
                val match = if (newCode.isBlank()) null else FaultMatcher.match(
                    catalog,
                    FaultLookupContext(moduleFamilyCode = ref.family, moduleVariantId = ref.variant),
                    newCode,
                    newFmi
                )
                val matched = match?.exactMatch
                val fmiOnly = if (match?.quality == FaultMatchQuality.FMI_MISMATCH) match.candidates.firstOrNull() else null
                row.copy(
                    moduleCode = newMod,
                    rawCode = newCode,
                    fmi = newFmi,
                    occurrenceCount = occurrenceCount ?: row.occurrenceCount,
                    status = status ?: row.status,
                    notes = notes ?: row.notes,
                    moduleVariant = ref.variant,
                    canonicalCode = FaultMatcher.canonicalCode(newCode),
                    matchQuality = match?.quality,
                    matchedFaultId = matched?.id,
                    severity = matched?.severity,
                    isUnknown = newCode.isNotBlank() && match != null &&
                        match.quality in setOf(FaultMatchQuality.NOT_FOUND, FaultMatchQuality.CONTEXT_MISMATCH, FaultMatchQuality.AMBIGUOUS),
                    autoDescriptionAr = when {
                        newCode.isBlank() -> ""
                        matched != null -> matched.titleAr
                        fmiOnly != null -> "${fmiOnly.titleAr} (تعريف المكون فقط — FMI مختلف)"
                        match?.quality == FaultMatchQuality.AMBIGUOUS -> "عدة تعريفات محتملة — حدّد الوحدة/الإصدار"
                        else -> "غير موجود في قاعدة المعرفة الحالية"
                    }
                )
            }
        }
        _batchRows.value = recomputeDuplicates(updated)
        autoSaveDraftSession()
    }

    fun removeBatchRow(rowId: String) {
        val filtered = _batchRows.value.filterNot { it.rowId == rowId }
            .mapIndexed { idx, r -> r.copy(serial = idx + 1) }
        _batchRows.value = recomputeDuplicates(filtered)
        if (_batchRows.value.isEmpty()) addEmptyBatchRow()
        autoSaveDraftSession()
    }

    fun clearBatchTable() {
        _activeSessionId.value = UUID.randomUUID().toString()
        _batchRows.value = emptyList()
        _analysisResult.value = null
        _recordedMeasurements.value = emptyMap()
        addEmptyBatchRow()
    }

    fun pasteBulkFaultText(rawText: String, defaultModule: String = "EDC") {
        val catalog = knowledgeBase.value.faultCodes
        val existing = _batchRows.value.filter { it.rawCode.isNotBlank() }
        val parsed = FaultCodeParser.parseTextToBatchRows(
            rawText = rawText,
            faultCatalog = catalog,
            defaultModule = defaultModule,
            startSerial = existing.size + 1
        )
        if (parsed.isEmpty()) {
            _statusBanner.value = "لم يتم اكتشاف أكواد صالحة في النص الملصوق."
            return
        }
        _batchRows.value = recomputeDuplicates(existing + parsed)
        autoSaveDraftSession()
        _statusBanner.value = "تم استخراج ${parsed.size} كود بنجاح (مع الحفاظ على الأكواد غير المعروفة وكشف التكرار)."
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
        val existing = _batchRows.value.filter { it.rawCode.isNotBlank() }
        val reindexed = (existing + approvedRows).mapIndexed { idx, row -> row.copy(serial = idx + 1) }
        _batchRows.value = recomputeDuplicates(reindexed)
        _ocrReviewResult.value = null
        autoSaveDraftSession()
        _statusBanner.value = "تم اعتماد ${approvedRows.size} كود بعد المراجعة اليدوية."
    }

    fun dismissOcrReview() {
        _ocrReviewResult.value = null
    }

    fun recordMeasurementAndReanalyze(key: String, value: String) {
        val next = _recordedMeasurements.value.toMutableMap()
        next[key] = value
        _recordedMeasurements.value = next
        runMultiFaultAnalysis()
    }

    fun runMultiFaultAnalysis(symptoms: List<String> = emptyList()) {
        viewModelScope.launch {
            _isBusy.value = true
            val truck = getSelectedTruck()
            val validRows = _batchRows.value.filter { it.rawCode.isNotBlank() }
            val ctx = DiagnosticContext(
                truckFamily = truck?.truckModelName ?: "MAN TGX / TGS / TGA",
                engineCode = truck?.engineCode,
                ecuVariantCode = truck?.ecuPartNumber,
                faults = validRows,
                symptoms = symptoms,
                recordedMeasurements = _recordedMeasurements.value
            )
            _analysisResult.value = repository.analyzeFaults(ctx)
            autoSaveDraftSession()
            _isBusy.value = false
        }
    }

    private fun recomputeDuplicates(rows: List<BatchFaultRow>): List<BatchFaultRow> {
        val seen = mutableSetOf<String>()
        return rows.map { row ->
            if (row.rawCode.isBlank()) row.copy(isDuplicate = false)
            else {
                val ref = ModuleAliasRegistry.resolveOrPreserve(row.moduleCode)
                val key = "${ref.variantOrFamily}|${row.codeSystem}|${FaultMatcher.canonicalCode(row.rawCode)}|${row.fmi ?: -1}"
                row.copy(isDuplicate = !seen.add(key))
            }
        }
    }

    private fun autoSaveDraftSession() {
        val rows = _batchRows.value.filter { it.rawCode.isNotBlank() }
        if (rows.isEmpty()) return
        val truck = getSelectedTruck()
        viewModelScope.launch {
            repository.saveSession(
                DiagnosticSessionRecord(
                    id = _activeSessionId.value,
                    truckRecordId = truck?.id,
                    truckLabel = truck?.let { "${it.truckModelName} (${it.plateNumber})" } ?: "جلسة سريعة",
                    sessionDateMillis = System.currentTimeMillis(),
                    faultsBefore = rows,
                    measurements = _recordedMeasurements.value.map { (k, v) ->
                        MeasurementLogRecord(k, v, "", "مسجل")
                    },
                    technicianName = preferences.value.technicianName,
                    isDraft = true
                )
            )
        }
    }

    fun commitActiveSessionToHistory(
        symptomsText: String,
        replacedPartsText: String,
        outcome: String,
        costOptional: Double?
    ) {
        val rows = _batchRows.value.filter { it.rawCode.isNotBlank() }
        val truck = getSelectedTruck()
        viewModelScope.launch {
            repository.saveSession(
                DiagnosticSessionRecord(
                    id = _activeSessionId.value,
                    truckRecordId = truck?.id,
                    truckLabel = truck?.let { "${it.truckModelName} (${it.plateNumber})" } ?: "شاحنة غير مسجلة",
                    sessionDateMillis = System.currentTimeMillis(),
                    faultsBefore = rows,
                    symptomsText = symptomsText,
                    measurements = _recordedMeasurements.value.map { (k, v) ->
                        MeasurementLogRecord(k, v, "", "مسجل")
                    },
                    replacedParts = replacedPartsText.split(",", "،", "\n").map { it.trim() }.filter { it.isNotBlank() },
                    repairCostOptional = costOptional,
                    technicianName = preferences.value.technicianName,
                    repairOutcome = outcome.ifBlank { "تم الفحص" },
                    isDraft = false
                )
            )
            _statusBanner.value = "تم حفظ جلسة التشخيص نهائياً في سجل الورشة."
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
        viewModelScope.launch {
            repository.saveSession(
                DiagnosticSessionRecord(
                    id = "guided_${treeId}_${truck?.id ?: "gen"}",
                    truckRecordId = truck?.id,
                    truckLabel = truck?.let { "${it.truckModelName} (${it.plateNumber})" } ?: "تشخيص تفاعلي",
                    sessionDateMillis = System.currentTimeMillis(),
                    faultsBefore = _batchRows.value.filter { it.rawCode.isNotBlank() },
                    symptomsText = treeTitle,
                    measurements = measurements,
                    inspectionStepsDone = visitedNodeIds,
                    technicianName = preferences.value.technicianName,
                    repairOutcome = conclusion ?: "قيد الاستكمال (محفوظ)",
                    guidedTreeId = treeId,
                    guidedCurrentNodeId = currentNodeId,
                    guidedVisitedNodeIds = visitedNodeIds,
                    isDraft = conclusion == null
                )
            )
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

    fun restoreBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.restoreBackupFromUri(uri)
                .onSuccess { msg -> _statusBanner.value = msg }
                .onFailure { ex -> _statusBanner.value = "فشل الاستعادة: ${ex.localizedMessage}" }
            _isBusy.value = false
        }
    }

    fun exportPdfReport(onFileReady: (File) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val truck = getSelectedTruck()
            val label = truck?.let { "${it.truckModelName} | ${it.plateNumber} | ${it.engineCode}" } ?: "MAN Truck"
            repository.reportExporter.generatePdfReport(
                truckLabel = label,
                rows = _batchRows.value.filter { it.rawCode.isNotBlank() },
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
            val truck = getSelectedTruck()
            val session = DiagnosticSessionRecord(
                id = _activeSessionId.value,
                truckRecordId = truck?.id,
                truckLabel = truck?.let { "${it.truckModelName} (${it.plateNumber})" } ?: "MAN Diagnostic",
                sessionDateMillis = System.currentTimeMillis(),
                faultsBefore = _batchRows.value.filter { it.rawCode.isNotBlank() },
                technicianName = preferences.value.technicianName,
                isDraft = false
            )
            val jsonStr = repository.reportExporter.exportSessionToJsonString(session)
            repository.reportExporter.writeJsonToCacheFile("MAN_Session_${System.currentTimeMillis()}.json", jsonStr)
                .onSuccess { onFileReady(it) }
                .onFailure { _statusBanner.value = "فشل تصدير JSON: ${it.localizedMessage}" }
        }
    }
}
