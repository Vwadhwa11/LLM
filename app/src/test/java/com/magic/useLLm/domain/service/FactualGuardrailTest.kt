package com.magic.useLLm.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FactualGuardrailTest {

    @Test
    fun generalKnowledgeFallbackWhenRagMisses() {
        assertTrue(
            FactualGuardrail.shouldUseGeneralKnowledgeFallback(
                ragEnabled = true,
                mayUseRag = true,
                usedRag = false,
            ),
        )
    }

    @Test
    fun noFallbackWhenRagHits() {
        assertFalse(
            FactualGuardrail.shouldUseGeneralKnowledgeFallback(
                ragEnabled = true,
                mayUseRag = true,
                usedRag = true,
            ),
        )
    }

    @Test
    fun noFallbackWhenRagDisabled() {
        assertFalse(
            FactualGuardrail.shouldUseGeneralKnowledgeFallback(
                ragEnabled = false,
                mayUseRag = true,
                usedRag = false,
            ),
        )
    }

    @Test
    fun portugueseDisclaimerLabel() {
        val label = FactualGuardrail.sourceDisclaimerLabel("o que é um átomo?")
        assertTrue(label.contains("material de estudo"))
    }

    @Test
    fun englishDisclaimerLabel() {
        val label = FactualGuardrail.sourceDisclaimerLabel("what is an atom?")
        assertTrue(label.contains("textbook"))
    }

    @Test
    fun generalKnowledgeAugmentationDoesNotMentionNotesFound() {
        val prompt = FactualGuardrail.augmentForGeneralKnowledge(
            "what is an atom?",
            UserPromptAugmenter.QueryKind.FACTUAL,
        )
        assertTrue(prompt.contains("general knowledge"))
        assertTrue(prompt.contains("what is an atom?"))
    }
}
