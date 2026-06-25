package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.GluedTextRestorer
import com.magic.useLLm.domain.service.PlainTextResponseSanitizer
import com.magic.useLLm.domain.service.SplitWordRepair
/**
 * Repairs LiteRT streaming artifacts: glued words (WorldWarII) and split tokens (mol ality).
 */
object StreamTextNormalizer {

    private val gluedWordEndings = Regex(
        """(?i)\b([\p{L}]{4,})(com|para|por|que)\b""",
    )

    private val gluedPrepositions = Regex(
        """(?i)([\p{L}]{4,})(com|para|por|que|foi|era|the|and|for|was|due|war|this|não|você|está|maior|ilha|tabela|quando)(?=\s|[,.;!?]|$)""",
    )

    fun normalize(text: String): String {
        if (text.isEmpty()) return text
        if (looksWellSpaced(text)) {
            return PlainTextResponseSanitizer.sanitize(
                applyKnownPhraseFixesOnly(text),
            )
        }
        var out = GluedTextRestorer.restorePartial(text)
        out = repairKnownBpeSplits(out)
        out = mergeLeadingLetterFragments(out)
        out = splitGluedWordEndings(out)
        out = splitGluedPortuguese(out)
        out = SplitWordRepair.repair(out)
        out = splitGluedFunctionWords(out)
        out = splitMidWordGlue(out)
        out = SplitWordRepair.repair(out)
        out = splitPortugueseArticles(out)
        out = mergeLeadingLetterFragments(out)
        out = insertMissingSpaces(out)
        out = collapseDuplicateSpaces(out)
        return PlainTextResponseSanitizer.sanitize(out)
    }

    private fun applyKnownPhraseFixesOnly(text: String): String =
        GluedTextRestorer.restorePartial(text)

    private fun looksWellSpaced(text: String): Boolean {
        if (!text.contains(' ')) return false
        val tokens = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (tokens.size < 2) return false
        if (tokens.any { it.length >= 22 }) return false
        if (Regex("""[\p{Ll}][\p{Lu}]""").containsMatchIn(text)) return false
        if (Regex("""\b[\p{Lu}] [\p{Ll}]{4,}\b""").containsMatchIn(text)) return false
        if (tokens.any { it.length == 1 && it[0].isUpperCase() && it != "I" && it != "A" && it != "O" }) {
            return false
        }
        if (Regex("""(?i)\bmol ality\b""").containsMatchIn(text)) return false
        val avg = text.length.toDouble() / tokens.size
        if (avg < 3.5 || avg > 14.0) return false
        val glueInsideToken = Regex(
            """(?i)[\p{L}]{4,}(com|não|você|nãoposso|CEO|since|the|and|por|para|que)$""",
        )
        return tokens.none { glueInsideToken.containsMatchIn(it) }
    }

    /** Light touch for streaming chunks — article/glue fixes without full BPE multi-pass. */
    fun formatStreamChunk(text: String): String = formatStreamChunkForDisplay(text)

    /** Stronger streaming normalization: glue repair + LaTeX strip on every flush. */
    fun formatStreamChunkForDisplay(text: String): String {
        if (text.isEmpty()) return text
        if (looksWellSpaced(text)) {
            return PlainTextResponseSanitizer.sanitizePartial(
                GluedTextRestorer.restorePartial(text),
            )
        }
        var out = GluedTextRestorer.restorePartial(text)
        if (!out.contains(' ') && out.length >= 12) {
            out = GluedTextRestorer.restoreBoundaries(out)
        }
        out = splitGluedPortuguese(out)
        out = splitPortugueseArticles(out)
        out = SplitWordRepair.repair(out)
        out = insertMissingSpaces(out)
        out = collapseDuplicateSpaces(out)
        return PlainTextResponseSanitizer.sanitizePartial(out)
    }

    /** Normalize streamed or final assistant text for display. */
    fun formatForDisplay(text: String): String {
        if (text.isEmpty()) return text
        return normalize(text)
    }

    /** "primarilyduewar" → "primarily due war" */
    private fun splitMidWordGlue(text: String): String {
        var out = Regex("""(?i)\b([\p{L}]{4,})(due|war|this|and|was)(?=[\p{Ll}])""")
            .replace(text, "$1 $2")
        out = Regex("""(?i)\b([\p{L}]{4,})(for)(?=\s|[,.;!?]|$)""")
            .replace(out, "$1 $2")
        return out
    }

    private fun splitGluedWordEndings(text: String): String =
        gluedWordEndings.replace(text) { m ->
            "${m.groupValues[1]} ${m.groupValues[2]}"
        }

    private fun splitGluedPortuguese(text: String): String {
        var out = text
        out = Regex("""(?i)\b([\p{L}]{3,})(com|para|por|não|você)\b""").replace(out, "$1 $2")
        out = Regex("""(?i)\b(as)(suas)\b""").replace(out, "$1 $2")
        out = Regex("""(?i)\b(maior)(ilha)\b""").replace(out, "$1 $2")
        return out
    }

    private fun splitPortugueseArticles(text: String): String {
        var out = text
        out = Regex("""(?i)(^|[.!?]\s+)(A)(tabela|maior|ilha|única|periódica)\b""")
            .replace(out, "$1$2 $3")
        out = Regex("""(?i)(^|[.!?]\s+)(O)(maior|único)\b""")
            .replace(out, "$1$2 $3")
        return out
    }

    private fun splitGluedFunctionWords(text: String): String =
        gluedPrepositions.replace(text) { m ->
            val left = m.groupValues[1]
            val mid = m.groupValues[2]
            "$left $mid"
        }

    /** "N arendra" → "Narendra" */
    private fun mergeLeadingLetterFragments(text: String): String =
        Regex("""\b([\p{Lu}]) ([\p{Ll}]{4,})""").replace(text, "$1$2")

    private fun insertMissingSpaces(text: String): String {
        var out = text
        out = Regex("""([\p{Ll}áàâãéêíóôõúç])([\p{Lu}ÁÀÂÃÉÊÍÓÔÕÚÇ])""").replace(out, "$1 $2")
        out = Regex("""([A-Z]{2,})([a-z][\p{Ll}]*)""").replace(out, "$1 $2")
        out = Regex("""([\p{L}])(\d)""").replace(out, "$1 $2")
        out = Regex("""(\d)(?!(?:st|nd|rd|th)\b)([\p{Ll}])""", RegexOption.IGNORE_CASE)
            .replace(out, "$1 $2")
        out = Regex("""([.,!?;:])([\p{L}])""").replace(out, "$1 $2")
        return out
    }

    private fun collapseDuplicateSpaces(text: String): String =
        text.replace(Regex("""\s{2,}"""), " ").trim()

    /** Common Qwen BPE splits in math and Portuguese explanations. */
    private fun repairKnownBpeSplits(text: String): String {
        var out = text
        val repairs = listOf(
            Regex("""\bApp lying\b""") to "Applying",
            Regex("""\bApploying\b""", RegexOption.IGNORE_CASE) to "Applying",
            Regex("""\bDifferent iation\b""", RegexOption.IGNORE_CASE) to "Differentiation",
            Regex("""\bDeriv ative\b""", RegexOption.IGNORE_CASE) to "Derivative",
            Regex("""\bbetweenmol\b""", RegexOption.IGNORE_CASE) to "between mol",
            Regex("""\bmol ality\b""", RegexOption.IGNORE_CASE) to "molality",
            Regex("""\bM olarity\b""") to "Molarity",
            Regex("""\btrans\s+for\s+maç[aã]o(f[ií]sica)?\b""", RegexOption.IGNORE_CASE) to "transformação física",
            Regex("""\bmaç[aã]of[ií]sica\b""", RegexOption.IGNORE_CASE) to "transformação física",
            Regex("""\bpart\s+ículas\b""", RegexOption.IGNORE_CASE) to "partículas",
            Regex("""\bsubatóm\s+icas\b""", RegexOption.IGNORE_CASE) to "subatómicas",
            Regex("""\bcom\s+posição\b""", RegexOption.IGNORE_CASE) to "composição",
            Regex("""\bexem\s+plo\b""", RegexOption.IGNORE_CASE) to "exemplo",
            Regex("""\ba\s+for\s+mação\b""", RegexOption.IGNORE_CASE) to "a formação",
            Regex("""\bsignific\s+ativos\b""", RegexOption.IGNORE_CASE) to "significativos",
            Regex("""\bgera\s+lmente\b""", RegexOption.IGNORE_CASE) to "geralmente",
            Regex("""\bsentindob\s+em\b""", RegexOption.IGNORE_CASE) to "sentindo bem",
            Regex("""\bem\s+ocionais\b""", RegexOption.IGNORE_CASE) to "emocionais",
            Regex("""\btalvezsejamelhorconsid\b""", RegexOption.IGNORE_CASE) to "talvez seja melhor consid",
            Regex("""\bera\s+ropções\b""", RegexOption.IGNORE_CASE) to "erar opções",
            Regex("""\btrans\s+for\s+maçãof[ií]sica\b""", RegexOption.IGNORE_CASE) to "transformação física",
        )
        for ((pattern, replacement) in repairs) {
            out = pattern.replace(out, replacement)
        }
        return out
    }
}
