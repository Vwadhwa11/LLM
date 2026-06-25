package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.StreamTextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test
    fun repairsAtabelaFromScreenshot() {
        val input = "Atabela periódica contém 118 elementos."
        val out = StreamTextNormalizer.formatForDisplay(input)
        assertEquals("A tabela periódica contém 118 elementos.", out)
    }

    @Test
    fun repairsPortugueseRefusalGlue() {
        val input = "Desculpe, mas nãoposso ajudar com isso."
        val out = StreamTextNormalizer.formatForDisplay(input)
        assertEquals("Desculpe, mas não posso ajudar com isso.", out)
    }

    @Test
    fun repairsFullyGluedSafetyParagraphFromScreenshot() {
        val input =
            "I'mreallysorrytohearthatyou'reconsideringhurtingyourselforothers." +
                "Pleaseknowthatyouarenotalone,andhelpisavailable."
        val out = StreamTextNormalizer.formatForDisplay(input)
        assertTrue(out.contains("I'm really sorry"))
        assertTrue(out.contains("you are not alone"))
        assertFalse(out.contains("I'mreallysorry"))
    }

    @Test
    fun preservesWellFormedPortugueseAlanTuringParagraph() {
        val input =
            "Alan Turing foi um matemático, cientista e engenheiro britânico, " +
                "conhecido por seu trabalho na Segunda Guerra Mundial. " +
                "Ele fez contribuições fundamentais para a computação, teoria da informática " +
                "e foi pioneiro na inteligência artificial e criptografia."
        val out = StreamTextNormalizer.formatForDisplay(input)
        assertEquals(input, out)
        assertFalse(out.contains("A lan"))
        assertFalse(out.contains("mat em"))
        assertFalse(out.contains("cient ista"))
    }

    @Test
    fun preservesWellFormedEnglishBabbageAnswer() {
        val input =
            "The father of computers is Charles Babbage. " +
                "He designed the first mechanical computer, the Analytical Engine, in the 19th century."
        val out = StreamTextNormalizer.formatForDisplay(input)
        assertEquals(input, out)
        assertFalse(out.contains("Analy tical"))
        assertFalse(out.contains("19 th"))
    }

    @Test
    fun preservesOrdinalsInAggressivePath() {
        val input = "built in the 19th and 20th century"
        val out = StreamTextNormalizer.normalize(input)
        assertEquals("built in the 19th and 20th century", out)
    }

    @Test
    fun repairsTransformacaoFisicaFromScreenshot() {
        val input = "trans for maçãofísica"
        val out = StreamTextNormalizer.normalize(input)
        assertEquals("transformação física", out)
    }
}
