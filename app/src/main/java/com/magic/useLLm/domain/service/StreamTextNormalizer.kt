package com.magic.useLLm.data

/**
 * Repairs LiteRT streaming artifacts: glued words (WorldWarII) and split tokens (mol ality).
 */
object StreamTextNormalizer {

    private val gluedWordEndings = Regex(
        """(?i)\b([\p{L}]{4,})(com|para|por|que)\b""",
    )

    private val gluedPrepositions = Regex(
        """(?i)([\p{L}]{4,})(com|para|por|em|que|foi|era|the|and|for|was|due|war|this)(?=\s|[,.;!?]|$)""",
    )

    fun normalize(text: String): String {
        if (text.isEmpty()) return text
        var out = GluedTextRestorer.restorePartial(text)
        out = repairKnownBpeSplits(out)
        out = mergeLeadingLetterFragments(out)
        out = splitGluedWordEndings(out)
        out = splitGluedPortuguese(out)
        out = SplitWordRepair.repair(out)
        out = splitGluedFunctionWords(out)
        out = splitMidWordGlue(out)
        out = SplitWordRepair.repair(out)
        out = insertMissingSpaces(out)
        out = collapseDuplicateSpaces(out)
        return out
    }

    /** Light touch for streaming chunks — fixes common camelCase glue without full BPE repair. */
    fun formatStreamChunk(text: String): String {
        if (text.isEmpty()) return text
        var out = GluedTextRestorer.restorePartial(text)
        if (!out.contains(' ') && out.length >= 12) {
            out = GluedTextRestorer.restoreBoundaries(out)
        }
        out = insertMissingSpaces(out)
        return if (out.contains('\\')) PlainTextResponseSanitizer.sanitize(out) else out
    }

    /** Normalize streamed or final assistant text for display. */
    fun formatForDisplay(text: String): String {
        if (text.isEmpty()) return text
        val normalized = normalize(text)
        return if (normalized.contains('\\')) {
            PlainTextResponseSanitizer.sanitize(normalized)
        } else {
            normalized
        }
    }

    /** "primarilyduewar" → "primarily due war" */
    private fun splitMidWordGlue(text: String): String {
        var out = Regex("""(?i)\b([\p{L}]{4,})(due|war|this|and|for|was)(?=[\p{Ll}])""")
            .replace(text, "$1 $2")
        out = Regex("""(?i)(com|para|por|em|que|foi|era|the|and|for|was|due|war|this)([\p{Ll}]{3,})""")
            .replace(out, "$1 $2")
        return out
    }

    private fun splitGluedWordEndings(text: String): String =
        gluedWordEndings.replace(text) { m ->
            "${m.groupValues[1]} ${m.groupValues[2]}"
        }

    private fun splitGluedPortuguese(text: String): String {
        var out = text
        out = Regex("""(?i)\b([\p{L}]{3,})(com|para|por)\b""").replace(out, "$1 $2")
        out = Regex("""(?i)\b(as)(suas)\b""").replace(out, "$1 $2")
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
        Regex("""\b([\p{Lu}]) ([\p{Ll}]{2,})""").replace(text, "$1$2")

    private fun insertMissingSpaces(text: String): String {
        var out = text
        out = Regex("""([\p{Ll}áàâãéêíóôõúç])([\p{Lu}ÁÀÂÃÉÊÍÓÔÕÚÇ])""").replace(out, "$1 $2")
        // Acronym glued to next word (e.g. "CEOsince" → "CEO since")
        out = Regex("""([A-Z]{2,})([a-z][\p{Ll}]*)""").replace(out, "$1 $2")
        out = Regex("""([\p{L}])(\d)""").replace(out, "$1 $2")
        out = Regex("""(\d)([\p{L}])""").replace(out, "$1 $2")
        out = Regex("""([.,!?;:])([\p{L}])""").replace(out, "$1 $2")
        return out
    }

    private fun collapseDuplicateSpaces(text: String): String =
        text.replace(Regex("""\s{2,}"""), " ").trim()

    /** Common Qwen BPE splits in math explanations. */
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
        )
        for ((pattern, replacement) in repairs) {
            out = pattern.replace(out, replacement)
        }
        return out
    }
}
