package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.UserPromptAugmenter
/**
 * Detects when the model ignores a real question and replies with a generic intro greeting.
 */
object GenericGreetingDetector {

    private val greetingPattern = Regex(
        """(?i)(Magic\s*Book\s*Assistant|MagicBook Assistant|I can help you learn|""" +
            """Let's get started|Let's learn together|here to help you|""" +
            """invite them to ask|Hello there|Olá! Sou|Sou o Magic|""" +
            """I'm Magic Book Assistant|friendly guide on all things)""",
    )

    private val factualQueryPattern = Regex(
        """(?i)(who (was|is)|what is|tell me about|difference between|solve for|""" +
            """quem (foi|é)|o que é|diferença entre|president of|presidente)""",
    )

    fun isGenericGreetingResponse(userQuery: String, assistantText: String): Boolean {
        val query = userQuery.trim()
        val answer = assistantText.trim()
        if (query.isEmpty() || answer.isEmpty()) return false
        if (UserPromptAugmenter.classify(query) == UserPromptAugmenter.QueryKind.GENERAL &&
            !query.contains(Regex("""(?i)olá|oi|hello|hi|quem é você|who are you"""))
        ) {
            return false
        }
        if (!greetingPattern.containsMatchIn(answer)) return false
        if (factualQueryPattern.containsMatchIn(query)) return true
        return !answer.contains(
            Regex("""(?i)(bolsonaro|lula|tiradentes|salvador|presidente|answer|resposta|hitler|turing|modi)"""),
        )
    }
}
