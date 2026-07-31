package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.IncompleteResponseDetector
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncompleteResponseDetectorTest {

    @Test
    fun detectsDerivativeStoppedAtNotation() {
        val text =
            "To find the derivative of f(x) = yx^3, apply the product rule.\n" +
                "Step 1: u = y, v = x^3\n" +
                "f'(x)"
        assertTrue(IncompleteResponseDetector.isIncomplete(text))
    }

    @Test
    fun acceptsDerivativeWithAnswerLine() {
        val text =
            "Step 1: apply the product rule.\n" +
                "f'(x) = y * 3x^2 + x^3 * y'\n" +
                "Answer: f'(x) = 3yx^2 + x^3 y'"
        assertFalse(IncompleteResponseDetector.isIncomplete(text))
    }

    @Test
    fun detectsUnclosedLatex() {
        val text = "Step 1: Ohm's Law\n\\[ I = \\frac{12 \\, \\text{V}}"
        assertTrue(IncompleteResponseDetector.isIncomplete(text))
    }

    @Test
    fun detectsEllipsisTruncation() {
        val text = "Step 1: Calculate the voltage across the resistor using Ohm's law…"
        assertTrue(IncompleteResponseDetector.isIncomplete(text))
    }

    @Test
    fun detectsHardCharCapWithoutClosingPunctuation() {
        val cap = 1400
        val text = "x".repeat(cap)
        assertTrue(IncompleteResponseDetector.isIncomplete(text, cap))
    }

    @Test
    fun acceptsStemAnswerAtCharCap() {
        val cap = 50
        val text = "x".repeat(46) + "24 W"
        assertFalse(IncompleteResponseDetector.isIncomplete(text, cap))
    }

    @Test
    fun acceptsCompleteAnswer() {
        val text = "Step 1: I = 12 / 6 = 2 A\nAnswer: I = 2 A, P = 24 W"
        assertFalse(IncompleteResponseDetector.isIncomplete(text))
    }

    @Test
    fun detectsAlanTuringStyleTruncation() {
        val text =
            "Alan Turing was a British mathematician, computer scientist, and cryptanalyst " +
                "who is widely recognized as the father of computer science and artificial intelligence. " +
                "He is best known for his work"
        assertTrue(IncompleteResponseDetector.isIncomplete(text))
    }

    @Test
    fun acceptsCompleteBiography() {
        val text =
            "Alan Turing was a British mathematician. He is best known for his work on " +
                "code-breaking during World War II."
        assertFalse(IncompleteResponseDetector.isIncomplete(text))
    }
}
