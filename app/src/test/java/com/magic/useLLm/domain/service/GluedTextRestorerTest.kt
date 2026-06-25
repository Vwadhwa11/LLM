package com.magic.useLLm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GluedTextRestorerTest {

    @Test
    fun restoresGluedDerivativeSentence() {
        val input = "Tofindthederivativeofthefunctionf(x)=yx^3\\),weneedtoapplytheproductrule"
        val out = GluedTextRestorer.restorePartial(input)
        assertTrue(out.contains("find"))
        assertTrue(out.contains("derivative"))
        assertFalse(out.contains("Tofindthederivative"))
    }

    @Test
    fun restoresRefusalPhraseSpacing() {
        val input = "I'msorry, Ican'thelp with that."
        val out = GluedTextRestorer.restorePartial(input)
        assertEquals("I'm sorry, I can't help with that.", out)
    }

    @Test
    fun restoresFullyGluedSentence() {
        val input = "I'msorry,Ican'thelpwiththat."
        val out = GluedTextRestorer.restorePartial(input)
        assertFalse(out.contains("I'msorry"))
        assertFalse(out.contains("Ican'thelp"))
    }
}
