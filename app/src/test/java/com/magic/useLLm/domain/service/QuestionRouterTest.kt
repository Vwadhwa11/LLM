package com.magic.useLLm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QuestionRouterTest {

    @Test
    fun routesMathToTool() {
        val answer = QuestionRouter.tryToolAnswer("x + 2 = 36 qual o valor de x?")
        assertNotNull(answer)
        assertEquals(QuestionRouter.AnswerKind.MATH_TOOL, answer!!.kind)
    }

    @Test
    fun routesPhysicsCircuitToScienceTool() {
        val query = "A 12 V battery is connected to a 6 Ω resistor. Calculate current and power"
        val answer = QuestionRouter.tryToolAnswer(query)
        assertNotNull(answer)
        assertEquals(QuestionRouter.AnswerKind.SCIENCE_TOOL, answer!!.kind)
    }

    @Test
    fun routesScienceToTool() {
        val answer = QuestionRouter.tryToolAnswer("tensão 12 volts resistência 4 ohms corrente")
        assertNotNull(answer)
        assertEquals(QuestionRouter.AnswerKind.SCIENCE_TOOL, answer!!.kind)
    }

    @Test
    fun routesPresidentYearToCivicsFact() {
        val answer = QuestionRouter.tryToolAnswer("quem foi o presidente do Brasil em 2022?")
        assertNotNull(answer)
        assertEquals(QuestionRouter.AnswerKind.CIVICS_FACT, answer!!.kind)
    }

    @Test
    fun routesTiradentesToHistoryFact() {
        val answer = QuestionRouter.tryToolAnswer("quem foi tiradentes")
        assertNotNull(answer)
        assertEquals(QuestionRouter.AnswerKind.HISTORY_FACT, answer!!.kind)
    }

    @Test
    fun routesCanudosToHistoryFact() {
        val answer = QuestionRouter.tryToolAnswer("onde aconteceu a revolta de canudos")
        assertNotNull(answer)
        assertEquals(QuestionRouter.AnswerKind.HISTORY_FACT, answer!!.kind)
    }
}
