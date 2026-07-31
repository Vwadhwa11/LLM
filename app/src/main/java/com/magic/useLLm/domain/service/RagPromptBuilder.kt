package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.model.RagPromptResult
object RagPromptBuilder {

    const val SNIPPETS_MARKER = "REFERENCE NOTES:"

    fun buildResult(
        userMessage: String,
        chunks: List<Chunk>,
    ): RagPromptResult {
        val trimmed = userMessage.trim()
        if (trimmed.isEmpty() || chunks.isEmpty()) {
            return RagPromptResult.withoutRag(trimmed)
        }
        val prompt = build(trimmed, chunks)
        val sources = chunks.map { it.title }.distinct()
        return RagPromptResult(prompt = prompt, sourceTitles = sources, usedRagContext = true)
    }

    fun build(
        userMessage: String,
        chunks: List<Chunk>,
    ): String {
        val trimmed = userMessage.trim()
        if (trimmed.isEmpty() || chunks.isEmpty()) return trimmed

        return buildString {
            appendLine("Use ONLY the notes below. Same language as the question.")
            appendLine("Keep the answer short: at most 6 sentences. Do not repeat yourself.")
            appendLine("If not in the notes, say you do not have that in your textbook.")
            appendLine()
            appendLine(SNIPPETS_MARKER)
            chunks.forEachIndexed { index, chunk ->
                append(index + 1)
                append(". ")
                append(chunk.title)
                append(": ")
                append(chunk.text.trim().replace('\n', ' '))
                appendLine()
            }
            appendLine()
            append("STUDENT QUESTION:")
            appendLine()
            append(trimmed)
        }.trim()
    }

    fun hasRagContext(prompt: String): Boolean =
        prompt.contains(SNIPPETS_MARKER) ||
            prompt.contains("Trechos de referência") ||
            prompt.contains("Reference snippets")

    data class Chunk(
        val title: String,
        val text: String,
    )
}
