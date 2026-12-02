package com.example.core.ai

import com.example.core.model.BatchFaultRow
import com.example.core.model.DiagnosticAnalysisResult
import com.example.core.model.FaultCodeEntry
import com.example.core.model.SearchResultItem
import kotlinx.serialization.Serializable

/**
 * Section 30: Future AI / RAG / Semantic Search architectural interfaces.
 * NO LLM, NO API keys, NO cloud calls exist in the current offline release.
 * The production runtime executes via RuleBasedDiagnosticProvider.
 */
data class DiagnosticContext(
    val truckFamily: String? = null,
    val truckGeneration: String? = null,
    val engineCode: String? = null,
    val ecuVariantCode: String? = null,
    val faults: List<BatchFaultRow> = emptyList(),
    val symptoms: List<String> = emptyList(),
    /** Free-text notes only. Never used to derive evidence strength. */
    val recordedMeasurements: Map<String, String> = emptyMap(),
    val manufacturer: String = "MAN",
    val engineVariantId: String? = null,
    val hardwarePartNumber: String? = null,
    val softwareVersion: String? = null,
    val vehicleVin: String? = null,
    val structuredMeasurements: List<com.example.core.model.DiagnosticMeasurement> = emptyList()
)

interface DiagnosticContextProvider {
    fun buildContext(): DiagnosticContext
}

interface KnowledgeRetriever {
    fun retrieveByFaultCodes(codes: List<String>, moduleFilter: String? = null): List<FaultCodeEntry>
    fun retrieveByKeywords(query: String, limit: Int = 20): List<SearchResultItem>
}

interface SemanticSearchProvider {
    val providerName: String
    fun search(query: String, limit: Int = 30): List<SearchResultItem>
}

interface ImageRecognitionProvider {
    val providerName: String
    suspend fun extractCodesFromText(rawOcrText: String): List<BatchFaultRow>
}

interface DiagnosticAssistantProvider {
    val providerName: String
    val isOfflineDeterministic: Boolean
    fun analyze(context: DiagnosticContext): DiagnosticAnalysisResult
}

/**
 * Section 31: Future Vehicle Diagnostic Transport Layer (Read-Only Diagnostics).
 * Strictly prohibits ECU flashing, software modification, safety defeat, or emissions tampering.
 */
@Serializable
data class J1939Dm1Message(
    val sourceAddressHex: String,
    val spn: Int,
    val fmi: Int,
    val occurrenceCount: Int,
    val milLampStatus: String,
    val redStopLampStatus: String,
    val amberWarningLampStatus: String
)

@Serializable
data class J1939Dm2Message(
    val sourceAddressHex: String,
    val spn: Int,
    val fmi: Int,
    val occurrenceCount: Int
)

@Serializable
data class LiveParameterSample(
    val pgn: Int,
    val spn: Int,
    val labelAr: String,
    val value: Double,
    val unit: String,
    val timestampMillis: Long
)

@Serializable
data class UdsDtcFrame(
    val ecuAddressHex: String,
    val dtcHex: String,
    val statusMaskHex: String
)

@Serializable
data class CanRawFrame(
    val arbitrationIdHex: String,
    val isExtended29Bit: Boolean,
    val dataBytesHex: String,
    val timestampMicros: Long
)

@Serializable
data class Rp1210ChannelConfig(
    val adapterName: String,
    val protocol: String, // J1939, ISO15765, CAN
    val baudRateBps: Int = 250_000
)

interface VehicleDiagnosticTransport {
    val transportName: String
    val isReadOnlyDiagnosticOnly: Boolean
    fun isConnected(): Boolean
    suspend fun readDm1ActiveFaults(): Result<List<J1939Dm1Message>>
    suspend fun readDm2PreviouslyActiveFaults(): Result<List<J1939Dm2Message>>
    suspend fun readUdsDtcs(): Result<List<UdsDtcFrame>>
    suspend fun readLiveParameters(spns: List<Int>): Result<List<LiveParameterSample>>
}

class OfflineStubVehicleTransport : VehicleDiagnosticTransport {
    override val transportName: String = "Offline Ready Interface (J1939 / UDS / RP1210 Prepared)"
    override val isReadOnlyDiagnosticOnly: Boolean = true
    override fun isConnected(): Boolean = false

    override suspend fun readDm1ActiveFaults(): Result<List<J1939Dm1Message>> =
        Result.failure(UnsupportedOperationException("الوضع الحالي غير متصل بالشاحنة — واجهة J1939 DM1 مهيأة للتوسع المستقبلي."))

    override suspend fun readDm2PreviouslyActiveFaults(): Result<List<J1939Dm2Message>> =
        Result.failure(UnsupportedOperationException("واجهة J1939 DM2 مهيأة للتوسع المستقبلي."))

    override suspend fun readUdsDtcs(): Result<List<UdsDtcFrame>> =
        Result.failure(UnsupportedOperationException("واجهة ISO 14229 UDS مهيأة للتوسع المستقبلي."))

    override suspend fun readLiveParameters(spns: List<Int>): Result<List<LiveParameterSample>> =
        Result.failure(UnsupportedOperationException("واجهة البيانات الحية مهيأة للتوسع المستقبلي."))
}
