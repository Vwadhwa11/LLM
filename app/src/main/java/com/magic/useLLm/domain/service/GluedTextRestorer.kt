package com.magic.useLLm.data

/**
 * Best-effort spacing for model output that arrived without whitespace.
 */
object GluedTextRestorer {

    fun restoreIfNeeded(text: String): String = restorePartial(text)

    /** Fixes glued fragments while preserving existing spaces. */
    fun restorePartial(text: String): String {
        if (text.isEmpty()) return text
        var out = applyKnownPhraseFixes(text)
        if (!out.contains(' ')) {
            out = if (out.length < 8) out else insertBoundaries(out)
        }
        return out
    }

    /** Inserts spaces at punctuation / case boundaries inside a glued fragment. */
    fun restoreBoundaries(text: String): String {
        if (text.isEmpty() || text.contains(' ')) return text
        return insertBoundaries(text)
    }

    private fun applyKnownPhraseFixes(text: String): String {
        var out = text
        val fixes = listOf(
            Regex("""(?i)I'msorry""") to "I'm sorry",
            Regex("""(?i)Ican'thelp""") to "I can't help",
            Regex("""(?i)can'thelp""") to "can't help",
            Regex("""(?i)Ican't""") to "I can't",
            Regex("""(?i)Iwon't""") to "I won't",
            Regex("""(?i)Idon't""") to "I don't",
            Regex("""(?i)I'mnot""") to "I'm not",
        )
        for ((pattern, replacement) in fixes) {
            out = pattern.replace(out, replacement)
        }
        return out
    }

    private fun insertBoundaries(text: String): String {
        var out = text
        out = insertEnglishWordBoundaries(out)
        val spaced = StringBuilder(out.length + 24)
        out.forEachIndexed { index, char ->
            if (index > 0 && needsSpace(out[index - 1], char)) {
                spaced.append(' ')
            }
            spaced.append(char)
        }
        return spaced.toString()
    }

    /**
     * Splits long glued runs like "Tofindthederivativeofthefunction" using common words.
     */
    private fun insertEnglishWordBoundaries(text: String): String {
        var out = text
        for (word in ENGLISH_GLUE_WORDS) {
            out = Regex("(?i)(?<=[a-z])($word)").replace(out, " $1")
        }
        return out
    }

    private fun needsSpace(previous: Char, next: Char): Boolean {
        if (next.isWhitespace() || previous.isWhitespace()) return false
        if (next in ".,;:!?)]}\"'") return false
        if (previous in "([{\"'") return false
        if (previous in ",.;:!?]" && next.isLetter()) return true
        if (previous.isLowerCase() && next.isUpperCase()) return true
        if (previous.isDigit() && next.isLetter()) return true
        if (previous.isLetter() && next.isDigit()) return true
        if (previous == '=' || next == '=') return true
        if (previous == ')' && next.isLetter()) return true
        return false
    }

    private val ENGLISH_GLUE_WORDS = listOf(
        "differentiation", "derivative", "function", "product", "respect", "applying",
        "variable", "constant", "therefore", "equation", "formula", "theorem",
        "states", "given", "answer", "first", "second", "third", "fourth",
        "because", "find", "need", "have", "with", "from", "that", "this",
        "then", "when", "where", "which", "rule", "case", "step", "let", "use",
        "and", "the", "for", "are", "was", "you", "our", "not", "can",
    ).sortedByDescending { it.length }
}
