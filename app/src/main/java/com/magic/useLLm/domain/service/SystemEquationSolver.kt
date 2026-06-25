package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QueryLanguage
import kotlin.math.abs

/**
 * Deterministic solver for systems of linear equations (2x2, 3x3, 4x4).
 * Uses Gaussian elimination with partial pivoting for numerical stability.
 * Used instead of the LLM to ensure mathematical accuracy on small models.
 */
object SystemEquationSolver {

    data class Result(
        val variables: Map<String, Double>,
        val steps: List<String>,
    )

    data class LinearSystem(
        val variables: List<String>,
        val coefficients: Array<DoubleArray>, // Augmented matrix [A|b]
        val numVariables: Int,
        val numEquations: Int
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is LinearSystem) return false
            return variables == other.variables && 
                   coefficients.contentDeepEquals(other.coefficients) &&
                   numVariables == other.numVariables && 
                   numEquations == other.numEquations
        }

        override fun hashCode(): Int {
            var result = variables.hashCode()
            result = 31 * result + coefficients.contentDeepHashCode()
            result = 31 * result + numVariables
            result = 31 * result + numEquations
            return result
        }
    }

    // Enhanced patterns for systems up to 4x4
    private val systemPatterns = listOf(
        // 2x2: "3x+4y=7, x-y=3"  
        Regex("""(?i)(\d*)\s*([a-z])\s*([+\-])\s*(\d*)\s*([a-z])\s*=\s*([\d\-+.]+)\s*[,;]\s*(\d*)\s*([a-z])\s*([+\-])\s*(\d*)\s*([a-z])\s*=\s*([\d\-+.]+)"""),
        // 3x3: "x+2y-z=5, 2x-y+3z=1, x+y+z=6"
        Regex("""(?i)([\d\-+]*)\s*([a-z])\s*([+\-])\s*([\d\-+]*)\s*([a-z])\s*([+\-])\s*([\d\-+]*)\s*([a-z])\s*=\s*([\d\-+.]+)"""),
        // General pattern for extracting individual equations
        Regex("""(?i)((?:[\d\-+]*\s*[a-z]\s*[+\-]\s*)*[\d\-+]*\s*[a-z])\s*=\s*([\d\-+.]+)""")
    )

    private val equationPattern = Regex("""(?i)((?:[\d\-+]*\s*[a-z]\s*[+\-]\s*)*[\d\-+]*\s*[a-z])\s*=\s*([\d\-+.]+)""")
    private val termPattern = Regex("""([\d\-+]*)\s*([a-z])""")

    fun trySolve(query: String): Result? {
        val normalized = query.replace(",", ".").replace(";", ",").trim()
        
        val system = parseLinearSystem(normalized) ?: return null
        
        if (system.numVariables > 4 || system.numEquations > 4) {
            return null // Too large for mobile processing
        }
        
        return solveSystem(system, normalized)
    }

    private fun parseLinearSystem(query: String): LinearSystem? {
        try {
            // Extract all equations from the query
            val equations = extractEquations(query)
            if (equations.isEmpty() || equations.size > 4) return null
            
            // Get all variables mentioned
            val allVariables = mutableSetOf<String>()
            equations.forEach { equation ->
                termPattern.findAll(equation.first).forEach { match ->
                    allVariables.add(match.groupValues[2])
                }
            }
            
            val variables = allVariables.sorted()
            if (variables.size > 4) return null
            
            val numVars = variables.size
            val numEqs = equations.size
            
            // Create augmented matrix [A|b]
            val matrix = Array(numEqs) { DoubleArray(numVars + 1) }
            
            equations.forEachIndexed { eqIndex, (leftSide, rightSide) ->
                // Initialize row to zero
                for (i in 0..numVars) matrix[eqIndex][i] = 0.0
                
                // Parse right side (constant term)
                matrix[eqIndex][numVars] = rightSide.toDoubleOrNull() ?: return null
                
                // Parse left side terms
                termPattern.findAll(leftSide).forEach { match ->
                    val coeffStr = match.groupValues[1]
                    val variable = match.groupValues[2]
                    val varIndex = variables.indexOf(variable)
                    
                    if (varIndex >= 0) {
                        val coeff = when {
                            coeffStr.isEmpty() -> 1.0
                            coeffStr == "+" -> 1.0
                            coeffStr == "-" -> -1.0
                            else -> coeffStr.toDoubleOrNull() ?: return null
                        }
                        matrix[eqIndex][varIndex] = coeff
                    }
                }
            }
            
            return LinearSystem(variables, matrix, numVars, numEqs)
        } catch (e: Exception) {
            return null
        }
    }

    private fun extractEquations(query: String): List<Pair<String, String>> {
        val equations = mutableListOf<Pair<String, String>>()
        
        // Split on commas and semicolons, then look for equation patterns
        val parts = query.split(Regex("[,;]")).map { it.trim() }
        
        parts.forEach { part ->
            equationPattern.find(part)?.let { match ->
                equations.add(Pair(match.groupValues[1], match.groupValues[2]))
            }
        }
        
        return equations
    }

    private fun solveSystem(system: LinearSystem, query: String): Result? {
        val portuguese = QueryLanguage.isPortuguese(query)
        val steps = mutableListOf<String>()
        
        // Display initial system
        if (portuguese) {
            steps.add("Sistema de equações:")
        } else {
            steps.add("System of equations:")
        }
        
        for (i in 0 until system.numEquations) {
            val equation = buildString {
                var first = true
                for (j in 0 until system.numVariables) {
                    val coeff = system.coefficients[i][j]
                    if (abs(coeff) < 1e-10) continue
                    
                    if (!first) {
                        append(if (coeff >= 0) " + " else " - ")
                        append(formatCoeff(abs(coeff)))
                    } else {
                        if (coeff < 0) append("-")
                        append(formatCoeff(abs(coeff)))
                        first = false
                    }
                    append(system.variables[j])
                }
                append(" = ${formatNum(system.coefficients[i][system.numVariables])}")
            }
            steps.add(equation)
        }
        
        // Solve using Gaussian elimination
        val solution = gaussianElimination(system, steps, portuguese)
        
        return if (solution != null) {
            val variableMap = system.variables.zip(solution.toList()).toMap()
            Result(variableMap, steps)
        } else {
            if (portuguese) {
                steps.add("Sistema não tem solução única.")
            } else {
                steps.add("System has no unique solution.")
            }
            Result(emptyMap(), steps)
        }
    }

    private fun gaussianElimination(
        system: LinearSystem, 
        steps: MutableList<String>, 
        portuguese: Boolean
    ): DoubleArray? {
        val n = system.numVariables
        val matrix = Array(system.numEquations) { i -> 
            system.coefficients[i].copyOf() 
        }
        
        if (portuguese) {
            steps.add("Resolvendo por eliminação de Gauss:")
        } else {
            steps.add("Solving using Gaussian elimination:")
        }
        
        // Forward elimination
        for (i in 0 until minOf(n, system.numEquations)) {
            // Find pivot
            val pivotRow = findPivotRow(matrix, i, system.numEquations)
            if (pivotRow != i) {
                swapRows(matrix, i, pivotRow)
                if (portuguese) {
                    steps.add("Trocar linhas ${i + 1} e ${pivotRow + 1}")
                } else {
                    steps.add("Swap rows ${i + 1} and ${pivotRow + 1}")
                }
            }
            
            // Check for zero pivot
            if (abs(matrix[i][i]) < 1e-10) {
                continue // Singular matrix
            }
            
            // Eliminate below pivot
            for (j in i + 1 until system.numEquations) {
                if (abs(matrix[j][i]) < 1e-10) continue
                
                val factor = matrix[j][i] / matrix[i][i]
                for (k in 0..n) {
                    matrix[j][k] -= factor * matrix[i][k]
                }
                
                if (portuguese) {
                    steps.add("L${j + 1} = L${j + 1} - ${formatNum(factor)} × L${i + 1}")
                } else {
                    steps.add("R${j + 1} = R${j + 1} - ${formatNum(factor)} × R${i + 1}")
                }
            }
        }
        
        // Back substitution
        val solution = DoubleArray(n)
        for (i in n - 1 downTo 0) {
            if (i >= system.numEquations || abs(matrix[i][i]) < 1e-10) {
                return null // No unique solution
            }
            
            solution[i] = matrix[i][n]
            for (j in i + 1 until n) {
                solution[i] -= matrix[i][j] * solution[j]
            }
            solution[i] /= matrix[i][i]
        }
        
        // Add solution steps
        if (portuguese) {
            steps.add("Substituição reversa:")
        } else {
            steps.add("Back substitution:")
        }
        
        for (i in 0 until n) {
            steps.add("${system.variables[i]} = ${formatNum(solution[i])}")
        }
        
        return solution
    }

    private fun findPivotRow(matrix: Array<DoubleArray>, col: Int, numRows: Int): Int {
        var maxRow = col
        for (i in col + 1 until numRows) {
            if (abs(matrix[i][col]) > abs(matrix[maxRow][col])) {
                maxRow = i
            }
        }
        return maxRow
    }

    private fun swapRows(matrix: Array<DoubleArray>, row1: Int, row2: Int) {
        val temp = matrix[row1]
        matrix[row1] = matrix[row2]
        matrix[row2] = temp
    }

    private fun formatCoeff(value: Double): String {
        if (abs(value - 1.0) < 1e-10) return ""
        if (abs(value + 1.0) < 1e-10) return "-"
        return formatNum(value)
    }

    private fun formatSign(value: Double): String {
        return if (value >= 0) "+" else "-"
    }

    private fun formatNum(value: Double): String {
        if (abs(value - value.toLong().toDouble()) < 1e-10) {
            return value.toLong().toString()
        }
        return String.format("%.4f", value).trimEnd('0').trimEnd('.')
    }
}