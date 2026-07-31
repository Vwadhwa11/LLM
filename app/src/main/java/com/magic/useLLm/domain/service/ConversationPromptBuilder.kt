package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.model.LlmContextLimits
import com.magic.useLLm.domain.model.ModelPromptProfile

/**
 * Builds a single-turn prompt with a short clean history block.
 * Resets the LiteRT conversation each turn so RAG wrappers are not replayed in context.
 */
object ConversationPromptBuilder {

    data class Turn(
        val isUser: Boolean,
        val text: String,
    )

    fun build(
        priorTurns: List<Turn>,
        currentPrompt: String,
        profile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B,
        maxInputChars: Int = LlmContextLimits.MAX_INPUT_PROMPT_CHARS,
    ): String {
        val trimmed = currentPrompt.trim()
        if (trimmed.isEmpty()) return currentPrompt

        val skipHistoryForLongRag = trimmed.length > profile.maxRagContextChars / 2
        val history = if (skipHistoryForLongRag) "" else formatHistory(priorTurns, profile)
        if (history.isEmpty()) return trimToInputBudget(trimmed, maxInputChars)

        val built = buildString {
            appendLine("Previous conversation:")
            append(history)
            appendLine()
            append("Q: ")
            append(trimmed)
        }.trim()

        return if (built.length <= maxInputChars) {
            built
        } else {
            trimToInputBudget(built, maxInputChars)
        }
    }

    private fun trimToInputBudget(prompt: String, maxInputChars: Int): String {
        if (prompt.length <= maxInputChars) return prompt
        val marker = "Q: "
        val studentIdx = prompt.lastIndexOf(marker)
        if (studentIdx < 0) {
            return prompt.take(maxInputChars)
        }
        val prefix = prompt.substring(0, studentIdx)
        val question = prompt.substring(studentIdx + marker.length)
        val maxQuestionChars = (maxInputChars - prefix.length - marker.length)
            .coerceAtLeast(200)
        return prefix + marker + question.take(maxQuestionChars)
    }

    private fun formatHistory(
        turns: List<Turn>,
        profile: ModelPromptProfile,
    ): String {
        if (turns.isEmpty()) return ""

        val recent = turns.takeLast(profile.maxHistoryTurns * 2)
        val blocks = mutableListOf<String>()
        var usedChars = 0

        for (turn in recent.asReversed()) {
            val text = turn.text.trim()
            if (text.isEmpty()) continue
            val line = if (turn.isUser) "Q: $text" else "A: $text"
            if (blocks.isNotEmpty() && usedChars + line.length > profile.maxHistoryChars) break
            blocks.add(line)
            usedChars += line.length
        }

        return blocks.asReversed().joinToString(separator = "\n")
    }
}
