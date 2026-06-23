package com.magic.useLLm

/**
 * Per-model limits for RAG context, chat history, and sampling.
 * Small models (e.g. Gemma 3 1B) need tighter budgets to stay on-topic.
 */
data class ModelPromptProfile(
    val maxRagContextChars: Int,
    val ragTopK: Int,
    val maxHistoryTurns: Int,
    val maxHistoryChars: Int,
    val temperature: Double,
    val topP: Double,
    val minRelevanceSimilarity: Float = 0.35f,
    val factualTemperature: Double = 0.2,
    /** Hard cap on assistant answer length (chars) to limit heat and repetition loops. */
    val maxAnswerChars: Int = LlmContextLimits.DEFAULT_MAX_ANSWER_CHARS,
) {
    companion object {
        val GEMMA_3_1B = ModelPromptProfile(
            maxRagContextChars = 3400,
            ragTopK = 2,
            maxHistoryTurns = 2,
            maxHistoryChars = 2000,
            temperature = 0.4,
            topP = 0.88,
            minRelevanceSimilarity = 0.40f,
            factualTemperature = 0.15,
        )

        val QWEN_3_0_6B = ModelPromptProfile(
            maxRagContextChars = 2400,
            ragTopK = 3,
            maxHistoryTurns = 3,
            maxHistoryChars = 1800,
            temperature = 0.55,
            topP = 0.90,
            minRelevanceSimilarity = 0.35f,
            factualTemperature = 0.2,
        )

        val GEMMA_4_E2B = ModelPromptProfile(
            maxRagContextChars = 6000,
            ragTopK = 4,
            maxHistoryTurns = 4,
            maxHistoryChars = 3500,
            temperature = 0.5,
            topP = 0.90,
            minRelevanceSimilarity = 0.35f,
            factualTemperature = 0.25,
        )

        /** ≤5 GB total RAM — accuracy over length. */
        val QWEN_2_5_1_5B_CONSTRAINED = ModelPromptProfile(
            maxRagContextChars = 1400,
            ragTopK = 1,
            maxHistoryTurns = 0,
            maxHistoryChars = 0,
            temperature = 0.25, // Lower for maximum accuracy on constrained devices
            topP = 0.8, // Slightly lower topP for more focused responses
            minRelevanceSimilarity = 0.4f, // Higher similarity threshold for better RAG precision
            factualTemperature = 0.08, // Very low for factual accuracy
            maxAnswerChars = 700,
        )

        /** >5 GB total RAM — relaxed context within tier token caps. */
        val QWEN_2_5_1_5B_STANDARD = ModelPromptProfile(
            maxRagContextChars = 2400,
            ragTopK = 2,
            maxHistoryTurns = 2,
            maxHistoryChars = 1800,
            temperature = 0.3, // Reduced for better accuracy
            topP = 0.85,
            minRelevanceSimilarity = 0.38f,
            factualTemperature = 0.1, // Lower for more consistent facts
            maxAnswerChars = 900,
        )

        /** Default / legacy — prefer [QWEN_2_5_1_5B_CONSTRAINED] or [QWEN_2_5_1_5B_STANDARD]. */
        val QWEN_2_5_1_5B = QWEN_2_5_1_5B_CONSTRAINED

        val GEMMA_3_270M = ModelPromptProfile(
            maxRagContextChars = 1500,
            ragTopK = 1,
            maxHistoryTurns = 0,
            maxHistoryChars = 800,
            temperature = 0.45,
            topP = 0.88,
            minRelevanceSimilarity = 0.45f,
            factualTemperature = 0.15,
            maxAnswerChars = 550,
        )
    }
}
