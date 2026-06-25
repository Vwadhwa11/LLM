package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.AssistantResponseSanitizer
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantResponseSanitizerTest {

    @Test
    fun stripLeadingAssistantLabel() {
        assertEquals(
            "The value of g is about 9.8 m/s².",
            AssistantResponseSanitizer.stripLeadingLabel("Assistant: The value of g is about 9.8 m/s²."),
        )
    }

    @Test
    fun streamingStripsSplitPrefix() {
        val stripper = AssistantResponseSanitizer.Streaming()
        assertEquals("", stripper.take("Assist"))
        assertEquals("", stripper.take("ant: "))
        assertEquals("Hello", stripper.take("Hello"))
        assertEquals("", stripper.flush())
    }

    @Test
    fun streamingDoesNotBlockAnswersStartingWithA() {
        val stripper = AssistantResponseSanitizer.Streaming()
        assertEquals("A major", stripper.take("A major"))
        assertEquals(" characteristic", stripper.take(" characteristic"))
    }

    @Test
    fun streamingDoesNotBlockAnswersStartingWithAs() {
        val stripper = AssistantResponseSanitizer.Streaming()
        assertEquals("As células", stripper.take("As células"))
    }
}
