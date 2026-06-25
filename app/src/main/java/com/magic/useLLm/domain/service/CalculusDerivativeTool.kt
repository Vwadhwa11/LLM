package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QueryLanguage
import java.util.Locale

/**
 * Deterministic derivatives for school-level expressions (polynomials, e^x, sin, cos, ln).
 */
object CalculusDerivativeTool {

    data class Result(
        val original: String,
        val derivative: String,
        val steps: List<String>,
    )

    private val queryPattern = Regex(
        """(?i)(differentiat(?:e|ion)|derivative|derivada|derivar|d/dx)\s+(?:of\s+)?(.+)""",
    )

    fun trySolve(query: String): Result? {
        val expression = extractExpression(query) ?: return null
        val normalized = normalizeExpression(expression)
        return differentiate(normalized, QueryLanguage.isPortuguese(query))
    }

    private fun extractExpression(query: String): String? {
        queryPattern.find(query.trim())?.let {
            return it.groupValues[2].trim().trimEnd('?', '.', '!')
        }
        return null
    }

    private fun normalizeExpression(expr: String): String {
        return expr
            .replace("×", "*")
            .replace("−", "-")
            .replace("²", "^2")
            .replace("³", "^3")
            .replace("⁴", "^4")
            .replace(Regex("""\s+"""), "")
            .replace("**", "")
            .replace(Regex("""\\\)"""), "")
            .replace(Regex("""\\"""), "")
            .lowercase(Locale.US)
    }

    private fun differentiate(expr: String, portuguese: Boolean): Result? {
        if (expr.isBlank()) return null

        val known = tryKnownFunction(expr, portuguese) ?: differentiateSum(expr, portuguese)
        return known
    }

    private fun tryKnownFunction(expr: String, portuguese: Boolean): Result? {
        return when {
            expr == "e^x" || expr == "exp(x)" -> {
                val steps = if (portuguese) {
                    listOf(
                        "Passo 1: Identifique f(x) = e^x.",
                        "Passo 2: A derivada de e^x é ela mesma.",
                        "Passo 3: Simplifique.",
                        "Resposta: f'(x) = e^x",
                    )
                } else {
                    listOf(
                        "Step 1: Identify f(x) = e^x.",
                        "Step 2: The derivative of e^x is e^x.",
                        "Step 3: Simplify.",
                        "Answer: f'(x) = e^x",
                    )
                }
                Result("e^x", "e^x", steps)
            }
            expr == "sin(x)" -> buildTrigResult("sin(x)", "cos(x)", portuguese, "sin", "cos")
            expr == "cos(x)" -> buildTrigResult("cos(x)", "-sin(x)", portuguese, "cos", "-sin")
            expr == "ln(x)" -> {
                val steps = if (portuguese) {
                    listOf(
                        "Passo 1: Identifique f(x) = ln(x).",
                        "Passo 2: A derivada de ln(x) é 1/x.",
                        "Passo 3: Simplifique.",
                        "Resposta: f'(x) = 1/x",
                    )
                } else {
                    listOf(
                        "Step 1: Identify f(x) = ln(x).",
                        "Step 2: The derivative of ln(x) is 1/x.",
                        "Step 3: Simplify.",
                        "Answer: f'(x) = 1/x",
                    )
                }
                Result("ln(x)", "1/x", steps)
            }
            else -> null
        }
    }

    private fun buildTrigResult(
        original: String,
        derivative: String,
        portuguese: Boolean,
        from: String,
        to: String,
    ): Result {
        val steps = if (portuguese) {
            listOf(
                "Passo 1: Identifique f(x) = $original.",
                "Passo 2: A derivada de $from(x) é $to(x).",
                "Passo 3: Simplifique.",
                "Resposta: f'(x) = $derivative",
            )
        } else {
            listOf(
                "Step 1: Identify f(x) = $original.",
                "Step 2: The derivative of $from(x) is $to(x).",
                "Step 3: Simplify.",
                "Answer: f'(x) = $derivative",
            )
        }
        return Result(original, derivative, steps)
    }

    private fun differentiateSum(expr: String, portuguese: Boolean): Result? {
        val terms = splitTerms(expr)
        if (terms.isEmpty()) return null

        val termResults = terms.mapNotNull { differentiateTerm(it) }
        if (termResults.size != terms.size) return null

        val originalDisplay = formatExpression(expr)
        val derivativeExpr = termResults.joinToString(separator = "") { it.derivativeTerm }
            .replace(Regex("""\+\+"""), "+")
            .replace(Regex("""\-\-+"""), "+")
            .replace(Regex("""\+\-"""), "-")
            .replace(Regex("""\-\+"""), "-")
            .replace(Regex("""^\++"""), "")
            .ifBlank { "0" }

        val steps = mutableListOf<String>()
        if (portuguese) {
            steps.add("Passo 1: Identifique f(x) = $originalDisplay.")
            steps.add("Passo 2: Derive cada termo e some os resultados.")
        } else {
            steps.add("Step 1: Identify f(x) = $originalDisplay.")
            steps.add("Step 2: Differentiate each term and add the results.")
        }

        termResults.forEachIndexed { index, term ->
            val stepNum = index + 3
            val label = if (portuguese) "Passo $stepNum" else "Step $stepNum"
            steps.add("$label: ${term.step}")
        }

        val answerLabel = if (portuguese) "Resposta" else "Answer"
        steps.add("$answerLabel: f'(x) = ${formatExpression(derivativeExpr)}")

        return Result(originalDisplay, formatExpression(derivativeExpr), steps)
    }

    private data class TermDerivative(
        val derivativeTerm: String,
        val step: String,
    )

    private fun differentiateTerm(term: String): TermDerivative? {
        val trimmed = term.trim()
        if (trimmed.isEmpty()) return null

        // Constant
        constantPattern.matchEntire(trimmed)?.let {
            return TermDerivative("", "d/dx(${it.groupValues[1]}) = 0")
        }

        // e^x
        if (trimmed == "e^x") {
            return TermDerivative("+e^x", "d/dx(e^x) = e^x")
        }

        // Power term: ax^n or ax
        powerPattern.matchEntire(trimmed)?.let { match ->
            val coeffStr = match.groupValues[1]
            val powerStr = match.groupValues[2]
            val coeff = when {
                coeffStr.isEmpty() || coeffStr == "+" -> 1.0
                coeffStr == "-" -> -1.0
                else -> coeffStr.toDoubleOrNull() ?: return null
            }
            val power = if (powerStr.isEmpty()) 1 else powerStr.toIntOrNull() ?: return null
            if (power == 0) {
                return TermDerivative("", "d/dx(${formatCoeff(coeff)}) = 0")
            }
            val newCoeff = coeff * power
            val newPower = power - 1
            val derived = formatTerm(newCoeff, newPower)
            val step = "d/dx(${formatTerm(coeff, power)}) = $derived"
            val signed = if (derived.startsWith("-")) derived else "+$derived"
            return TermDerivative(signed, step)
        }

        return null
    }

    private val constantPattern = Regex("""^([+-]?\d+(?:\.\d+)?)$""")
    private val powerPattern = Regex("""^([+-]?\d*\.?\d*)x(?:\^(\d+))?$""")

    private fun splitTerms(expr: String): List<String> {
        val terms = mutableListOf<String>()
        var current = StringBuilder()
        var i = 0
        while (i < expr.length) {
            val ch = expr[i]
            if ((ch == '+' || ch == '-') && current.isNotEmpty()) {
                terms.add(current.toString())
                current = StringBuilder()
                if (ch == '-') current.append('-')
            } else {
                current.append(ch)
            }
            i++
        }
        if (current.isNotEmpty()) terms.add(current.toString())
        return terms
    }

    private fun formatTerm(coeff: Double, power: Int): String {
        if (power == 0) return formatCoeff(coeff)
        val c = formatCoeff(coeff)
        return when (power) {
            1 -> when (c) {
                "1" -> "x"
                "-1" -> "-x"
                else -> "${c}x"
            }
            else -> when (c) {
                "1" -> "x^$power"
                "-1" -> "-x^$power"
                else -> "${c}x^$power"
            }
        }
    }

    private fun formatCoeff(value: Double): String {
        if (value == value.toLong().toDouble()) return value.toLong().toString()
        return String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
    }

    private fun formatExpression(expr: String): String {
        var out = expr
            .replace(Regex("""\+\+"""), "+")
            .replace(Regex("""\+\-"""), "-")
        out = out.replace("+", " + ")
            .replace(Regex("""\s*-\s*"""), " - ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return out
    }
}
