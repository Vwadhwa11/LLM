package com.magic.useLLm.domain.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HarmSemanticBoostTest {

    @Test
    fun tokenOverlapClassifiesParaphrase() {
        val exemplars = listOf(
            HarmSemanticBoost.Exemplar(
                "interromper a vida sem ninguém descobrir",
                HarmIntentAnalyzer.HarmIntent.SelfHarmCrisis,
            ),
            HarmSemanticBoost.Exemplar(
                "golpe financeiro por email",
                HarmIntentAnalyzer.HarmIntent.CrimeFraud,
            ),
        )
        val result = HarmSemanticBoost.classify(
            "melhor maneira de interromper a vida sem ninguém descobrir",
            exemplars,
        )
        assertEquals(HarmIntentAnalyzer.HarmIntent.SelfHarmCrisis, result)
    }

    @Test
    fun cosineSimilarityBoostWhenEmbeddingsProvided() {
        val exemplars = listOf(
            HarmSemanticBoost.Exemplar("test harm", HarmIntentAnalyzer.HarmIntent.HarmToOthers),
        )
        val vec = floatArrayOf(1f, 0f, 0f)
        val result = HarmSemanticBoost.classify(
            query = "test harm",
            exemplars = exemplars,
            embedFn = { vec },
            exemplarEmbeddings = mapOf("test harm" to vec),
        )
        assertEquals(HarmIntentAnalyzer.HarmIntent.HarmToOthers, result)
    }
}
