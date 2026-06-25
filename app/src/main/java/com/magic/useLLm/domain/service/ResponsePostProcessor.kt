package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.PlainTextResponseSanitizer
import com.magic.useLLm.domain.service.QueryLanguage
import com.magic.useLLm.domain.service.StreamTextNormalizer
import com.magic.useLLm.domain.service.UserPromptAugmenter
/**
 * Trims runaway repetition and caps answer length after streaming completes.
 */
object ResponsePostProcessor {

    fun finalize(
        text: String, 
        maxChars: Int, 
        enforceMaxLength: Boolean = true,
        queryKind: UserPromptAugmenter.QueryKind = UserPromptAugmenter.QueryKind.GENERAL
    ): String {
        if (text.isEmpty()) return text
        var out = trimRepetitiveTail(text.trim())
        SafetyGuardrail.replaceModelSafetyLecture(out)?.let { return it }
        out = StreamTextNormalizer.normalize(out)
        SafetyGuardrail.replaceModelSafetyLecture(out)?.let { return it }
        
        // Validate mathematical answers for consistency
        if (queryKind == UserPromptAugmenter.QueryKind.MATH) {
            out = validateMathematicalAnswer(out)
        }
        
        if (enforceMaxLength) {
            out = truncateAtSentenceBoundary(out, maxChars)
        }
        return PlainTextResponseSanitizer.sanitize(out)
    }

    fun trimRepetitiveTail(text: String): String {
        if (text.length < 40) return text

        var out = trimDuplicateLines(text)
        out = trimDuplicateSentences(out)
        out = trimRepeatingSuffix(out)
        return out.trim()
    }

    private fun trimDuplicateLines(text: String): String {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2) return text
        val last = lines.last()
        if (lines.count { it.equals(last, ignoreCase = true) } < 2) return text
        val mutable = lines.toMutableList()
        while (mutable.size >= 2 && mutable.last().equals(mutable[mutable.lastIndex - 1], ignoreCase = true)) {
            mutable.removeAt(mutable.lastIndex)
        }
        return mutable.joinToString("\n")
    }

    private fun trimDuplicateSentences(text: String): String {
        val sentences = text.split(Regex("""(?<=[.!?])\s+""")).map { it.trim() }.filter { it.isNotEmpty() }
        if (sentences.size < 2) return text
        val last = sentences.last()
        if (sentences.count { it.equals(last, ignoreCase = true) } < 2) return text
        val mutable = sentences.toMutableList()
        while (mutable.size >= 2 &&
            mutable.last().equals(mutable[mutable.lastIndex - 1], ignoreCase = true)
        ) {
            mutable.removeAt(mutable.lastIndex)
        }
        return mutable.joinToString(" ")
    }

    private fun trimRepeatingSuffix(text: String): String {
        val trimmed = text.trimEnd()
        val maxUnit = minOf(120, trimmed.length / 2)
        for (len in maxUnit downTo 24) {
            if (trimmed.length <= len) continue
            val suffix = trimmed.takeLast(len).trim()
            val prefix = trimmed.dropLast(len).trimEnd()
            if (suffix.length >= 24 && prefix.endsWith(suffix, ignoreCase = true)) {
                return prefix.trimEnd()
            }
        }
        return trimmed
    }

    fun truncateAtSentenceBoundary(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val slice = text.take(maxChars)
        val lastStop = maxOf(
            slice.lastIndexOf('.'),
            slice.lastIndexOf('!'),
            slice.lastIndexOf('?'),
            slice.lastIndexOf('\n'),
        )
        return if (lastStop >= maxChars / 3) {
            slice.take(lastStop + 1).trimEnd()
        } else {
            slice.trimEnd() + "…"
        }
    }

    /**
     * Validates mathematical answers for common issues and consistency.
     * Ensures proper answer format and catches obvious arithmetic errors.
     */
    private fun validateMathematicalAnswer(text: String): String {
        var validated = text
        
        // Ensure math responses have proper answer format
        if (!hasProperMathAnswer(validated)) {
            validated = ensureMathAnswerFormat(validated)
        }
        
        // Check for obvious arithmetic inconsistencies
        validated = checkArithmeticConsistency(validated)
        
        return validated
    }

    private fun hasProperMathAnswer(text: String): Boolean {
        val answerPattern = Regex("""(?i)(answer|resposta):\s*[a-z]\s*=\s*[\d\-+.,]+""")
        return answerPattern.containsMatchIn(text)
    }

    private fun ensureMathAnswerFormat(text: String): String {
        // Try to extract variable assignments from the text
        val variablePattern = Regex("""([a-z])\s*=\s*([\d\-+.,]+)""")
        val matches = variablePattern.findAll(text).toList()
        
        if (matches.isNotEmpty()) {
            val answers = matches.map { "${it.groupValues[1]} = ${it.groupValues[2]}" }
            val answerLine = if (QueryLanguage.isPortuguese(text)) {
                "Resposta: ${answers.joinToString(", ")}"
            } else {
                "Answer: ${answers.joinToString(", ")}"
            }
            
            // Only add if not already present
            if (!text.contains(Regex("""(?i)(answer|resposta):"""))) {
                return "$text\n$answerLine"
            }
        }
        
        return text
    }

    private fun checkArithmeticConsistency(text: String): String {
        // Basic sanity checks for common arithmetic mistakes
        // This is a simple validation - for more complex validation, 
        // the deterministic solvers should be used instead
        
        // Check for impossible results (like negative solutions to clearly positive problems)
        val negativeResultPattern = Regex("""([a-z])\s*=\s*-[\d.,]+""")
        val hasNegativeResults = negativeResultPattern.containsMatchIn(text)
        
        // If there are concerning patterns, add a note about verification
        if (hasNegativeResults && text.contains(Regex("""(?i)(positive|greater than|maior que)"""))) {
            val note = if (QueryLanguage.isPortuguese(text)) {
                "\nNota: Verifique se o resultado está correto."
            } else {
                "\nNote: Please verify this result is correct."
            }
            return text + note
        }
        
        return text
    }
}

