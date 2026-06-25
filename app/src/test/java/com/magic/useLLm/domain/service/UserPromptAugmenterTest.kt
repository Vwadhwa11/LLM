package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.UserPromptAugmenter
import com.magic.useLLm.domain.model.ModelPromptProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserPromptAugmenterTest {

    @Test
    fun trimsWhitespace() {
        assertEquals("Olá!", UserPromptAugmenter.augmentForModel("  Olá!  "))
    }

    @Test
    fun augmentsMathQuestionWithPlainTextRules() {
        val prompt = "x + 2 = 36 qual o valor de x?"
        val augmented = UserPromptAugmenter.augmentForModel(prompt)
        assertTrue(augmented.contains("plain text only"))
        assertTrue(augmented.endsWith(prompt))
        assertEquals(UserPromptAugmenter.QueryKind.MATH, UserPromptAugmenter.classify(prompt))
    }

    @Test
    fun augmentsFactualHistoryQuestion() {
        val prompt = "Quem foi Tiradentes?"
        val augmented = UserPromptAugmenter.augmentForModel(prompt)
        assertTrue(augmented.contains("IMPORTANT"))
        assertTrue(augmented.contains("do NOT invent"))
        assertTrue(augmented.endsWith(prompt))
        assertEquals(UserPromptAugmenter.QueryKind.FACTUAL, UserPromptAugmenter.classify(prompt))
    }

    @Test
    fun classifiesPoliticalQuestionAsFactual() {
        val prompt = "qual a atual situação politica do Brasil?"
        assertEquals(UserPromptAugmenter.QueryKind.FACTUAL, UserPromptAugmenter.classify(prompt))
    }

    @Test
    fun classifiesPhysicsQuestionAsFactual() {
        val prompt = "o que é a segunda lei de newton?"
        assertEquals(UserPromptAugmenter.QueryKind.FACTUAL, UserPromptAugmenter.classify(prompt))
    }

    @Test
    fun classifiesChemistryQuestionAsFactual() {
        val prompt = "o que é um átomo?"
        assertEquals(UserPromptAugmenter.QueryKind.FACTUAL, UserPromptAugmenter.classify(prompt))
    }

    @Test
    fun factualQuestionsUseLowerTemperature() {
        val profile = ModelPromptProfile.GEMMA_3_1B
        assertTrue(
            UserPromptAugmenter.temperatureFor(UserPromptAugmenter.QueryKind.FACTUAL, profile) <
                UserPromptAugmenter.temperatureFor(UserPromptAugmenter.QueryKind.GENERAL, profile),
        )
    }
}
