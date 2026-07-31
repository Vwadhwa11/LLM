package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.CodingToolRouter
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodingToolRouterTest {

    @Test
    fun answersPrintNameUsingPython() {
        val out = CodingToolRouter.tryAnswer("print your name using python")
        assertNotNull(out)
        assertTrue(out!!.contains("print(\"Magic Book Assistant\")"))
    }

    @Test
    fun answersPrintNumber() {
        val out = CodingToolRouter.tryAnswer("print(66)")
        assertNotNull(out)
        assertTrue(out!!.contains("print(66)"))
        assertTrue(out.contains("66"))
    }
}
