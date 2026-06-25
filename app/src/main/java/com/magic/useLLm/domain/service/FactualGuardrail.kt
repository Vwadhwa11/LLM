package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QueryLanguage
import com.magic.useLLm.domain.service.UserPromptAugmenter
/**
 * When RAG finds no matching notes, falls back to LLM general knowledge
 * with a clear "not from textbook" label in the UI.
 */
object FactualGuardrail {

    /** True when RAG was attempted but no note chunks matched. */
    fun shouldUseGeneralKnowledgeFallback(
        ragEnabled: Boolean,
        mayUseRag: Boolean,
        usedRag: Boolean,
        queryKind: UserPromptAugmenter.QueryKind,
    ): Boolean = ragEnabled && mayUseRag && !usedRag &&
        queryKind != UserPromptAugmenter.QueryKind.FACTUAL

    /** True when a factual question should be refused because study notes have no match. */
    fun shouldRefuseWithoutContext(
        ragEnabled: Boolean,
        mayUseRag: Boolean,
        usedRag: Boolean,
        queryKind: UserPromptAugmenter.QueryKind,
    ): Boolean = ragEnabled && mayUseRag && !usedRag &&
        queryKind == UserPromptAugmenter.QueryKind.FACTUAL

    fun refusalWithoutContextMessage(query: String): String =
        if (QueryLanguage.isPortuguese(query)) {
            "Não tenho essa informação no material de estudo atual."
        } else {
            "I don't have that information in your current textbook."
        }

    fun augmentForGeneralKnowledge(
        query: String,
        queryKind: UserPromptAugmenter.QueryKind,
    ): String = buildString {
        appendLine(
            "The student's study notes do not cover this question. " +
                "Answer from your general knowledge only.",
        )
        appendLine(
            "Be helpful and concise — at most 6 sentences. Stop when the point is made.",
        )
        appendLine(
            "Do NOT repeat the same sentence or paragraph. Do NOT loop at the end.",
        )
        appendLine(
            "If you are not sure, say clearly that you are not sure " +
                "— do NOT invent names, dates, places, or events.",
        )
        
        // Special guidance for current events and presidential questions
        if (isCurrentEventsQuestion(query)) {
            appendLine(
                "For current events or recent political information, mention that your knowledge " +
                "may be outdated and suggest checking official sources or recent news.",
            )
        }
        
        appendLine(
            "Do NOT say you found this in study notes, a textbook, or reference material.",
        )
        if (queryKind == UserPromptAugmenter.QueryKind.MATH) {
            appendLine("Use plain text only. No LaTeX. Finish with Answer: or Resposta:.")
        }
        appendLine()
        append(query.trim())
    }.trim()

    private fun isCurrentEventsQuestion(query: String): Boolean {
        val currentEventsPatterns = Regex(
            """(?i)(presidente\s+atual|current\s+president|who\s+is\s+president|""" +
            """atualidades|current\s+events|recent\s+news|elei[cç][õo]es?\s+\d{4}|""" +
            """governo\s+atual|pol[ií]tica\s+atual|elections?\s+\d{4}|2024|2025|2026)""",
        )
        return currentEventsPatterns.containsMatchIn(query)
    }

    fun sourceDisclaimerLabel(query: String): String =
        if (QueryLanguage.isPortuguese(query)) {
            "Resposta geral — não baseada no material de estudo"
        } else {
            "General answer — not from your textbook notes"
        }
}
