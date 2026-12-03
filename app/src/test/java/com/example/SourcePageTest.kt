package com.example

import com.example.core.model.SourceReference
import com.example.core.model.TechnicalDocumentRecord
import com.example.ui.components.findSourcePage
import kotlinx.serialization.json.Json
import com.example.core.model.KnowledgeBaseBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class SourcePageTest {
    private val template: SourceReference = Json { ignoreUnknownKeys = true }.decodeFromString(
        KnowledgeBaseBundle.serializer(),
        File("src/main/assets/knowledge-base/man_kb_bundle.json").readText(Charsets.UTF_8)
    ).sources.first()
    private val source = template.copy(sourceId = "s", pageNumber = "pp. 41-42", documentSha256 = "a".repeat(64))
    private fun document(hash: String) = TechnicalDocumentRecord("d", "t", "PDF", "/x.pdf", 100, "", "", 0, hash)

    @Test
    fun `source page opens only for the exact cited document`() {
        assertNull(findSourcePage(listOf("s"), listOf(source), listOf(document("b".repeat(64)))))
        assertEquals(41, findSourcePage(listOf("s"), listOf(source), listOf(document("A".repeat(64))))?.pageNumber)
    }
}
