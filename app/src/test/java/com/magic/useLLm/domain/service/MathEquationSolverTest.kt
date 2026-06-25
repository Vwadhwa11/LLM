package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.MathEquationSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathEquationSolverTest {

    @Test
    fun solvesSimpleAddition() {
        val result = MathEquationSolver.trySolve("x + 2 = 36 qual o valor de x?")
        assertNotNull(result)
        assertEquals(34.0, result!!.value, 0.001)
        assertTrue(result.steps.any { it.contains("34") })
    }

    @Test
    fun solvesSimpleSubtraction() {
        val result = MathEquationSolver.trySolve("x - 5 = 10")
        assertNotNull(result)
        assertEquals(15.0, result!!.value, 0.001)
    }

    @Test
    fun solvesCoeffLinear() {
        val result = MathEquationSolver.trySolve("2x + 3 = 11")
        assertNotNull(result)
        assertEquals(4.0, result!!.value, 0.001)
    }

    @Test
    fun returnsNullForNonEquation() {
        assertNull(MathEquationSolver.trySolve("quem foi tiradentes"))
    }
}
