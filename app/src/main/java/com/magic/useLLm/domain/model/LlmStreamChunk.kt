package com.magic.useLLm.domain.model

/** One streamed slice split into reasoning vs student-facing answer (Qwen3). */
data class LlmStreamChunk(
    val thinkingText: String = "",
    val answerText: String = "",
    /** When true, [answerText] replaces the assistant bubble instead of appending. */
    val replaceAnswer: Boolean = false,
) {
    val isEmpty: Boolean
        get() = thinkingText.isEmpty() && answerText.isEmpty()
}
