package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QueryLanguage
/**
 * Deterministic solver for simple one-variable linear equations.
 * Used instead of the LLM so arithmetic stays exact on small models.
 */
object MathEquationSolver {

    data class Result(
        val variable: String,
        val value: Double,
        val steps: List<String>,
    )

    private val simplePattern = Regex(
        """(?i)\b([a-z])\s*([+\-*/])\s*(\d+(?:\.\d+)?)\s*=\s*(\d+(?:\.\d+)?)""",
    )

    private val coeffLinearPattern = Regex(
        """(?i)(\d+(?:\.\d+)?)\s*\*?\s*([a-z])\s*([+\-])\s*(\d+(?:\.\d+)?)\s*=\s*(\d+(?:\.\d+)?)""",
    )

    private val coeffOnlyPattern = Regex(
        """(?i)(\d+(?:\.\d+)?)\s*\*?\s*([a-z])\s*=\s*(\d+(?:\.\d+)?)""",
    )

    fun trySolve(query: String): Result? {
        val normalized = query.replace(",", ".").trim()
        coeffLinearPattern.find(normalized)?.let { return solveCoeffLinear(it, normalized) }
        coeffOnlyPattern.find(normalized)?.let { return solveCoeffOnly(it, normalized) }
        simplePattern.find(normalized)?.let { return solveSimple(it, normalized) }
        return null
    }

    private fun solveSimple(match: MatchResult, query: String): Result {
        val (variable, op, constant, rhs) = match.destructured
        val c = constant.toDouble()
        val r = rhs.toDouble()
        val portuguese = QueryLanguage.isPortuguese(query)

        val (value, steps) = when (op) {
            "+" -> {
                val v = r - c
                val steps = if (portuguese) {
                    listOf(
                        "Passo 1: Subtraia ${formatNum(c)} dos dois lados.",
                        "$variable = ${formatNum(r)} - ${formatNum(c)}",
                        "Passo 2: Simplifique.",
                        "$variable = ${formatNum(v)}",
                    )
                } else {
                    listOf(
                        "Step 1: Subtract ${formatNum(c)} from both sides.",
                        "$variable = ${formatNum(r)} - ${formatNum(c)}",
                        "Step 2: Simplify.",
                        "$variable = ${formatNum(v)}",
                    )
                }
                v to steps
            }
            "-" -> {
                val v = r + c
                val steps = if (portuguese) {
                    listOf(
                        "Passo 1: Some ${formatNum(c)} aos dois lados.",
                        "$variable = ${formatNum(r)} + ${formatNum(c)}",
                        "Passo 2: Simplifique.",
                        "$variable = ${formatNum(v)}",
                    )
                } else {
                    listOf(
                        "Step 1: Add ${formatNum(c)} to both sides.",
                        "$variable = ${formatNum(r)} + ${formatNum(c)}",
                        "Step 2: Simplify.",
                        "$variable = ${formatNum(v)}",
                    )
                }
                v to steps
            }
            "*" -> {
                val v = r / c
                val steps = if (portuguese) {
                    listOf(
                        "Passo 1: Divida os dois lados por ${formatNum(c)}.",
                        "$variable = ${formatNum(r)} / ${formatNum(c)}",
                        "Passo 2: Simplifique.",
                        "$variable = ${formatNum(v)}",
                    )
                } else {
                    listOf(
                        "Step 1: Divide both sides by ${formatNum(c)}.",
                        "$variable = ${formatNum(r)} / ${formatNum(c)}",
                        "Step 2: Simplify.",
                        "$variable = ${formatNum(v)}",
                    )
                }
                v to steps
            }
            "/" -> {
                val v = r * c
                val steps = if (portuguese) {
                    listOf(
                        "Passo 1: Multiplique os dois lados por ${formatNum(c)}.",
                        "$variable = ${formatNum(r)} * ${formatNum(c)}",
                        "Passo 2: Simplifique.",
                        "$variable = ${formatNum(v)}",
                    )
                } else {
                    listOf(
                        "Step 1: Multiply both sides by ${formatNum(c)}.",
                        "$variable = ${formatNum(r)} * ${formatNum(c)}",
                        "Step 2: Simplify.",
                        "$variable = ${formatNum(v)}",
                    )
                }
                v to steps
            }
            else -> return Result(variable, 0.0, emptyList())
        }
        return Result(variable, value, steps)
    }

    private fun solveCoeffLinear(match: MatchResult, query: String): Result {
        val (coeff, variable, op, constant, rhs) = match.destructured
        val a = coeff.toDouble()
        val c = constant.toDouble()
        val r = rhs.toDouble()
        val portuguese = QueryLanguage.isPortuguese(query)

        val afterIsolation = when (op) {
            "+" -> r - c
            "-" -> r + c
            else -> return Result(variable, 0.0, emptyList())
        }
        val value = afterIsolation / a

        val steps = if (portuguese) {
            val isolateOp = if (op == "+") "Subtraia" else "Some"
            val isolateSymbol = if (op == "+") "-" else "+"
            listOf(
                "Passo 1: $isolateOp ${formatNum(c)} dos dois lados.",
                "${formatNum(a)}$variable = ${formatNum(r)} $isolateSymbol ${formatNum(c)}",
                "Passo 2: Simplifique.",
                "${formatNum(a)}$variable = ${formatNum(afterIsolation)}",
                "Passo 3: Divida os dois lados por ${formatNum(a)}.",
                "$variable = ${formatNum(afterIsolation)} / ${formatNum(a)}",
                "Passo 4: Simplifique.",
                "$variable = ${formatNum(value)}",
            )
        } else {
            val isolateOp = if (op == "+") "Subtract" else "Add"
            val isolateSymbol = if (op == "+") "-" else "+"
            listOf(
                "Step 1: $isolateOp ${formatNum(c)} from both sides.",
                "${formatNum(a)}$variable = ${formatNum(r)} $isolateSymbol ${formatNum(c)}",
                "Step 2: Simplify.",
                "${formatNum(a)}$variable = ${formatNum(afterIsolation)}",
                "Step 3: Divide both sides by ${formatNum(a)}.",
                "$variable = ${formatNum(afterIsolation)} / ${formatNum(a)}",
                "Step 4: Simplify.",
                "$variable = ${formatNum(value)}",
            )
        }
        return Result(variable, value, steps)
    }

    private fun solveCoeffOnly(match: MatchResult, query: String): Result {
        val (coeff, variable, rhs) = match.destructured
        val a = coeff.toDouble()
        val r = rhs.toDouble()
        val value = r / a
        val portuguese = QueryLanguage.isPortuguese(query)

        val steps = if (portuguese) {
            listOf(
                "Passo 1: Divida os dois lados por ${formatNum(a)}.",
                "$variable = ${formatNum(r)} / ${formatNum(a)}",
                "Passo 2: Simplifique.",
                "$variable = ${formatNum(value)}",
            )
        } else {
            listOf(
                "Step 1: Divide both sides by ${formatNum(a)}.",
                "$variable = ${formatNum(r)} / ${formatNum(a)}",
                "Step 2: Simplify.",
                "$variable = ${formatNum(value)}",
            )
        }
        return Result(variable, value, steps)
    }

    private fun formatNum(value: Double): String {
        if (value == value.toLong().toDouble()) return value.toLong().toString()
        return value.toString()
    }
}
