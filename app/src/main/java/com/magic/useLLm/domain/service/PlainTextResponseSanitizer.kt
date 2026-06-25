package com.magic.useLLm.data

/**
 * Strips LaTeX the model sometimes emits despite plain-text instructions.
 */
object PlainTextResponseSanitizer {

    /** Converts model LaTeX to readable plain text for display (app does not render LaTeX). */
    fun sanitize(text: String): String {
        if (text.isEmpty()) return text
        var out = text
        out = out.replace("""\(""", "").replace("""\)""", "")
        out = out.replace("""\[""", "").replace("""\]""", "")
        // Orphan delimiters when the model emits only closing tags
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
        return out.replace(Regex("""\n{3,}"""), "\n\n").trim()
    }
}
