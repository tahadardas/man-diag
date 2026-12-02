package com.example.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class WiringNodeType {
    MODULE,
    CONNECTOR,
    PIN,
    SENSOR,
    SPLICE,
    GROUND,
    FUSE,
    RELAY,
    CAN_BUS,
    DIAGNOSTIC_SOCKET;

    fun labelAr(): String = when (this) {
        MODULE -> "وحدة تحكم (ECU)"
        CONNECTOR -> "فيشة"
        PIN -> "طرف (Pin)"
        SENSOR -> "حساس / مشغل"
        SPLICE -> "نقطة توزيع (Splice)"
        GROUND -> "نقطة أرضي (Terminal 31)"
        FUSE -> "فيوز (Fuse)"
        RELAY -> "ريليه (Relay)"
        CAN_BUS -> "شبكة CAN"
        DIAGNOSTIC_SOCKET -> "مقبس فحص OBD/MAN"
    }
}

@Serializable
data class WiringNode(
    val id: String,
    val code: String, // e.g. A435, A403, A302, F371, X1550
    val labelAr: String,
    val labelEn: String,
    val type: WiringNodeType,
    val xNorm: Float, // normalized canvas coordinate 0f..1f
    val yNorm: Float,
    val linkedEntityId: String? = null,
    val detailsAr: String = "",
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY
)

@Serializable
data class WiringEdge(
    val id: String,
    val fromNodeId: String,
    val toNodeId: String,
    val wireNumber: String? = null,
    val wireColorLabelAr: String? = null,
    val illustrativeColorHex: String = "#38BDF8",
    val isActualHarnessColorVerified: Boolean = false,
    val signalTypeAr: String,
    val circuitGroupId: String? = null, // e.g. "T_CAN", "TERM_30_EDC", "SENSOR_5V_RAIL_A"
    val fromPinLabel: String? = null,
    val toPinLabel: String? = null,
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY,
    val sourceRefs: List<String> = emptyList()
)

@Serializable
data class WiringDiagram(
    val id: String,
    val titleAr: String,
    val titleEn: String,
    val categoryAr: String,
    val applicableGenerations: List<String>,
    val applicableEngines: List<String>,
    val isRedrawnFunctionalDiagram: Boolean = true, // Mandatory transparent classification
    val diagramDisclaimerAr: String,
    val nodes: List<WiringNode>,
    val edges: List<WiringEdge>,
    val sourceRefs: List<String> = emptyList(),
    val verificationStatus: VerificationStatus = VerificationStatus.REFERENCE_ONLY
)
