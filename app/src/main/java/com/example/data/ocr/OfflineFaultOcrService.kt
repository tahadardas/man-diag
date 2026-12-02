package com.example.data.ocr

import android.content.Context
import android.net.Uri
import com.example.core.ai.ImageRecognitionProvider
import com.example.core.diagnostic.FaultCodeParser
import com.example.core.model.BatchFaultRow
import com.example.core.model.FaultCodeEntry
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrExtractionResult(
    val rawRecognizedText: String,
    val candidateRows: List<BatchFaultRow>,
    val errorMessageAr: String? = null
)

/**
 * Section 16: Offline Bundled ML Kit Text Recognition for reading fault codes from Launch /
 * MAN-cats / Truck dashboard screenshots without any network model download.
 * All results are returned as candidates for manual technician review before committing.
 */
class OfflineFaultOcrService(
    private val context: Context,
    private val catalogProvider: () -> List<FaultCodeEntry>
) : ImageRecognitionProvider {

    override val providerName: String = "ML Kit Bundled Latin OCR (100% Offline)"

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractFromImageUri(imageUri: Uri, defaultModule: String = "EDC"): OcrExtractionResult {
        return try {
            val image = InputImage.fromFilePath(context, imageUri)
            val rawText = recognizeTextSuspending(image)
            val candidates = FaultCodeParser.parseTextToBatchRows(
                rawText = rawText,
                faultCatalog = catalogProvider(),
                defaultModule = defaultModule
            )
            OcrExtractionResult(
                rawRecognizedText = rawText,
                candidateRows = candidates,
                errorMessageAr = if (rawText.isBlank()) "لم يتم اكتشاف نص واضح في الصورة. تأكد من الإضاءة ووضوح الأرقام." else null
            )
        } catch (e: Exception) {
            OcrExtractionResult(
                rawRecognizedText = "",
                candidateRows = emptyList(),
                errorMessageAr = "تعذر قراءة الصورة محلياً: ${e.localizedMessage ?: "خطأ غير متوقع"}"
            )
        }
    }

    override suspend fun extractCodesFromText(rawOcrText: String): List<BatchFaultRow> {
        return FaultCodeParser.parseTextToBatchRows(
            rawText = rawOcrText,
            faultCatalog = catalogProvider()
        )
    }

    private suspend fun recognizeTextSuspending(image: InputImage): String =
        suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.text)
                }
                .addOnFailureListener { ex ->
                    if (cont.isActive) cont.resumeWithException(ex)
                }
        }
}
