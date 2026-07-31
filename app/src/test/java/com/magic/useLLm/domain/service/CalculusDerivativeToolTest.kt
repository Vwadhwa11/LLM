package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.CalculusDerivativeTool
import com.magic.useLLm.domain.service.CalculusToolRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculusDerivativeToolTest {

    @Test
    fun differentiatesPowerRule() {
        val result = CalculusDerivativeTool.trySolve("differentiation of x^3")
        assertNotNull(result)
        assertEquals("3x^2", result!!.derivative)
        assertTrue(result.steps.any { it.contains("Answer:") || it.contains("Resposta:") })
    }

    @Test
    fun differentiatesPolynomial() {
        val result = CalculusDerivativeTool.trySolve("differentiate x^3+2x")
        assertNotNull(result)
        assertEquals("3x^2 + 2", result!!.derivative)
    }

    @Test
    fun differentiatesExponential() {
        val result = CalculusDerivativeTool.trySolve("derivative of e^x")
        assertNotNull(result)
        assertEquals("e^x", result!!.derivative)
    }

    @Test
    fun differentiatesUnicodeSuperscript() {
        val result = CalculusDerivativeTool.trySolve("differentiation of x³+2x")
        assertNotNull(result)
        assertEquals("3x^2 + 2", result!!.derivative)
    }

    @Test
    fun routerReturnsCompleteAnswer() {
        val answer = CalculusToolRouter.tryAnswer("differentiation of e^x")
        assertNotNull(answer)
        assertTrue(answer!!.contains("e^x"))
        assertTrue(answer.contains("Answer:"))
    }
}
