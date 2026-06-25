package com.magic.useLLm.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlainTextResponseSanitizerTest {

    @Test
    fun stripsOrphanClosingDelimiters() {
        val input = "Find the derivative of f(x) = yx^3\\) with respect to x\\)"
        val out = PlainTextResponseSanitizer.sanitize(input)
        assertFalse(out.contains("""\)"""))
        assertTrue(out.contains("f(x) = yx"))
        assertTrue(out.contains("3") || out.contains("³"))
    }

    @Test
    fun stripsInlineLatexDelimiters() {
        val input = """Ohm's Law: \( I \) through a resistor is \( I = V / R \)"""
        val out = PlainTextResponseSanitizer.sanitize(input)
        assertFalse(out.contains("""\("""))
        assertFalse(out.contains("""\)"""))
        assertTrue(out.contains("I"))
    }

    @Test
    fun convertsFracAndSqrt() {
        val input = """\[ I = \frac{12 \, \text{V}}{6 \, \Omega} \]"""
        val out = PlainTextResponseSanitizer.sanitize(input)
        assertTrue(out.contains("12"))
        assertTrue(out.contains("/"))
        assertFalse(out.contains("""\frac"""))
    }

    @Test
    fun convertsBhaskaraStyleLatex() {
        val input = """x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}"""
        val out = PlainTextResponseSanitizer.sanitize(input)
        assertTrue(out.contains("±"))
        assertTrue(out.contains("sqrt"))
        assertFalse(out.contains("""\pm"""))
    }
}
