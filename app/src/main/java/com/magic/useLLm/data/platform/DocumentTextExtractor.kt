package com.magic.useLLm.data.platform

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class DocumentTextExtractor(private val context: Context) {

    data class ExtractedDocument(
        val title: String,
        val content: String,
        val sourceMimeType: String?,
    )

    suspend fun extract(uri: Uri): Result<ExtractedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val mimeType = context.contentResolver.getType(uri)
            val displayName = queryDisplayName(uri)
            val title = titleFromFilename(displayName)
            val content = when {
                mimeType == MIME_PDF || displayName.endsWith(".pdf", ignoreCase = true) -> {
                    extractPdfText(uri)
                }
                mimeType?.startsWith("text/") == true ||
                    displayName.endsWith(".txt", ignoreCase = true) ||
                    displayName.endsWith(".md", ignoreCase = true) -> {
                    extractPlainText(uri)
                }
                else -> throw IOException("Unsupported file type. Choose a .txt or .pdf file.")
            }
            val normalized = normalizeExtractedText(content)
            if (normalized.isBlank()) {
                throw IOException("No readable text found in this file.")
            }
            ExtractedDocument(
                title = title,
                content = normalized,
                sourceMimeType = mimeType,
            )
        }
    }

    private fun extractPlainText(uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            input.readBytes()
        } ?: throw IOException("Could not open file.")
        if (bytes.size > MAX_FILE_BYTES) {
            throw IOException("Text file is too large (max ${MAX_FILE_BYTES / 1024} KB).")
        }
        return bytes.toString(Charsets.UTF_8)
    }

    private fun extractPdfText(uri: Uri): String {
        ensurePdfBoxInitialized()
        return context.contentResolver.openInputStream(uri)?.use { input ->
            val bytes = input.readBytes()
            if (bytes.size > MAX_FILE_BYTES) {
                throw IOException("PDF is too large (max ${MAX_FILE_BYTES / 1024} KB).")
            }
            PDDocument.load(bytes).use { document ->
                val pageCount = document.numberOfPages
                if (pageCount > MAX_PDF_PAGES) {
                    throw IOException("PDF has too many pages (max $MAX_PDF_PAGES).")
                }
                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                    startPage = 1
                    endPage = pageCount
                }
                stripper.getText(document)
            }
        } ?: throw IOException("Could not open PDF.")
    }

    private fun ensurePdfBoxInitialized() {
        if (!pdfBoxInitialized) {
            PDFBoxResourceLoader.init(context.applicationContext)
            pdfBoxInitialized = true
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                return cursor.getString(index)?.trim().orEmpty()
            }
        }
        return uri.lastPathSegment.orEmpty()
    }

    companion object {
        private const val MIME_PDF = "application/pdf"
        const val MAX_FILE_BYTES = 2 * 1024 * 1024
        const val MAX_PDF_PAGES = 120
        const val MAX_TEXT_CHARS = 400_000

        @Volatile
        private var pdfBoxInitialized = false

        fun titleFromFilename(filename: String): String {
            val base = filename.substringAfterLast('/').trim()
            if (base.isEmpty()) return "Imported note"
            val withoutExt = base.substringBeforeLast('.').trim()
            return withoutExt.ifEmpty { base }.ifEmpty { "Imported note" }
        }

        fun normalizeExtractedText(text: String): String {
            return text
                .replace("\u0000", "")
                .replace(Regex("""\r\n?"""), "\n")
                .replace(Regex("""[ \t]+\n"""), "\n")
                .replace(Regex("""\n{3,}"""), "\n\n")
                .trim()
                .take(MAX_TEXT_CHARS)
        }
    }
}
