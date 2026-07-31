package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QueryLanguage
import com.magic.useLLm.domain.service.SystemEquationSolver
import java.util.Locale

/**
 * Routes system of equations to deterministic solver instead of the LLM.
 */
object SystemMathToolRouter {

    fun tryAnswer(query: String): String? {
        val result = SystemEquationSolver.trySolve(query) ?: return null
        val portuguese = QueryLanguage.isPortuguese(query)
        
        val answerLines = mutableListOf<String>()
        answerLines.addAll(result.steps)
        
        if (result.variables.isNotEmpty()) {
            if (portuguese) {
                answerLines.add("Resposta:")
            } else {
                answerLines.add("Answer:")
            }
            
            // Format variables in standard order (w, x, y, z)
            val orderedVars = listOf("w", "x", "y", "z")
            val availableVars = result.variables.keys.toList().sorted()
            
            // Use standard order if variables match, otherwise alphabetical
            val sortedVars = if (availableVars.all { it in orderedVars }) {
                orderedVars.filter { it in result.variables }
            } else {
                availableVars
            }
            
            sortedVars.forEach { variable ->
                val value = result.variables[variable] ?: return@forEach
                answerLines.add("$variable = ${formatNum(value)}")
            }
        }
        
        return answerLines.joinToString(separator = "\n")
    }

    private fun formatNum(value: Double): String {
        if (value == value.toLong().toDouble()) return value.toLong().toString()
        return String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
    }
}