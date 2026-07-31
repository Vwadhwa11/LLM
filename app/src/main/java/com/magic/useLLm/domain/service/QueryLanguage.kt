package com.magic.useLLm.domain.service

object QueryLanguage {

    private val portugueseHint = Regex(
        """(?i)\b(qual|quais|quem|onde|quando|passo|valor|equa[cç][aã]o|você|voce|não|nao|""" +
            """ção|ã|õ|olá|ola|obrigad|fundamentos|testes|fórmula|formula|átomo|atomo|""" +
            """célula|celula|como|porque|porquê|explique|resposta|português|portugues)\b""",
    )

    private val portugueseChars = Regex("""[ãõáéíóúâêôàç]""", RegexOption.IGNORE_CASE)

    fun isPortuguese(query: String): Boolean =
        portugueseHint.containsMatchIn(query) || portugueseChars.containsMatchIn(query)
}
