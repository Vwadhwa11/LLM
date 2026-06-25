package com.magic.useLLm.data

import org.junit.Assert.assertTrue
import org.junit.Test

class RagQueryExpanderTest {

    @Test
    fun expandsStemCellToPortuguese() {
        val expanded = RagQueryExpander.expand("what is a stem cell?")
        assertTrue(expanded.contains("célula tronco"))
    }

    @Test
    fun expandsAtomToPortuguese() {
        val expanded = RagQueryExpander.expand("what is an atom?")
        assertTrue(expanded.contains("átomo"))
    }
}
