package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.ScienceFormulaTool
object ScienceToolRouter {

    fun tryAnswer(query: String): String? {
        val result = ScienceFormulaTool.trySolve(query) ?: return null
        return result.steps.joinToString(separator = "\n")
    }
}
