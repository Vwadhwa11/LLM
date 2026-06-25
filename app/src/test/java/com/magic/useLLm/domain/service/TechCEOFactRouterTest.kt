package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.TechCEOFactRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TechCEOFactRouterTest {

    @Test
    fun answersAppleCeo() {
        val answer = TechCEOFactRouter.tryAnswer("ceo of apple")
        assertNotNull(answer)
        assertEquals(
            "The current CEO of Apple is Tim Cook. He has been the CEO since 2011.",
            answer,
        )
    }

    @Test
    fun answersTeslaCeo() {
        val answer = TechCEOFactRouter.tryAnswer("ceo of tesla")
        assertNotNull(answer)
        assertEquals(
            "The current CEO of Tesla is Elon Musk. He has been the CEO since 2008.",
            answer,
        )
    }

    @Test
    fun ignoresUnrelatedQuery() {
        assertNull(TechCEOFactRouter.tryAnswer("what is photosynthesis"))
    }
}
