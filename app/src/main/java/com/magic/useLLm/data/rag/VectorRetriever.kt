package com.magic.useLLm.data.rag

import com.magic.useLLm.data.local.rag.ChunkEmbeddingRow
import com.magic.useLLm.data.local.rag.ChunkWithEmbedding
import com.magic.useLLm.data.local.rag.EmbeddingVectorUtils
import com.magic.useLLm.data.local.rag.RagDao
import com.magic.useLLm.data.local.rag.RagSourceType
import com.magic.useLLm.domain.model.EmbeddingModelCatalog
import com.magic.useLLm.domain.service.MobilePerformanceConfig

class VectorRetriever(
    private val dao: RagDao? = null,
    private val embeddingModelId: String = EmbeddingModelCatalog.default.id,
) {

    data class ScoredChunk(
        val chunkId: String,
        val title: String,
        val text: String,
        val subject: String,
        val chapter: String,
        val grade: String,
        val similarity: Float,
    )

    @Volatile
    private var cachedIndex: List<ChunkWithEmbedding>? = null

    fun invalidateCache() {
        cachedIndex = null
    }

    suspend fun loadIndex(): List<ChunkWithEmbedding> {
        cachedIndex?.let { return it }
        val database = dao ?: error("RagDao required for loadIndex()")
        val index = database.getChunksWithEmbeddingsForSource(
            embeddingModelId,
            RagSourceType.NOTE.name,
        ).map { row ->
            row.toChunkWithEmbedding()
        }
        cachedIndex = index
        return index
    }

    fun search(
        queryEmbedding: FloatArray,
        index: List<ChunkWithEmbedding>,
        topK: Int = MobilePerformanceConfig.VECTOR_CANDIDATE_K,
        minSimilarity: Float = SemanticRagService.MIN_SIMILARITY,
        subjectFilter: String? = null,
        chapterFilter: String? = null,
    ): List<ScoredChunk> {
        if (index.isEmpty()) return emptyList()
        val normalizedQuery = EmbeddingVectorUtils.l2Normalize(queryEmbedding)
        val candidates = filterByMetadata(index, subjectFilter, chapterFilter)
        val searchPool = candidates.ifEmpty { index }

        return searchPool
            .map { chunk ->
                val similarity = EmbeddingVectorUtils.cosineSimilarity(normalizedQuery, chunk.embedding)
                ScoredChunk(
                    chunkId = chunk.chunkId,
                    title = chunk.title,
                    text = chunk.text,
                    subject = chunk.subject,
                    chapter = chunk.chapter,
                    grade = chunk.grade,
                    similarity = similarity,
                ) to similarity
            }
            .filter { it.second >= minSimilarity }
            .sortedByDescending { it.second }
            .take(topK)
            .map { it.first }
    }

    private fun filterByMetadata(
        index: List<ChunkWithEmbedding>,
        subjectFilter: String?,
        chapterFilter: String?,
    ): List<ChunkWithEmbedding> {
        if (subjectFilter.isNullOrBlank() && chapterFilter.isNullOrBlank()) return index
        val filtered = index.filter { chunk ->
            val subjectMatch = subjectFilter.isNullOrBlank() ||
                chunk.subject.equals(subjectFilter, ignoreCase = true) ||
                chunk.title.contains(subjectFilter, ignoreCase = true)
            val chapterMatch = chapterFilter.isNullOrBlank() ||
                chunk.chapter.equals(chapterFilter, ignoreCase = true) ||
                chunk.title.contains(chapterFilter, ignoreCase = true)
            subjectMatch && chapterMatch
        }
        return filtered
    }

    private fun ChunkEmbeddingRow.toChunkWithEmbedding(): ChunkWithEmbedding =
        ChunkWithEmbedding(
            chunkId = chunkId,
            documentId = documentId,
            title = title,
            text = text,
            subject = subject,
            chapter = chapter,
            grade = grade,
            sourceType = sourceType,
            embedding = EmbeddingVectorUtils.bytesToFloatArray(embedding, dim),
        )
}
