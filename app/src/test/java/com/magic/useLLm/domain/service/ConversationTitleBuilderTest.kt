package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.ConversationTitleBuilder
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationTitleBuilderTest {

    @Test
    fun fromFirstUserMessage_usesTrimmedText() {
        assertEquals(
            "What is photosynthesis?",
            ConversationTitleBuilder.fromFirstUserMessage("  What is photosynthesis?  "),
        )
    }

    @Test
    fun fromFirstUserMessage_truncatesLongText() {
        val longQuestion = "a".repeat(60)
        val title = ConversationTitleBuilder.fromFirstUserMessage(longQuestion)
        assertEquals(49, title.length)
        assertEquals(true, title.endsWith("…"))
    }

    @Test
    fun fromFirstUserMessage_emptyReturnsDefault() {
        assertEquals(ConversationTitleBuilder.DEFAULT_TITLE, ConversationTitleBuilder.fromFirstUserMessage("   "))
    }
}
