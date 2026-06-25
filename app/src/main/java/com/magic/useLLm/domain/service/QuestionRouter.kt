package com.magic.useLLm.data

import com.magic.useLLm.ModelPromptProfile

/**
 * Central routing for student questions before LLM inference.
 */
object QuestionRouter {

    enum class AnswerKind {
        MATH_TOOL,
        SCIENCE_TOOL,
        HISTORY_FACT,
        CIVICS_FACT,
        WORLD_LEADERS_FACT,
        RAG_REFUSAL,
        GENERAL_KNOWLEDGE,
        LLM,
    }

    data class ToolAnswer(
        val text: String,
        val kind: AnswerKind,
        val sourceNotes: List<String> = emptyList(),
    )

    data class LlmPlan(
        val queryKind: UserPromptAugmenter.QueryKind,
        val temperature: Double,
        val promptProfile: ModelPromptProfile,
        val mayUseRag: Boolean,
    )

    fun tryToolAnswer(query: String): ToolAnswer? {
        // Try system equations first (more specific than single equations)
        SystemMathToolRouter.tryAnswer(query)?.let {
            return ToolAnswer(it, AnswerKind.MATH_TOOL, listOf("System solver"))
        }
        CalculusToolRouter.tryAnswer(query)?.let {
            return ToolAnswer(it, AnswerKind.MATH_TOOL, listOf("Calculus"))
        }
        CodingToolRouter.tryAnswer(query)?.let {
            return ToolAnswer(it, AnswerKind.LLM, listOf("Python example"))
        }
        MathToolRouter.tryAnswer(query)?.let {
            return ToolAnswer(it, AnswerKind.MATH_TOOL, listOf("Calculator"))
        }
        ScienceToolRouter.tryAnswer(query)?.let {
            return ToolAnswer(it, AnswerKind.SCIENCE_TOOL, listOf("Science formulas"))
        }
        BrazilHistoryFactRouter.tryAnswer(query)?.let {
            return ToolAnswer(it, AnswerKind.HISTORY_FACT, listOf("Brasil — História e Cívica"))
        }
        BrazilCivicsFactRouter.tryAnswer(query)?.let {
            return ToolAnswer(it, AnswerKind.CIVICS_FACT, listOf("Brasil — Presidentes"))
        }
        WorldLeadersFactRouter.tryAnswer(query)?.let {
            return ToolAnswer(it, AnswerKind.WORLD_LEADERS_FACT, listOf("World leaders"))
        }
        TechCEOFactRouter.tryAnswer(query)?.let {
            return ToolAnswer(it, AnswerKind.GENERAL_KNOWLEDGE, listOf("Tech CEOs"))
        }
        return null
    }

    fun planLlm(
        query: String,
        profile: ModelPromptProfile,
        ragEnabled: Boolean,
        mayUseRag: Boolean,
    ): LlmPlan {
        val kind = UserPromptAugmenter.classify(query)
        return LlmPlan(
            queryKind = kind,
            temperature = UserPromptAugmenter.temperatureFor(kind, profile),
            promptProfile = profile,
            mayUseRag = ragEnabled && mayUseRag,
        )
    }
}
