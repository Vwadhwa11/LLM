package com.magic.useLLm.data

import com.magic.useLLm.data.platform.DeviceMemoryGuard
import com.magic.useLLm.domain.model.LlmContextLimits
import com.magic.useLLm.domain.model.ModelPromptProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMemoryGuardTest {

    @Test
    fun memoryTier_tokenCaps_matchPlan() {
        assertEquals(LlmContextLimits.FOUR_GB_MAX_TOKENS, DeviceMemoryGuard.MemoryTier.FOUR_GB.maxNumTokens)
        assertEquals(LlmContextLimits.SIX_GB_MAX_TOKENS, DeviceMemoryGuard.MemoryTier.SIX_GB.maxNumTokens)
        assertEquals(LlmContextLimits.EIGHT_GB_MAX_TOKENS, DeviceMemoryGuard.MemoryTier.EIGHT_GB_PLUS.maxNumTokens)
    }

    @Test
    fun memoryTier_inputPromptCaps_matchPlan() {
        assertEquals(LlmContextLimits.FOUR_GB_MAX_INPUT_PROMPT_CHARS, DeviceMemoryGuard.MemoryTier.FOUR_GB.maxInputPromptChars)
        assertEquals(LlmContextLimits.SIX_GB_MAX_INPUT_PROMPT_CHARS, DeviceMemoryGuard.MemoryTier.SIX_GB.maxInputPromptChars)
        assertEquals(LlmContextLimits.EIGHT_GB_MAX_INPUT_PROMPT_CHARS, DeviceMemoryGuard.MemoryTier.EIGHT_GB_PLUS.maxInputPromptChars)
    }

    @Test
    fun compactArtifact_onlyOnFourAndSixGbTiers() {
        assertTrue(DeviceMemoryGuard.MemoryTier.FOUR_GB.usesCompactArtifact)
        assertTrue(DeviceMemoryGuard.MemoryTier.SIX_GB.usesCompactArtifact)
        assertTrue(!DeviceMemoryGuard.MemoryTier.EIGHT_GB_PLUS.usesCompactArtifact)
    }

    @Test
    fun qwenPromptProfiles_differByHistoryAndRag() {
        val constrained = ModelPromptProfile.QWEN_2_5_1_5B_CONSTRAINED
        val standard = ModelPromptProfile.QWEN_2_5_1_5B_STANDARD
        assertEquals(0, constrained.maxHistoryTurns)
        assertEquals(2, standard.maxHistoryTurns)
        assertEquals(1, constrained.ragTopK)
        assertEquals(2, standard.ragTopK)
        assertTrue(standard.maxAnswerChars > constrained.maxAnswerChars)
    }
}
