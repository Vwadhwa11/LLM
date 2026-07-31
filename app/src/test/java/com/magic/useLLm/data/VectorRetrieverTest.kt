package com.magic.useLLm.data

import com.magic.useLLm.data.local.rag.ChunkWithEmbedding
import com.magic.useLLm.data.rag.VectorRetriever
import com.magic.useLLm.data.local.rag.EmbeddingVectorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorRetrieverTest {

    @Test
    fun searchReturnsMostSimilarChunk() {
        val query = floatArrayOf(1f, 0f, 0f)
        val index = listOf(
            chunk("a", "Canudos", floatArrayOf(1f, 0f, 0f)),
            chunk("b", "Math", floatArrayOf(0f, 1f, 0f)),
        )
        val retriever = VectorRetriever()
        val results = retriever.search(query, index, topK = 1, minSimilarity = 0.1f)
        assertEquals(1, results.size)
        assertEquals("Canudos", results.first().title)
    }

    @Test
    fun l2NormalizeProducesUnitVector() {
        val normalized = EmbeddingVectorUtils.l2Normalize(floatArrayOf(3f, 4f))
        val norm = kotlin.math.sqrt(normalized.sumOf { (it * it).toDouble() }).toFloat()
        assertTrue(norm in 0.99f..1.01f)
    }

    private fun chunk(id: String, title: String, embedding: FloatArray): ChunkWithEmbedding =
        ChunkWithEmbedding(
            chunkId = id,
            documentId = "doc",
            title = title,
            text = "body",
            embedding = EmbeddingVectorUtils.l2Normalize(embedding),
        )
}
