package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.ResponsePostProcessor
/**
 * Detects answers that were likely cut off before the model finished.
 * Optimized for mobile LLM inference with RAM/OOM constraints.
 */
object IncompleteResponseDetector {

  private val latexStart = Regex("""\\\[|\\frac|\\text\{""")
  private val endsMidFormula = Regex("""[=+\-*/(\[\{]\s*$""")
  private val endsWithArticle = Regex("""\b(the|and|with|from|to|of|a|an|is|are|was|for|in|as|on|at|by)\s*$""", RegexOption.IGNORE_CASE)
  private val endsWithPortugueseArticle = Regex("""\b(e|o|a|de|para|com|em|um|uma|que|é|são|foi)\s*$""", RegexOption.IGNORE_CASE)
  private     val truncationPatterns = listOf(
        Regex("""(step|etapa|passo)\s+\d+\s*[:.]?\s*$""", RegexOption.IGNORE_CASE),
        Regex("""(let me|deixe-me|vou)\s*$""", RegexOption.IGNORE_CASE),
        Regex("""(?i)(power rule|chain rule|product rule|quotient rule)\s*$"""),
    )
  private val endsMidClause = Regex(
    """(?i)(best known for|known for|such as|including|as a|as an)\s+[\w\s]{1,40}$""",
  )

  fun isIncomplete(text: String, maxChars: Int? = null): Boolean {
    val trimmed = text.trim()
    if (trimmed.length < 40) return false

    // Length-cap truncation marker from ResponsePostProcessor
    if (trimmed.endsWith("…") || trimmed.endsWith("...")) return true

    // Hit the streaming char cap without a natural sentence ending
    if (maxChars != null && trimmed.length >= maxChars) {
      if (trimmed.endsWith('…') || trimmed.endsWith("...")) return true
      if (trimmed.endsWith('.') || trimmed.endsWith('!') || trimmed.endsWith('?')) return false
      if (Regex("""(?i)(\d+\s*[AWVΩ%°]|[AWVΩ]|W|A|V)\s*$""").containsMatchIn(trimmed)) return false
      return true
    }

    // Good terminal markers
    if (trimmed.endsWith('.') || trimmed.endsWith('!') || trimmed.endsWith('?')) return false
    if (trimmed.endsWith("Answer:") || trimmed.endsWith("answer:") || 
        trimmed.endsWith("Resposta:") || trimmed.endsWith("resposta:")) return false

    // Unclosed formulas (stronger check)
    if (latexStart.containsMatchIn(trimmed) && !trimmed.contains("""\]""")) return true
    if (trimmed.contains("""\[""") && !trimmed.contains("""\]""")) return true
    
    // Only check mid-formula if NOT followed by more text on the same line
    val lastLine = trimmed.lineSequence().last().trim()
    if (endsMidFormula.containsMatchIn(lastLine) && lastLine.length < 20) return true

    // Trailing single letter or short incomplete line
    if (lastLine.length == 1 && lastLine[0].isLetter()) return true
    if (lastLine.length <= 3 && lastLine.none { it.isDigit() }) {
      if (lastLine.matches(Regex("""[A-Za-z]+"""))) return true
    }

    // Ends with weak terminal (but not if followed by a complete sentence marker)
    if (!trimmed.endsWith('.') && !trimmed.endsWith('A') && !trimmed.endsWith('W')) {
      if (endsWithArticle.containsMatchIn(trimmed)) return true
      if (endsWithPortugueseArticle.containsMatchIn(trimmed)) return true
    }
    
    if (trimmed.endsWith(":") || (trimmed.endsWith(",") && lastLine.length < 10)) return true

    // Step-based answers without conclusion (Step 1 / 1. numbering)
    val asksForAnswer = trimmed.contains(Regex("""(?i)step\s+\d|etapa\s+\d|passo\s+\d|^\d+\.\s""", RegexOption.MULTILINE))
    val hasFinalAnswer = hasCompleteMathConclusion(trimmed)
    if (asksForAnswer && !hasFinalAnswer && trimmed.length > 100) return true

    // Derivative setup without a finished result (e.g. stops at "f'(x)" mid-explanation)
    if (Regex("""(?i)deriv|differentiat|product rule|chain rule|power rule""").containsMatchIn(trimmed) &&
        !hasFinalAnswer
    ) {
      if (Regex("""(?i)f'\s*\([^)]*\)\s*$""").containsMatchIn(trimmed.lastLine())) return true
      if (Regex("""(?i)(step|passo|etapa)\s+\d+""").containsMatchIn(trimmed) &&
          trimmed.length > 80 &&
          !trimmed.contains(Regex("""(?i)(answer|resposta)\s*:"""))
      ) {
        return true
      }
    }

    // Check for truncation patterns (mid-explanation)
    for (pattern in truncationPatterns) {
      if (pattern.containsMatchIn(trimmed)) return true
    }

    if (endsMidClause.containsMatchIn(trimmed)) return true

    // Long prose answer stopped mid-sentence (no closing punctuation)
    if (trimmed.length >= 120 &&
      !trimmed.endsWith('.') &&
      !trimmed.endsWith('!') &&
      !trimmed.endsWith('?') &&
      lastLine.lastOrNull()?.isLetter() == true
    ) {
      return true
    }

    return false
  }

  private fun hasCompleteMathConclusion(text: String): Boolean {
    if (Regex("""(?i)(answer|resposta)\s*:""").containsMatchIn(text)) return true
    if (Regex("""(?i)f'\s*\([^)]*\)\s*=\s*\S""").containsMatchIn(text)) return true
    if (Regex("""(?i)(therefore|logo|portanto|thus)\s*,?\s*[a-z]\s*=\s*[\d\-+.,]+""").containsMatchIn(text)) {
      return true
    }
    return false
  }

  private fun String.lastLine(): String = lineSequence().lastOrNull()?.trim().orEmpty()
}
