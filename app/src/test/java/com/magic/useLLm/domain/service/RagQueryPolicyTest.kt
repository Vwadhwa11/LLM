package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.RagQueryPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RagQueryPolicyTest {

    @Test
    fun greetingsSkipRetrieval() {
        assertFalse(RagQueryPolicy.shouldRetrieve("hi", indexedChunkCount = 10))
        assertFalse(RagQueryPolicy.shouldRetrieve("oi!", indexedChunkCount = 10))
    }

    @Test
    fun substantiveQuestionsRetrieve() {
        assertTrue(RagQueryPolicy.shouldRetrieve("quem foi tiradentes", indexedChunkCount = 10))
    }

    @Test
    fun retrievesFromNotesWhenChunksNotIndexedYet() {
        assertTrue(
            RagQueryPolicy.shouldRetrieve(
                "quem foi tiradentes",
                indexedChunkCount = 0,
                noteCount = 1,
            ),
        )
    }
}
