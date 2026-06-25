package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.BrazilHistoryFactRouter
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrazilHistoryFactRouterTest {

    @Test
    fun tiradentesAnswer() {
        val answer = BrazilHistoryFactRouter.tryAnswer("quem foi tiradentes")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Inconfidência Mineira"))
        assertTrue(answer.contains(" "))
    }

    @Test
    fun firstCapitalAnswer() {
        val answer = BrazilHistoryFactRouter.tryAnswer("qual foi a primeira capital do brasil")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Salvador"))
    }
}
