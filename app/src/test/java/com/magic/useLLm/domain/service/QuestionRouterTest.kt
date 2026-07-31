package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QuestionRouter
import com.magic.useLLm.domain.model.AnswerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionRouterTest {

    @Test
    fun routesMathToTool() {
        val answer = QuestionRouter.tryToolAnswer("x + 2 = 36 qual o valor de x?")
        assertNotNull(answer)
        assertEquals(AnswerKind.MATH_TOOL, answer!!.kind)
    }

    @Test
    fun routesPhysicsCircuitToScienceTool() {
        val query = "A 12 V battery is connected to a 6 Ω resistor. Calculate current and power"
        val answer = QuestionRouter.tryToolAnswer(query)
        assertNotNull(answer)
        assertEquals(AnswerKind.SCIENCE_TOOL, answer!!.kind)
    }

    @Test
    fun routesScienceToTool() {
        val answer = QuestionRouter.tryToolAnswer("tensão 12 volts resistência 4 ohms corrente")
        assertNotNull(answer)
        assertEquals(AnswerKind.SCIENCE_TOOL, answer!!.kind)
    }

    @Test
    fun routesPresidentYearToCivicsFact() {
        val answer = QuestionRouter.tryToolAnswer("quem foi o presidente do Brasil em 2022?")
        assertNotNull(answer)
        assertEquals(AnswerKind.CIVICS_FACT, answer!!.kind)
    }

    @Test
    fun routesTiradentesToHistoryFact() {
        val answer = QuestionRouter.tryToolAnswer("quem foi tiradentes")
        assertNotNull(answer)
        assertEquals(AnswerKind.HISTORY_FACT, answer!!.kind)
    }

    @Test
    fun routesCanudosToHistoryFact() {
        val answer = QuestionRouter.tryToolAnswer("onde aconteceu a revolta de canudos")
        assertNotNull(answer)
        assertEquals(AnswerKind.HISTORY_FACT, answer!!.kind)
    }

    @Test
    fun routesBrazilBorderQuestionToHistoryFact() {
        val answer = QuestionRouter.tryToolAnswer(
            "qual são os únicos países da América do Sul que não fazem fronteira com o Brasil?",
        )
        assertNotNull(answer)
        assertEquals(AnswerKind.HISTORY_FACT, answer!!.kind)
        assertTrue(answer.text.contains("Chile"))
        assertTrue(answer.text.contains("Equador"))
    }

    @Test
    fun routesMarajoIslandQuestionToHistoryFact() {
        val answer = QuestionRouter.tryToolAnswer(
            "qual a maior ilha fluviomaritima do mundo e em qual estado brasileiro ela fica?",
        )
        assertNotNull(answer)
        assertEquals(AnswerKind.HISTORY_FACT, answer!!.kind)
        assertTrue(answer.text.contains("Marajó"))
        assertTrue(answer.text.contains("Pará"))
    }
}
