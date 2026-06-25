package com.magic.useLLm.data

import com.magic.useLLm.domain.service.KeywordScorer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridRetrieverTest {

    @Test
    fun reciprocalRankFusionPrefersChunksInBothLists() {
        val fused = KeywordScorer.reciprocalRankFusion(
            vectorRankedIds = listOf("a", "b", "c"),
            keywordRankedIds = listOf("b", "d", "a"),
        )
        assertTrue((fused["b"] ?: 0f) > (fused["c"] ?: 0f))
        assertTrue((fused["b"] ?: 0f) > (fused["d"] ?: 0f))
        assertEquals("b", fused.entries.maxBy { it.value }.key)
    }

    @Test
    fun keywordScorerFindsPortugueseOverlap() {
        data class Chunk(val title: String, val text: String, val subject: String = "")

        val scored = KeywordScorer.scoreChunks(
            chunks = listOf(
                Chunk("Biologia", "A mitose é a divisão celular.", "Biologia"),
                Chunk("História", "Canudos ficava na Bahia.", "História"),
            ),
            query = "O que é mitose?",
            titleSelector = { it.title },
            textSelector = { it.text },
            subjectSelector = { it.subject },
        )
        assertEquals("Biologia", scored.first().chunk.title)
    }
}
