package com.magic.useLLm.data.rag

import com.magic.useLLm.domain.service.RagQueryExpander
import com.magic.useLLm.domain.service.RagQueryPolicy
import com.magic.useLLm.domain.service.KeywordScorer
import com.magic.useLLm.domain.service.MobilePerformanceConfig
import com.magic.useLLm.domain.service.RagPromptBuilder
import com.magic.useLLm.domain.model.RagPromptResult
import com.magic.useLLm.domain.model.ModelPromptProfile
import com.magic.useLLm.data.local.rag.ChunkWithEmbedding
import com.magic.useLLm.data.local.rag.RagDao
import com.magic.useLLm.data.llm.EmbeddingSession
import com.magic.useLLm.data.llm.EmbeddingLoadException
import com.magic.useLLm.domain.repository.EmbeddingModelRepository
import com.magic.useLLm.data.local.rag.RagSourceType

class SemanticRagService(
    private val dao: RagDao,
    private val embeddingSession: EmbeddingSession,
    private val vectorRetriever: VectorRetriever,
    private val embeddingRepository: EmbeddingModelRepository,
) {

    data class RetrievedChunk(
        val chunkId: String,
        val title: String,
        val text: String,
        val similarity: Float,
    )

    suspend fun noteChunkCount(): Int = dao.chunkCountBySource(RagSourceType.NOTE.name)

    fun invalidateIndexCache() {
        vectorRetriever.invalidateCache()
    }

    suspend fun retrieveChunks(
        query: String,
        profile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B,
        expandQuery: Boolean = false,
    ): List<RetrievedChunk> {
        val trimmed = query.trim()
        if (!RagQueryPolicy.shouldRetrieve(trimmed, noteChunkCount(), noteCount = 0)) return emptyList()
        if (!embeddingRepository.isDownloaded()) return emptyList()

        val searchQuery = if (expandQuery) RagQueryExpander.expand(trimmed) else trimmed
        val index = vectorRetriever.loadIndex()
        if (index.isEmpty()) return emptyList()

        val metadataHints = inferMetadataFilters(searchQuery, index)

        return try {
            val keywordScored = KeywordScorer.scoreChunks(
                chunks = index,
                query = searchQuery,
                titleSelector = { it.title },
                textSelector = { it.text },
                subjectSelector = { it.subject },
                chapterSelector = { it.chapter },
                gradeSelector = { it.grade },
            )

            val vectorSearchPool = selectVectorSearchPool(index, keywordScored)

            embeddingSession.ensureLoaded()
            val queryEmbedding = embeddingSession.embedQuery(searchQuery)
            val vectorResults = vectorRetriever.search(
                queryEmbedding = queryEmbedding,
                index = vectorSearchPool,
                topK = MobilePerformanceConfig.VECTOR_CANDIDATE_K,
                minSimilarity = MIN_SIMILARITY,
                subjectFilter = metadataHints.subject,
                chapterFilter = metadataHints.chapter,
            )

            val vectorRankedIds = vectorResults.map { it.chunkId }
            val keywordRankedIds = keywordScored.map { it.chunk.chunkId }
            val fusedScores = KeywordScorer.reciprocalRankFusion(vectorRankedIds, keywordRankedIds)

            val chunkById = index.associateBy { it.chunkId }
            val similarityById = vectorResults.associate { it.chunkId to it.similarity }

            val ranked = fusedScores.entries
                .sortedByDescending { it.value }
                .take(profile.ragTopK)
                .mapNotNull { (chunkId, _) ->
                    val chunk = chunkById[chunkId] ?: return@mapNotNull null
                    RetrievedChunk(
                        chunkId = chunkId,
                        title = chunk.title,
                        text = chunk.text,
                        similarity = similarityById[chunkId] ?: 0f,
                    )
                }

            val bestSimilarity = ranked.maxOfOrNull { it.similarity } ?: 0f
            val queryMeaningful = KeywordScorer.meaningfulTokenCount(trimmed)
            val hasStrongKeywordHit = KeywordScorer.isRelevant(keywordScored.firstOrNull(), queryMeaningful)
            if (bestSimilarity < profile.minRelevanceSimilarity && !hasStrongKeywordHit) {
                emptyList()
            } else {
                ranked
            }
        } catch (_: EmbeddingLoadException) {
            emptyList()
        } finally {
            embeddingSession.close()
        }
    }

    suspend fun buildPrompt(
        userMessage: String,
        profile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B,
    ): String = buildPromptResult(userMessage, profile).prompt

    suspend fun buildPromptResult(
        userMessage: String,
        profile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B,
        expandQuery: Boolean = false,
    ): RagPromptResult {
        val trimmed = userMessage.trim()
        if (trimmed.isEmpty()) return RagPromptResult.withoutRag(userMessage)

        val chunks = retrieveChunks(trimmed, profile, expandQuery)
        if (chunks.isEmpty()) return RagPromptResult.withoutRag(trimmed)

        var used = 0
        val selected = mutableListOf<RetrievedChunk>()
        for (chunk in chunks) {
            val block = chunk.text.length + chunk.title.length + 12
            if (selected.isNotEmpty() && used + block > profile.maxRagContextChars) break
            selected.add(chunk)
            used += block
            if (selected.size >= profile.ragTopK) break
        }
        if (selected.isEmpty()) return RagPromptResult.withoutRag(trimmed)

        return RagPromptBuilder.buildResult(
            userMessage = trimmed,
            chunks = selected.map { RagPromptBuilder.Chunk(it.title, it.text) },
        )
    }

    private fun inferMetadataFilters(
        query: String,
        index: List<ChunkWithEmbedding>,
    ): MetadataHints {
        val queryTokens = KeywordScorer.tokenize(query)
        if (queryTokens.isEmpty()) return MetadataHints()

        val subjects = index.map { it.subject }.filter { it.isNotBlank() }.distinct()
        val chapters = index.map { it.chapter }.filter { it.isNotBlank() }.distinct()

        val subject = subjects.firstOrNull { subject ->
            queryTokens.any { token ->
                subject.lowercase().contains(token) ||
                    token in subject.lowercase().split(Regex("""\s+"""))
            }
        }

        val chapter = chapters.firstOrNull { chapter ->
            queryTokens.any { token ->
                chapter.lowercase().contains(token) ||
                    token in chapter.lowercase().split(Regex("""\s+"""))
            }
        }

        return MetadataHints(
            subject = subject?.takeIf { it.isNotBlank() },
            chapter = chapter?.takeIf { it.isNotBlank() },
        )
    }

    private data class MetadataHints(
        val subject: String? = null,
        val chapter: String? = null,
    )

    private fun selectVectorSearchPool(
        index: List<ChunkWithEmbedding>,
        keywordScored: List<KeywordScorer.ScoredChunk<ChunkWithEmbedding>>,
    ): List<ChunkWithEmbedding> {
        if (index.size <= MobilePerformanceConfig.KEYWORD_PREFILTER_THRESHOLD) return index
        val topIds = keywordScored
            .take(MobilePerformanceConfig.KEYWORD_PREFILTER_K)
            .map { it.chunk.chunkId }
            .toSet()
        val filtered = index.filter { it.chunkId in topIds }
        return filtered.ifEmpty { index }
    }

    companion object {
        const val MIN_SIMILARITY = 0.20f
        const val MIN_QUERY_CHARS = 4
    }
}
