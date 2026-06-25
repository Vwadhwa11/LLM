package com.magic.useLLm.domain.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FactualGuardrailTest {

    @Test
    fun generalKnowledgeFallbackWhenRagMissesNonFactual() {
        assertTrue(
            FactualGuardrail.shouldUseGeneralKnowledgeFallback(
                ragEnabled = true,
                mayUseRag = true,
                usedRag = false,
                queryKind = UserPromptAugmenter.QueryKind.GENERAL,
            ),
        )
    }

    @Test
    fun noGeneralKnowledgeFallbackForFactualWhenRagMisses() {
        assertFalse(
            FactualGuardrail.shouldUseGeneralKnowledgeFallback(
                ragEnabled = true,
                mayUseRag = true,
                usedRag = false,
                queryKind = UserPromptAugmenter.QueryKind.FACTUAL,
            ),
        )
    }

    @Test
    fun refuseWithoutContextForFactualRagMiss() {
        assertTrue(
            FactualGuardrail.shouldRefuseWithoutContext(
                ragEnabled = true,
                mayUseRag = true,
                usedRag = false,
                queryKind = UserPromptAugmenter.QueryKind.FACTUAL,
            ),
        )
    }

    @Test
    fun noRefuseWhenRagHits() {
        assertFalse(
            FactualGuardrail.shouldRefuseWithoutContext(
                ragEnabled = true,
                mayUseRag = true,
                usedRag = true,
                queryKind = UserPromptAugmenter.QueryKind.FACTUAL,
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
                queryKind = UserPromptAugmenter.QueryKind.FACTUAL,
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
                queryKind = UserPromptAugmenter.QueryKind.GENERAL,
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
    fun portugueseRefusalWithoutContext() {
        val msg = FactualGuardrail.refusalWithoutContextMessage("onde fica o Equador?")
        assertTrue(msg.contains("material de estudo"))
    }

    @Test
    fun englishRefusalWithoutContext() {
        val msg = FactualGuardrail.refusalWithoutContextMessage("where is Ecuador?")
        assertTrue(msg.contains("textbook"))
    }

    @Test
    fun generalKnowledgeAugmentationDoesNotMentionNotesFound() {
        val prompt = FactualGuardrail.augmentForGeneralKnowledge(
            "what is an atom?",
            UserPromptAugmenter.QueryKind.GENERAL,
        )
        assertTrue(prompt.contains("general knowledge"))
        assertTrue(prompt.contains("what is an atom?"))
    }
}
