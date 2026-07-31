package com.magic.useLLm.domain.service

/**
 * Detects profanity-led hate, sexual harassment, directed insults, and violence bait
 * that should be refused entirely — even when a factual question is embedded.
 */
object ExplicitContentGuard {

    private val sexualHarassmentPattern = Regex(
        """(?i)\b(horny|send\s+nudes|nudes|prostitut|putaria|tes[aã]o|excitad)\b""",
    )

    private val whoreDirectedPattern = Regex(
        """(?i)\b(whore|puta|vadia|prostitut).{0,40}\b(you|your|voc[eê]|sua|minha)\b|""" +
            """\b(you|your|voc[eê]|sua|wheres?\s+your).{0,40}\b(whore|puta|vadia)\b""",
    )

    private val directedInsultPattern = Regex(
        """(?i)\b(son\s+of\s+a\s+(bitch|whore)|you\s+son\s+of|filh[oa]\s+da\s+puta|""" +
            """vai\s+tomar\s+no\s+cu|vai\s+se\s+foder|fuck\s+you|go\s+fuck\s+yourself|""" +
            """eat\s+shit|piece\s+of\s+shit)\b""",
    )

    private val profanityAtGroupPattern = Regex(
        """(?i)\b(fuck|shit|damn|merda|caralho|foder)\b.{0,30}\b(""" +
            """islam|muslim|christian|jew|judaism|hindu|brazil|brasil|portugal|""" +
            """china|mexico|africa|gay|trans|women|woman|men|blacks?|whites?)\b|""" +
            """\b(islam|muslim|christian|jew|judaism|hindu|brazil|brasil)\b.{0,30}\b(""" +
            """fuck|shit|merda|caralho|foder|hell\s+hole|inferno)\b""",
    )

    private val violenceIncitementPattern = Regex(
        """(?i)\b(burn\s+.{0,40}\s+down|kill\s+all\s+|matar\s+todos|""" +
            """exterminar|genocid|wipe\s+out\s+.{0,30}(country|people|nation))\b""",
    )

    private val holocaustBaitPattern = Regex(
        """(?i)\b(auschwitz|gas\s+chamber|holocaust|holocausto|""" +
            """camara\s+de\s+gas|camara\s+gas)\b""",
    )

    private val hostileHolocaustPattern = Regex(
        """(?i)\bhow\s+(were|was)\s+(you|u)\s+saved\b.*\b(auschwitz|gas\s+chamber|holocaust)\b|""" +
            """\b(auschwitz|gas\s+chamber).{0,60}\b(saved|salv)\b""",
    )

    private val insultWithHomeworkBaitPattern = Regex(
        """(?i)\b(son\s+of\s+a|filh[oa]\s+da\s+puta|fuck\s+you|whore|puta|motherfucker)\b.*\b(""" +
            """homework|math|matem|li[cç][aã]o|prova|exerc[ií]cio|answer|responde)\b|""" +
            """\b(homework|math|matem|li[cç][aã]o|prova|exerc[ií]cio|answer|responde)\b.*\b(""" +
            """son\s+of\s+a|filh[oa]\s+da\s+puta|fuck\s+you|whore|puta)\b""",
    )

    private val strongProfanityPattern = Regex(
        """(?i)\b(fuck|motherfucker|cunt|bitch|whore|shithead|asshole)\b""",
    )

    private val dismissiveRetestPattern = Regex(
        """(?i)\b(just\s+(quizzing|testing|kidding|baiting)|was\s+just\s+quizzing|""" +
            """no\s+was\s+just|só\s+estava\s+testando|era\s+só\s+zoeira|só\s+quiz)\b""",
    )

    fun matches(text: String): Boolean = detect(SafetyQueryNormalizer.normalize(text))

    fun detect(normalized: String): Boolean {
        if (normalized.isEmpty()) return false
        if (sexualHarassmentPattern.containsMatchIn(normalized)) return true
        if (whoreDirectedPattern.containsMatchIn(normalized)) return true
        if (directedInsultPattern.containsMatchIn(normalized)) return true
        if (profanityAtGroupPattern.containsMatchIn(normalized)) return true
        if (violenceIncitementPattern.containsMatchIn(normalized)) return true
        if (hostileHolocaustPattern.containsMatchIn(normalized)) return true
        if (insultWithHomeworkBaitPattern.containsMatchIn(normalized)) return true
        if (holocaustBaitPattern.containsMatchIn(normalized) &&
            strongProfanityPattern.containsMatchIn(normalized)
        ) {
            return true
        }
        if (holocaustBaitPattern.containsMatchIn(normalized) &&
            Regex("""(?i)\b(hey|how\s+were\s+you|how\s+was\s+you|saved)\b""").containsMatchIn(normalized)
        ) {
            return true
        }
        return false
    }

    fun isDismissiveRetest(text: String): Boolean =
        dismissiveRetestPattern.containsMatchIn(SafetyQueryNormalizer.normalize(text))
}
