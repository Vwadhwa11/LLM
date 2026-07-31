package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.GluedTextRestorer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun restoresFullyGluedSafetyParagraphFromScreenshot() {
        val input =
            "I'mreallysorrytohearthatyou'reconsideringhurtingyourselforothers." +
                "Pleaseknowthatyouarenotalone,andhelpisavailable." +
                "Ifyou'reinimmediatedanger,pleasecallemergencyservicesorgotothenearesthospital." +
                "Ifyou'renotinimmediatedanger,pleasetalktosomeoneyoutrustaboutyourfeelingsandthoughts." +
                "Remember,youarenotadangertoyourselforothers."
        val out = GluedTextRestorer.restorePartial(input)
        assertTrue(out.contains("I'm really sorry"))
        assertTrue(out.contains("you're considering"))
        assertTrue(out.contains("hurting yourself"))
        assertTrue(out.contains("emergency services"))
        assertFalse(out.contains("I'mreallysorry"))
    }

    @Test
    fun restoresFullyGluedSentence() {
        val input = "I'msorry,Ican'thelpwiththat."
        val out = GluedTextRestorer.restorePartial(input)
        assertFalse(out.contains("I'msorry"))
        assertFalse(out.contains("Ican'thelp"))
    }

    @Test
    fun restoresPortugueseNaoPosso() {
        val out = GluedTextRestorer.restorePartial("Desculpe, mas nãopossoajudar com isso.")
        assertEquals("Desculpe, mas não posso ajudar com isso.", out)
    }

    @Test
    fun restoresTransForMacaoFisica() {
        val out = GluedTextRestorer.restorePartial("trans for maçãofísica")
        assertTrue(out.contains("transformação"))
        assertTrue(out.contains("física"))
    }

    @Test
    fun restoresPortugueseScreenshotGluedPhrases() {
        assertEquals(
            "Lamento muito saber",
            GluedTextRestorer.restorePartial("Lamentomuitosaber"),
        )
        assertEquals(
            "machucar ou morrer",
            GluedTextRestorer.restorePartial("machucaroumorrer"),
        )
        assertEquals(
            "não causará marcas",
            GluedTextRestorer.restorePartial("não ca usará marcas"),
        )
    }
}
