package com.magic.useLLm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StreamTextNormalizerTest {

    @Test
    fun splitsCamelCaseGluedWords() {
        val input = "WorldWarIIdue primarilyduewar-related"
        val out = StreamTextNormalizer.normalize(input)
        assertFalse(out.contains("WorldWar"))
        assert(out.contains("War"))
    }

    @Test
    fun mergesSplitNameFragment() {
        assertEquals(
            "Narendra Modi",
            StreamTextNormalizer.normalize("N arendra Modi"),
        )
    }

    @Test
    fun repairsGluedPortuguese() {
        val out = StreamTextNormalizer.normalize("ajudarcom as suas dúvidas")
        assertEquals("ajudar com as suas dúvidas", out)
    }

    @Test
    fun repairsSplitChemistryTerms() {
        val out = StreamTextNormalizer.normalize("betweenmol ality and M olarity")
        assertFalse(out.contains("mol ality"))
        assertFalse(out.contains("M olarity"))
    }

    @Test
    fun repairsGluedCeoAndNameBoundaries() {
        val input = "The currentCEO of Apple is TimCook. He has been the CEOsince 2011."
        val out = StreamTextNormalizer.formatForDisplay(input)
        assertEquals(
            "The current CEO of Apple is Tim Cook. He has been the CEO since 2011.",
            out,
        )
    }
}
