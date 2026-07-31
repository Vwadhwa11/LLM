package com.magic.useLLm.domain.service

/**
 * Decides when to run semantic RAG for a user turn.
 * Avoids loading the embedding model for greetings and very short messages.
 */
object RagQueryPolicy {

    const val MIN_QUERY_CHARS = 4

    private val greetingPattern = Regex(
        """(?i)^(hi|hello|hey|yo|oi|olá|ola|bom\s+dia|boa\s+tarde|boa\s+noite|e\s*aí|eae|thanks|thank\s+you|obrigad[oa])[!?.…\s]*$""",
    )

    fun shouldRetrieve(
        query: String,
        indexedChunkCount: Int,
        noteCount: Int = 0,
        recentUserMessages: List<String> = emptyList(),
    ): Boolean {
        val trimmed = query.trim()
        if (indexedChunkCount <= 0 && noteCount <= 0) return false
        if (trimmed.length < MIN_QUERY_CHARS) return false
        if (greetingPattern.matches(trimmed)) return false
        if (SafetyGuardrail.shouldSkipRag(trimmed, recentUserMessages)) return false
        return true
    }
}
