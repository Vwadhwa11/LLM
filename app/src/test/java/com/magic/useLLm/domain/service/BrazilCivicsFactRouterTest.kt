package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.BrazilCivicsFactRouter
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrazilCivicsFactRouterTest {

    @Test
    fun presidentIn2022WasBolsonaro() {
        val answer = BrazilCivicsFactRouter.tryAnswer("quem foi o presidente do Brasil em 2022?")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Bolsonaro"))
    }

    @Test
    fun presidentIn2001WasFhc() {
        val answer = BrazilCivicsFactRouter.tryAnswer("quem foi o presidente do Brasil em 2001?")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Fernando Henrique Cardoso") || answer.contains("FHC"))
    }

    @Test
    fun presidentIn2020WasBolsonaro() {
        val answer = BrazilCivicsFactRouter.tryAnswer("quem era o presidente do Brasil em 2020?")
        assertNotNull(answer)
        assertTrue(answer!!.contains("Bolsonaro"))
    }

    @Test
    fun bolsonaroParty() {
        val answer = BrazilCivicsFactRouter.tryAnswer("qual o partido do ex presidente Jair Bolsonaro?")
        assertNotNull(answer)
        assertTrue(answer!!.contains("PL"))
    }

    @Test
    fun whoWasBolsonaro() {
        val answer = BrazilCivicsFactRouter.tryAnswer("quem foi Jair Bolsonaro?")
        assertNotNull(answer)
        assertTrue(answer!!.contains("2019"))
    }

    @Test
    fun ignoresUnrelatedQuestion() {
        assertNull(BrazilCivicsFactRouter.tryAnswer("x + 2 = 36"))
    }
}
