package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.ConversationPromptBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationPromptBuilderTest {

    @Test
    fun firstTurnUsesCurrentPromptOnly() {
        val prompt = ConversationPromptBuilder.build(
            priorTurns = emptyList(),
            currentPrompt = "Why does Earth orbit the Sun?",
        )
        assertEquals("Why does Earth orbit the Sun?", prompt)
    }

    @Test
    fun laterTurnIncludesCleanHistory() {
        val prompt = ConversationPromptBuilder.build(
            priorTurns = listOf(
                ConversationPromptBuilder.Turn(isUser = true, text = "Olá"),
                ConversationPromptBuilder.Turn(isUser = false, text = "Olá! Como posso ajudar?"),
            ),
            currentPrompt = "O que é fotossíntese?",
        )
        assertTrue(prompt.contains("Previous conversation:"))
        assertTrue(prompt.contains("Q: Olá"))
        assertTrue(prompt.contains("Olá! Como posso ajudar?"))
        assertTrue(prompt.endsWith("Q: O que é fotossíntese?"))
        assertTrue(prompt.contains("A: Olá! Como posso ajudar?"))
        assertFalse(prompt.contains("Student:"))
        assertFalse(prompt.contains("REFERENCE NOTES:"))
    }
}
