package com.example.data.report

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.core.model.BatchFaultRow
import com.example.core.model.DiagnosticAnalysisResult
import com.example.core.model.DiagnosticSessionRecord
import com.example.core.model.FullBackupArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Section 16 & 29: Offline PDF, JSON, WhatsApp text report generator and Sharesheet dispatcher.
 */
class DiagnosticReportExporter(private val context: Context) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun formatCodesOnlyText(rows: List<BatchFaultRow>, truckLabel: String): String = buildString {
        appendLine("MAN Diagnostic Pro — قائمة أكواد الأعطال")
        if (truckLabel.isNotBlank()) appendLine("الشاحنة: $truckLabel")
        appendLine("التاريخ: ${formatDate(System.currentTimeMillis())}")
        appendLine("--------------------------------")
        rows.forEach { row ->
            val fmiStr = row.fmi?.let { "-FMI $it" } ?: ""
            appendLine("${row.serial}. [${row.moduleCode}] ${row.rawCode}$fmiStr | ${row.status.labelAr()} | تكرار: ${row.occurrenceCount}")
        }
    }

    fun formatWhatsAppDetailedReport(
        truckLabel: String,
        rows: List<BatchFaultRow>,
        analysis: DiagnosticAnalysisResult?
    ): String = buildString {
        appendLine("*تقرير فحص شاحنة MAN — MAN Diagnostic Pro*")
        appendLine("الشاحنة: ${truckLabel.ifBlank { "غير محددة" }}")
        appendLine("التاريخ: ${formatDate(System.currentTimeMillis())}")
        appendLine("")
        appendLine("*أكواد الأعطال (${rows.size}):*")
        rows.forEach { row ->
            val fmiStr = row.fmi?.let { " / FMI $it" } ?: ""
            val unknownTag = if (row.isUnknown) " [غير موثق بالقاعدة]" else ""
            appendLine("• [${row.moduleCode}] `${row.rawCode}$fmiStr` (${row.status.labelAr()})$unknownTag")
            if (row.autoDescriptionAr.isNotBlank()) {
                appendLine("  الوصف: ${row.autoDescriptionAr}")
            }
            if (row.notes.isNotBlank()) {
                appendLine("  ملاحظة: ${row.notes}")
            }
        }
        if (analysis != null) {
            appendLine("")
            appendLine("*نتيجة محرك التحليل (Rule-Based Offline):*")
            analysis.hypotheses.take(5).forEachIndexed { idx, h ->
                appendLine("${idx + 1}. ${h.titleAr} — [${h.confidence.labelAr()}]")
                appendLine("   السبب المحتمل: ${h.rootCauseExplanationAr}")
            }
            if (analysis.prioritizedActionPlanAr.isNotEmpty()) {
                appendLine("")
                appendLine("*خطة الفحص المقترحة (الأقل تكلفة أولاً):*")
                analysis.prioritizedActionPlanAr.take(6).forEach { step ->
                    appendLine("- $step")
                }
            }
            if (analysis.safetyAdvisoriesAr.isNotEmpty()) {
                appendLine("")
                appendLine("*تحذيرات السلامة:*")
                analysis.safetyAdvisoriesAr.forEach { adv -> appendLine("⚠ $adv") }
            }
        }
    }

    fun exportSessionToJsonString(session: DiagnosticSessionRecord): String =
        json.encodeToString(session)

    fun exportBackupToJsonString(backup: FullBackupArchive): String =
        json.encodeToString(backup)

    fun parseBackupJson(rawJson: String): Result<FullBackupArchive> = runCatching {
        json.decodeFromString<FullBackupArchive>(rawJson)
    }

    suspend fun generatePdfReport(
        truckLabel: String,
        rows: List<BatchFaultRow>,
        analysis: DiagnosticAnalysisResult?,
        technicianName: String = ""
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(reportsDir, "MAN_Diagnostic_Report_$timestamp.pdf")

            val pdf = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = pdf.startPage(pageInfo)
            var canvas = page.canvas

            val headerBgPaint = Paint().apply { color = Color.rgb(16, 42, 67) }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(13, 148, 136)
                textSize = 13f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(15, 23, 42)
                textSize = 10.5f
            }
            val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(71, 85, 105)
                textSize = 9.5f
            }

            // Header Banner
            canvas.drawRect(0f, 0f, pageWidth.toFloat(), 76f, headerBgPaint)
            canvas.drawText("MAN Diagnostic Pro — Diagnostic Report", 32f, 34f, titlePaint)
            canvas.drawText(
                "Vehicle: ${truckLabel.ifBlank { "Unspecified" }} | Date: ${formatDate(System.currentTimeMillis())}",
                32f, 56f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(203, 213, 225); textSize = 10f }
            )

            var y = 102f
            fun ensureSpace(needed: Float) {
                if (y + needed > pageHeight - 40f) {
                    pdf.finishPage(page)
                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = pdf.startPage(pageInfo)
                    canvas = page.canvas
                    y = 48f
                }
            }

            if (technicianName.isNotBlank()) {
                canvas.drawText("Technician / الفني: $technicianName", 32f, y, mutedPaint)
                y += 18f
            }

            canvas.drawText("1. Fault Codes Table (${rows.size})", 32f, y, subHeaderPaint)
            y += 18f

            rows.forEach { row ->
                ensureSpace(34f)
                val fmiText = row.fmi?.let { "FMI $it" } ?: "FMI -"
                val line1 = "#${row.serial} [${row.moduleCode}] ${row.rawCode} ($fmiText) | ${row.status.name} | x${row.occurrenceCount}"
                canvas.drawText(line1, 32f, y, bodyPaint)
                y += 14f
                val desc = row.autoDescriptionAr.take(92)
                canvas.drawText("   $desc", 32f, y, mutedPaint)
                y += 16f
            }

            if (analysis != null) {
                ensureSpace(40f)
                y += 8f
                canvas.drawText("2. Deterministic Rule-Based Analysis", 32f, y, subHeaderPaint)
                y += 18f

                analysis.hypotheses.forEachIndexed { idx, hyp ->
                    ensureSpace(44f)
                    canvas.drawText("${idx + 1}. ${hyp.titleAr.take(78)} [${hyp.confidence.labelAr()}]", 32f, y, bodyPaint)
                    y += 14f
                    canvas.drawText("   ${hyp.rootCauseExplanationAr.take(94)}", 32f, y, mutedPaint)
                    y += 18f
                }

                if (analysis.prioritizedActionPlanAr.isNotEmpty()) {
                    ensureSpace(36f)
                    y += 6f
                    canvas.drawText("3. Recommended Action Plan (Lowest Cost First)", 32f, y, subHeaderPaint)
                    y += 18f
                    analysis.prioritizedActionPlanAr.forEach { step ->
                        ensureSpace(18f)
                        canvas.drawText("• ${step.take(92)}", 32f, y, bodyPaint)
                        y += 15f
                    }
                }
            }

            pdf.finishPage(page)
            FileOutputStream(outFile).use { fos ->
                pdf.writeTo(fos)
            }
            pdf.close()
            outFile
        }
    }

    suspend fun writeJsonToCacheFile(fileName: String, jsonContent: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
                val file = File(reportsDir, fileName)
                file.writeText(jsonContent, Charsets.UTF_8)
                file
            }
        }

    fun buildShareFileIntent(file: File, mimeType: String, chooserTitleAr: String): Intent {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(shareIntent, chooserTitleAr)
    }

    fun buildShareTextIntent(text: String, chooserTitleAr: String): Intent {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        return Intent.createChooser(shareIntent, chooserTitleAr)
    }

    private fun formatDate(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))
}
