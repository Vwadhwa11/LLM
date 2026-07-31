package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.CalculusDerivativeTool
/**
 * Routes differentiation questions to a deterministic calculus tool instead of the LLM.
 */
object CalculusToolRouter {

    fun tryAnswer(query: String): String? {
        val result = CalculusDerivativeTool.trySolve(query) ?: return null
        return result.steps.joinToString(separator = "\n")
    }
}
