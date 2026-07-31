package com.magic.useLLm.data

import com.magic.useLLm.data.platform.DocumentTextExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentTextExtractorTest {

    @Test
    fun titleFromFilenameStripsExtension() {
        assertEquals("Biologia Cap 3", DocumentTextExtractor.titleFromFilename("Biologia Cap 3.pdf"))
        assertEquals("notes", DocumentTextExtractor.titleFromFilename("notes.txt"))
    }

    @Test
    fun normalizeExtractedTextCollapsesWhitespace() {
        val raw = "Mitose\r\n\r\n\r\né a divisão celular.   \n"
        val normalized = DocumentTextExtractor.normalizeExtractedText(raw)
        assertEquals("Mitose\n\né a divisão celular.", normalized)
    }

    @Test
    fun normalizeExtractedTextCapsLength() {
        val long = "a".repeat(DocumentTextExtractor.MAX_TEXT_CHARS + 500)
        assertEquals(
            DocumentTextExtractor.MAX_TEXT_CHARS,
            DocumentTextExtractor.normalizeExtractedText(long).length,
        )
    }

    @Test
    fun titleFromFilenameHandlesEmpty() {
        assertEquals("Imported note", DocumentTextExtractor.titleFromFilename(""))
    }
}
