package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.RagPromptBuilder
import org.junit.Assert.assertTrue
import org.junit.Test

class RagPromptBuilderTest {

    @Test
    fun promptIncludesReferenceChunksAndQuestion() {
        val prompt = RagPromptBuilder.build(
            userMessage = "O que é mitose?",
            chunks = listOf(RagPromptBuilder.Chunk("Biologia", "A mitose divide a célula.")),
        )
        assertTrue(prompt.contains("REFERENCE NOTES:"))
        assertTrue(prompt.contains("Use ONLY the notes below"))
        assertTrue(prompt.contains("STUDENT QUESTION:"))
        assertTrue(prompt.contains("mitose divide a célula"))
    }

    @Test
    fun buildResultIncludesSourceTitles() {
        val result = RagPromptBuilder.buildResult(
            userMessage = "O que é mitose?",
            chunks = listOf(RagPromptBuilder.Chunk("Biologia — Fundamentos", "A mitose divide a célula.")),
        )
        assertTrue(result.usedRagContext)
        assertTrue(result.sourceTitles.contains("Biologia — Fundamentos"))
    }
}
