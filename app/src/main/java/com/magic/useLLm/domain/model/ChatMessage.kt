package com.magic.useLLm.domain.model

enum class MessageRole {
    User,
    Assistant,
}

data class ChatMessage(
    val id: Long,
    val role: MessageRole,
    val text: String,
    val thinkingText: String = "",
    /** Study notes used for this answer (shown in UI; not persisted across app restarts). */
    val sourceNotes: List<String> = emptyList(),
    val answerKind: AnswerKind? = null,
)

enum class AnswerKind {
    MATH_TOOL,
    SCIENCE_TOOL,
    HISTORY_FACT,
    CIVICS_FACT,
    WORLD_LEADERS_FACT,
    RAG_REFUSAL,
    SAFETY_REFUSAL,
    GENERAL_KNOWLEDGE,
    LLM,
}
