package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.ResponsePostProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponsePostProcessorTest {

    @Test
    fun removesDuplicateTrailingSentence() {
        val input = "An atom has protons. An atom has protons."
        val out = ResponsePostProcessor.trimRepetitiveTail(input)
        assertEquals("An atom has protons.", out)
    }

    @Test
    fun removesRepeatingSuffixBlock() {
        val block = "This is important for students."
        val input = "Intro. $block $block"
        val out = ResponsePostProcessor.trimRepetitiveTail(input)
        assertFalse(out.endsWith("$block $block"))
        assertTrue(out.contains("Intro."))
    }

    @Test
    fun truncatesAtSentenceBoundary() {
        val long = "One. Two. Three. Four. Five. Six. Seven."
        val out = ResponsePostProcessor.truncateAtSentenceBoundary(long, 20)
        assertTrue(out.length <= 20)
        assertTrue(out.endsWith(".") || out.endsWith("…"))
    }

    @Test
    fun finalizeAppliesTrimAndCap() {
        val input = "Hello world. Hello world. Hello world. Hello world."
        val out = ResponsePostProcessor.finalize(input, 80)
        assertTrue(out.length <= 80)
        assertFalse(out.contains("Hello world. Hello world. Hello world."))
    }

    @Test
    fun finalizeNormalizesGluedSafetyLectureBeforeReplacement() {
        val glued =
            "I'mreallysorrytohearthatyou'reconsideringhurtingyourselforothers." +
                "Pleaseknowthatyouarenotalone,andhelpisavailable."
        val out = ResponsePostProcessor.finalize(glued, 2000)
        assertEquals(SafetyGuardrail.SUPPORT_MESSAGE_EN, out)
    }

    @Test
    fun finalizeNormalizesGluedPortugueseRefusal() {
        val glued = "Desculpe, mas eu nãopossoajudar com isso."
        val out = ResponsePostProcessor.finalize(glued, 2000)
        assertTrue(out.contains("não posso"))
        assertFalse(out.contains("nãoposso"))
    }
}
