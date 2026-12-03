package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.core.model.SourceReference
import com.example.core.model.TechnicalDocumentRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class SourcePage(val document: TechnicalDocumentRecord, val pageNumber: Int, val title: String)

/** A page is offered only when the local file is exactly the cited document (same SHA-256). */
fun findSourcePage(sourceRefs: List<String>, sources: List<SourceReference>, documents: List<TechnicalDocumentRecord>): SourcePage? =
    sources.asSequence().filter { it.sourceId in sourceRefs }.mapNotNull { source ->
        val hash = source.documentSha256?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val document = documents.firstOrNull { it.documentType == "PDF" && it.sha256.equals(hash, ignoreCase = true) }
            ?: return@mapNotNull null
        val page = Regex("\\d+").find(source.pageNumber.orEmpty())?.value?.toIntOrNull() ?: return@mapNotNull null
        SourcePage(document, page, source.sourceTitle)
    }.firstOrNull()

private fun render(page: SourcePage): Bitmap =
    ParcelFileDescriptor.open(File(page.document.localPath), ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
            require(page.pageNumber in 1..renderer.pageCount) { "رقم الصفحة خارج الوثيقة." }
            renderer.openPage(page.pageNumber - 1).use { pdf ->
                val width = 1600
                val height = (width.toLong() * pdf.height / pdf.width).toInt().coerceIn(1, 3200)
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(Color.WHITE)
                    pdf.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

@Composable
fun SourcePageButton(sourceRefs: List<String>, sources: List<SourceReference>, documents: List<TechnicalDocumentRecord>) {
    val page = remember(sourceRefs, sources, documents) { findSourcePage(sourceRefs, sources, documents) }
    var open by remember(page) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = page != null) { Text("عرض صفحة المصدر الفني") }
    if (page == null) {
        Text("الوثيقة المصدر غير مستوردة على هذا الجهاز.", style = MaterialTheme.typography.bodySmall)
        return
    }
    if (!open) return
    val rendered by produceState<Result<Bitmap>?>(initialValue = null, page) {
        value = withContext(Dispatchers.IO) { runCatching { render(page) } }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("${page.title} — صفحة ${page.pageNumber}") },
        text = {
            val result = rendered
            when {
                result == null -> Text("جارٍ فتح الصفحة…")
                result.isFailure -> Text("تعذر فتح الصفحة: ${result.exceptionOrNull()?.message}")
                else -> Box(
                    Modifier.fillMaxWidth().heightIn(max = 480.dp).clipToBounds().pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                        }
                    }
                ) {
                    Image(
                        bitmap = result.getOrThrow().asImageBitmap(),
                        contentDescription = "صفحة المصدر الفني",
                        modifier = Modifier.fillMaxWidth().graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("إغلاق") } }
    )
}
