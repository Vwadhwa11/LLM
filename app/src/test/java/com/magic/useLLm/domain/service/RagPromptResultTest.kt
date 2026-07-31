package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.model.RagPromptResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RagPromptResultTest {

    @Test
    fun filtersBadSourceTitles() {
        val result = RagPromptResult(
            prompt = "test",
            sourceTitles = listOf(
                "Brasil — História e Cívica",
                "quem foi tiradentes",
                "independence of Brazil",
            ),
            usedRagContext = true,
        )
        val titles = result.displaySourceTitles()
        assertEquals(1, titles.size)
        assertEquals("Brasil — História e Cívica", titles.single())
    }
}
