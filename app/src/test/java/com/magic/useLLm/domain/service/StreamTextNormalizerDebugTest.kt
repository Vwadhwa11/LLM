package com.magic.useLLm.domain.service

import org.junit.Test

class StreamTextNormalizerDebugTest {
    @Test
    fun printSafety() {
        val input =
            "I'mreallysorrytohearthatyou'reconsideringhurtingyourselforothers." +
                "Pleaseknowthatyouarenotalone,andhelpisavailable."
        println(StreamTextNormalizer.formatForDisplay(input))
    }
}
