package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.MathToolRouter
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathToolRouterTest {

    @Test
    fun formatsPortugueseMathAnswer() {
        val answer = MathToolRouter.tryAnswer("x + 2 = 36 qual o valor de x?")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Passo 1"))
        assertTrue(answer.contains("Resposta: x = 34"))
    }

    @Test
    fun ignoresHistoryQuestion() {
        assertNull(MathToolRouter.tryAnswer("quem foi tiradentes"))
    }
}
