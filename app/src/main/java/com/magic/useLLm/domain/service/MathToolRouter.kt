package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.MathEquationSolver
import com.magic.useLLm.domain.service.QueryLanguage
import java.util.Locale

/**
 * Routes simple math questions to a deterministic solver instead of the LLM.
 */
object MathToolRouter {

    fun tryAnswer(query: String): String? {
        val result = MathEquationSolver.trySolve(query) ?: return null
        val portuguese = QueryLanguage.isPortuguese(query)
        val answerLine = if (portuguese) {
            "Resposta: ${result.variable} = ${formatNum(result.value)}"
        } else {
            "Answer: ${result.variable} = ${formatNum(result.value)}"
        }
        return (result.steps + answerLine).joinToString(separator = "\n")
    }

    private fun formatNum(value: Double): String {
        if (value == value.toLong().toDouble()) return value.toLong().toString()
        return String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
    }
}
