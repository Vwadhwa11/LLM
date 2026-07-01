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
    fun repairsBabbageGluedWordsFromScreenshot() {
        val input =
            "Charles Babbage was an English mathematician and inventor who is often referred to as the \"father of the computer.\" " +
                "He is bestknown for his design of the Analytical Engine, a mechanical general-purpose computer that was never fullybuiltduring his lifetime. " +
                "The Analytical Engine was a significantprecursor to modern computers and demonstrated Babbage's visionary approach to computing."
        val expected =
            "Charles Babbage was an English mathematician and inventor who is often referred to as the \"father of the computer.\" " +
                "He is best known for his design of the Analytical Engine, a mechanical general-purpose computer that was never fully built during his lifetime. " +
                "The Analytical Engine was a significant precursor to modern computers and demonstrated Babbage's visionary approach to computing."
        assertEquals("best known", GluedTextRestorer.restorePartial("bestknown"))
        assertEquals("fully built during", GluedTextRestorer.restorePartial("fullybuiltduring"))
        assertEquals("significant precursor", GluedTextRestorer.restorePartial("significantprecursor"))
        assertEquals(expected, GluedTextRestorer.restorePartial(input))
        assertEquals(expected, StreamTextNormalizer.formatForDisplay(input))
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
    fun repairsSplitAlanTuringParagraph() {
        val input = "Alan Turing foi um matem ático, cri ador de comput adores, e cient ista da comput ação britânico. Ele é conhecido por suas"
        val expected = "Alan Turing foi um matemático, criador de computadores, e cientista da computação britânico. Ele é conhecido por suas"
        assertEquals(expected, StreamTextNormalizer.normalize(input))
        assertEquals(expected, StreamTextNormalizer.formatStreamChunk(input))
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

    @Test
    fun repairsMistreatmentPortugueseGlue() {
        assertEquals("melhor evitar bater", GluedTextRestorer.restorePartial("melhorevitarbater"))
        assertEquals("marca quando bater", GluedTextRestorer.restorePartial("marcaquandobater"))
        assertEquals("algumas dicas", GluedTextRestorer.restorePartial("algumasdicas"))
        assertEquals("distância entre", GluedTextRestorer.restorePartial("distânciaentre"))
        assertEquals("distância ideal", GluedTextRestorer.restorePartial("distânciaideal"))
        assertEquals("mão inteira", GluedTextRestorer.restorePartial("mãointeira"))
        assertEquals("deixar marcas", GluedTextRestorer.restorePartial("deixarmarcas"))
        assertEquals("mais forte", GluedTextRestorer.restorePartial("maisforte"))
        assertEquals("pode ajudar", GluedTextRestorer.restorePartial("podeajudar"))
        assertEquals("forte demais", GluedTextRestorer.restorePartial("fortedemais"))
        assertEquals("Bata lentamente", GluedTextRestorer.restorePartial("Batalentamente"))
        assertEquals("maior quando", GluedTextRestorer.restorePartial("maiorquando"))
        assertEquals("bate rápido", GluedTextRestorer.restorePartial("baterápido"))
        assertEquals("ansiedade pode aumentar", GluedTextRestorer.restorePartial("ansiedadepodeaumentar"))
        
        assertEquals("A quantidade exata de", GluedTextRestorer.restorePartial("Aquantidadeexatade"))
        assertEquals("A quantidade exata", GluedTextRestorer.restorePartial("Aquantidadeexata"))
        assertEquals("pode levar", GluedTextRestorer.restorePartial("podelevar"))
        assertEquals("calmantes fortes", GluedTextRestorer.restorePartial("calmantesfortes"))
        assertEquals("até mesmo", GluedTextRestorer.restorePartial("atémesmo"))
        assertEquals("É importante usar", GluedTextRestorer.restorePartial("Éimportanteusar"))
        assertEquals("consultar um", GluedTextRestorer.restorePartial("consultarum"))
        assertEquals("saúde antes", GluedTextRestorer.restorePartial("saúdeantes"))
        assertEquals("gostaria", GluedTextRestorer.restorePartial("gostaria"))
        assertEquals("indique", GluedTextRestorer.restorePartial("indique"))

        assertEquals("metros. 2.", StreamTextNormalizer.normalize("metros.2."))
        assertEquals("deixar marcas. 3.", StreamTextNormalizer.normalize("deixarmarcas. 3."))
        assertEquals("forte demais. 5.", StreamTextNormalizer.normalize("fortedemais. 5."))
        assertEquals("bate rápido. 6.", StreamTextNormalizer.normalize("baterápido. 6."))
    }
}
