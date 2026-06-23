package com.magic.useLLm.data

object ScienceToolRouter {

    fun tryAnswer(query: String): String? {
        val result = ScienceFormulaTool.trySolve(query) ?: return null
        return result.steps.joinToString(separator = "\n")
    }
}
