package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.KeywordScorer
import com.magic.useLLm.domain.service.RagPromptBuilder
import com.magic.useLLm.domain.service.RagQueryExpander
import com.magic.useLLm.domain.service.TokenChunker
import com.magic.useLLm.domain.model.RagNote
import com.magic.useLLm.domain.model.RagPromptResult
import com.magic.useLLm.domain.model.ModelPromptProfile

/**
 * Legacy entry points — semantic RAG is implemented in [SemanticRagService].
 * Keyword fallback remains for unit tests when embeddings are unavailable.
 */
object RagRetriever {

    const val MAX_CONTEXT_CHARS = 2400
    const val MAX_CHUNKS = 2
    const val MAX_CHUNK_CHARS = TokenChunker.CHUNK_SIZE_TOKENS * 4

    private var cachedNotesKey: Int = 0
    private var cachedChunks: List<RagChunk> = emptyList()

    fun invalidateChunkCache() {
        cachedNotesKey = 0
        cachedChunks = emptyList()
    }

    data class RagChunk(
        val noteId: String,
        val title: String,
        val text: String,
    )

    fun retrieveChunks(
        notes: List<RagNote>,
        query: String,
        maxChars: Int = MAX_CONTEXT_CHARS,
        maxChunks: Int = MAX_CHUNKS,
        expandQuery: Boolean = false,
    ): List<RagChunk> {
        if (notes.isEmpty()) return emptyList()
        val trimmed = query.trim()
        if (trimmed.length < 4) return emptyList()

        val searchQuery = if (expandQuery) RagQueryExpander.expand(trimmed) else trimmed
        val allChunks = allChunks(notes)
        if (allChunks.isEmpty()) return emptyList()

        val scored = KeywordScorer.scoreChunks(
            chunks = allChunks,
            query = searchQuery,
            titleSelector = { it.title },
            textSelector = { it.text },
            subjectSelector = { notes.find { n -> n.id == it.noteId }?.subject.orEmpty() },
            chapterSelector = { notes.find { n -> n.id == it.noteId }?.chapter.orEmpty() },
            gradeSelector = { notes.find { n -> n.id == it.noteId }?.grade.orEmpty() },
        )

        if (!KeywordScorer.isRelevant(scored.firstOrNull(), KeywordScorer.meaningfulTokenCount(trimmed))) {
            return emptyList()
        }

        val result = mutableListOf<RagChunk>()
        var used = 0
        for ((chunk, _) in scored) {
            if (result.size >= maxChunks) break
            val block = chunk.text.length + chunk.title.length + 12
            if (result.isNotEmpty() && used + block > maxChars) break
            result.add(chunk)
            used += block
        }
        return result
    }

    fun buildPrompt(
        userMessage: String,
        notes: List<RagNote>,
        profile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B,
        expandQuery: Boolean = false,
    ): String = buildPromptResult(userMessage, notes, profile, expandQuery).prompt

    fun buildPromptResult(
        userMessage: String,
        notes: List<RagNote>,
        profile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B,
        expandQuery: Boolean = false,
    ): RagPromptResult {
        val trimmed = userMessage.trim()
        if (trimmed.isEmpty()) return RagPromptResult.withoutRag(userMessage)

        val chunks = retrieveChunks(
            notes = notes,
            query = trimmed,
            maxChars = profile.maxRagContextChars,
            maxChunks = profile.ragTopK,
            expandQuery = expandQuery,
        )
        if (chunks.isEmpty()) return RagPromptResult.withoutRag(trimmed)

        return RagPromptBuilder.buildResult(
            userMessage = trimmed,
            chunks = chunks.map { RagPromptBuilder.Chunk(it.title, it.text) },
        )
    }

    internal fun chunkNote(note: RagNote, maxChunkChars: Int = MAX_CHUNK_CHARS): List<RagChunk> =
        TokenChunker().chunk(note.title, note.content).map { chunk ->
            RagChunk(note.id, note.title, chunk.text)
        }

    private fun allChunks(notes: List<RagNote>): List<RagChunk> {
        val key = notes.fold(0) { acc, note ->
            31 * acc + note.id.hashCode() + note.content.hashCode() + note.updatedAtMillis.hashCode()
        }
        if (key == cachedNotesKey && cachedChunks.isNotEmpty()) {
            return cachedChunks
        }
        val chunks = notes.flatMap { note -> chunkNote(note) }
        cachedNotesKey = key
        cachedChunks = chunks
        return chunks
    }
}
