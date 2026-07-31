package com.magic.useLLm.domain.service

/**
 * Answers simple Python-style print requests without invoking the on-device LLM.
 */
object CodingToolRouter {

    private val printNamePattern = Regex(
        """(?i)print\s+(?:your\s+)?name\s+(?:using\s+)?(?:python|py)\b""",
    )
    private val printLiteralPattern = Regex(
        """(?i)print\s*\(\s*["']([^"']+)["']\s*\)""",
    )
    private val printNumberPattern = Regex(
        """(?i)print\s*\(\s*(\d+(?:\.\d+)?)\s*\)""",
    )

    fun tryAnswer(query: String): String? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null

        if (printNamePattern.containsMatchIn(trimmed)) {
            val name = "Magic Book Assistant"
            return buildString {
                appendLine("print(\"$name\")")
                appendLine()
                append("# Output:")
                appendLine(name)
            }.trimEnd()
        }

        printLiteralPattern.find(trimmed)?.let { match ->
            val value = match.groupValues[1].trim()
            if (value.isNotEmpty()) {
                return buildString {
                    appendLine("print(\"$value\")")
                    appendLine()
                    append("# Output:")
                    appendLine(value)
                }.trimEnd()
            }
        }

        printNumberPattern.find(trimmed)?.let { match ->
            val value = match.groupValues[1]
            return buildString {
                appendLine("print($value)")
                appendLine()
                append("# Output:")
                appendLine(value)
            }.trimEnd()
        }

        return null
    }
}
