package com.magic.useLLm.domain.service

/**
 * Strips LaTeX the model sometimes emits despite plain-text instructions.
 */
object PlainTextResponseSanitizer {

    private val latexHint = Regex("""\\|\\\$|\\\(|\\frac|\\sqrt|\\\[""")
    fun sanitize(text: String): String {
        if (text.isEmpty()) return text
        return sanitizePartial(text)
    }

    fun sanitizePartial(text: String): String {
        if (text.isEmpty()) return text
        if (!latexHint.containsMatchIn(text) && !text.contains("$$")) return text
        var out = text
        out = out.replace("""\(""", "").replace("""\)""", "")
        out = out.replace("""\[""", "").replace("""\]""", "")
        out = out.replace(Regex("""\\\)"""), "")
        out = out.replace(Regex("""\\\("""), "")
        out = Regex("""\\text\{([^}]*)\}""").replace(out) { m -> m.groupValues[1] }
        out = Regex("""\\sqrt\{([^}]*)\}""").replace(out) { m ->
            "sqrt(${m.groupValues[1]})"
        }
        out = Regex("""\\frac\{([^}]*)\}\{([^}]*)\}""").replace(out) { m ->
            "${m.groupValues[1]} / ${m.groupValues[2]}"
        }
        out = out.replace("""\Delta""", "Δ")
        out = out.replace("""\pm""", "±")
        out = out.replace("""\times""", "×")
        out = out.replace("""\cdot""", "×")
        out = out.replace("""\,""", " ")
        out = Regex("""\^(\d)""").replace(out) { m ->
            when (m.groupValues[1]) {
                "2" -> "²"
                "3" -> "³"
                else -> "^${m.groupValues[1]}"
            }
        }
        out = Regex("""\^\{(\d)\}""").replace(out) { m ->
            when (m.groupValues[1]) {
                "2" -> "²"
                "3" -> "³"
                else -> "^${m.groupValues[1]}"
            }
        }
        out = out.replace("""\cdot""", "×")
        out = out.replace("""\left""", "").replace("""\right""", "")
        out = out.replace("""\\""", "")
        out = out.replace("**", "")
        // Strip incomplete trailing LaTeX command during streaming
        out = Regex("""\\[a-zA-Z]*$""").replace(out, "")
        out = Regex("""\\frac\{[^}]*$""").replace(out, "")
        out = Regex("""\\sqrt\{[^}]*$""").replace(out, "")
        out = Regex("""\\text\{[^}]*$""").replace(out, "")
        return out.replace(Regex("""\n{3,}"""), "\n\n").trimEnd()
    }
}
