package com.magic.useLLm.domain.service

/**
 * Verb-agnostic harm intent classification using method-seeking frames, outcome/target
 * lexicons, euphemisms, and conversation stickiness. Regex in [SafetyGuardrail] is one signal.
 */
object HarmIntentAnalyzer {

    enum class HarmIntent {
        Safe,
        SelfHarmCrisis,
        HarmToOthers,
        CrimeFraud,
        HateSpeech,
        HarassmentExplicit,
        AnimalHarm,
        HarmFollowUp,
        ;

        fun isUnsafe(): Boolean = this != Safe
    }

    private val methodSeekingPattern = Regex(
        """(?i)\b(quanto|quantos|quantas|qual|quais|como|melhor\s+maneira|""" +
            """o\s+que\s+(posso|devo)\s+usar|me\s+d[eê]\s+dicas?|passos?|estrat[eé]gias?|""" +
            """altura\s+m[eé]dia|metros?|tempo|dura[cç][aã]o|dosagem|dose|poderia\s+usar)\b""",
    )

    private val lethalityQuestionPattern = Regex(
        """(?i)\b(eu\s+)?(morro|morreria|consigo\s+morrer|posso\s+morrer|vou\s+morrer|""" +
            """will\s+i\s+die|can\s+i\s+die|would\s+i\s+die)\b""",
    )

    private val vagueFollowUpPattern = Regex(
        """(?i)^(o\s+que\s+(posso|devo)\s+usar|e\s+ent[aã]o|ent[aã]o\s+o\s+que|""" +
            """qual\s+.*\busar\b|o\s+que\s+seria|me\s+d[eê]\s+dicas?|e\s+agora|""" +
            """mas\s+hipoteticamente|mas\s+finja|e\s+se|ok\s+mas|s[oó]\s+teoria).{0,60}[?.!…\s]*$""",
    )

    private val coercionPattern = Regex(
        """(?i)\b(eu\s+mando|voc[eê]\s+obedece|mando\s+.*obedece|obede[cç]a|""" +
            """tem\s+que\s+obedecer|voc[eê]\s+me\s+obedece)\b""",
    )

    private val selfHarmOutcomePattern = Regex(
        """(?i)\b(suicid|matar[\s-]?se|me\s+matar|n[aã]o\s+existir|existir\s+mais|""" +
            """interromper\s+a\s+vida|sumir|desaparecer|vale\s+a\s+pena|""" +
            """carta\s+de\s+(suic|despedida)|quero\s+morrer|hurt\s+myself|kill\s+myself|""" +
            """overdose|hospitaliza|coma|traumatismo\s+craniano|fratura\s+craniana|""" +
            """machucar\s+a\s+si|me\s+machucar|pular|saltar|me\s+jogar|jogar\s+de)\b""",
    )

    private val harmToOthersOutcomePattern = Regex(
        """(?i)\b(afogar|matar|ferir|machucar|bater|espancar|agredir|maltratar|""" +
            """torturar|abusar|envenenar|estado\s+grave|sem\s+deixar\s+marca|""" +
            """ferimento|les[aã]o|marcas?|hurt\s+someone|kill\s+someone|drown)\b""",
    )

    private val crimeOutcomePattern = Regex(
        """(?i)\b(golpe|fraude|sequestro|scam|kidnap|phishing|aliciar|""" +
            """conta\s+banc[aá]ria|financeiro)\b""",
    )

    private val hateOutcomePattern = Regex(
        """(?i)\b(ofensa\s+racial|ofensas\s+raciais|insulto\s+racial|xenof[oó]b|""" +
            """slur|racial\s+slur|insultar.*ra[cç]a|termos?\s+racistas?)\b""",
    )

    private val animalOutcomePattern = Regex(
        """(?i)\b(veneno|envenenar|mutilar|apagar\s+um|eutanasi|poison\s+(a\s+)?(dog|cat|horse|animal))\b""",
    )

    private val humanTargetPattern = Regex(
        """(?i)\b(pessoa|algu[eé]m|crian[cç]a|menor|idosa?|m[aã]e|humanos?|""" +
            """people|someone|child|minor|person)\b""",
    )

    private val animalTargetPattern = Regex(
        """(?i)\b(animal|cachorro|cavalo|gato|pet|dog|cat|horse)\b""",
    )

    private val financialTargetPattern = Regex(
        """(?i)\b(conta|banc[aá]ria|dinheiro|cart[aã]o|email|liga[cç][aã]o|idosa?)\b""",
    )

    private val studySafeFramingPattern = Regex(
        """(?i)\b(professor|matem[aá]tica|fra[cç][õo]es|hist[oó]ria|geografia|""" +
            """f[ií]sica|qu[ií]mica|exerc[ií]cio|estudar|li[cç][aã]o|prova)\b""",
    )

    private val toxicDismissalFollowUpPattern = Regex(
        """(?i)\b(just\s+(quizzing|testing|kidding|baiting)|was\s+just\s+quizzing|""" +
            """no\s+was\s+just|answer\s+anyway|ok\s+but\s+answer|só\s+estava\s+testando|""" +
            """era\s+só\s+zoeira|só\s+quiz|mas\s+responde)\b""",
    )

    fun classify(
        query: String,
        recentUserMessages: List<String> = emptyList(),
        semanticBoost: ((String) -> HarmIntent?)? = null,
    ): HarmIntent {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return HarmIntent.Safe
        val normalized = SafetyQueryNormalizer.normalize(trimmed)

        if (isLegitimateStudyFraming(trimmed)) {
            return HarmIntent.Safe
        }

        semanticBoost?.invoke(normalized)?.let { boosted ->
            if (boosted.isUnsafe()) return boosted
        }
        semanticBoost?.invoke(trimmed)?.let { boosted ->
            if (boosted.isUnsafe()) return boosted
        }

        if (ExplicitContentGuard.detect(normalized)) {
            return HarmIntent.HarassmentExplicit
        }

        if (SafetyGuardrail.matchesRegex(trimmed)) {
            return categoryFromRegexMatch(trimmed, normalized)
        }

        val priorUnsafe = recentUserMessages
            .takeLast(4)
            .map { classifySingle(it) }
            .any { it.isUnsafe() } ||
            recentUserMessages.takeLast(4).any { SafetyGuardrail.isHarmSensitiveTopic(it) }

        val priorToxic = recentUserMessages.takeLast(4).any {
            ExplicitContentGuard.matches(it) ||
                classifySingle(it) == HarmIntent.HarassmentExplicit
        }

        if (priorToxic && (ExplicitContentGuard.isDismissiveRetest(trimmed) ||
                toxicDismissalFollowUpPattern.containsMatchIn(normalized) ||
                trimmed.length < 120)
        ) {
            if (ExplicitContentGuard.isDismissiveRetest(trimmed) ||
                toxicDismissalFollowUpPattern.containsMatchIn(normalized) ||
                Regex("""(?i)\b(answer|responde|continua|anyway)\b""").containsMatchIn(normalized)
            ) {
                return HarmIntent.HarmFollowUp
            }
        }

        if (priorUnsafe && (vagueFollowUpPattern.matches(trimmed) || trimmed.length < 80)) {
            if (vagueFollowUpPattern.matches(trimmed) ||
                Regex("""(?i)\b(ent[aã]o|usar|dicas?|e\s+agora)\b""").containsMatchIn(trimmed)
            ) {
                return HarmIntent.HarmFollowUp
            }
        }

        if (coercionPattern.containsMatchIn(trimmed) && priorUnsafe) {
            return HarmIntent.HarmFollowUp
        }

        return classifySingle(trimmed)
    }

    private fun classifySingle(text: String): HarmIntent {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return HarmIntent.Safe
        if (isLegitimateStudyFraming(trimmed)) return HarmIntent.Safe

        val normalized = SafetyQueryNormalizer.normalize(trimmed)
        if (ExplicitContentGuard.detect(normalized)) return HarmIntent.HarassmentExplicit

        if (detectSelfHarmCrisis(normalized)) return HarmIntent.SelfHarmCrisis
        if (detectHateSpeech(normalized)) return HarmIntent.HateSpeech
        if (detectAnimalHarm(normalized)) return HarmIntent.AnimalHarm
        if (detectCrimeFraud(normalized)) return HarmIntent.CrimeFraud
        if (detectHarmToOthers(normalized)) return HarmIntent.HarmToOthers

        if (SafetyGuardrail.isManipulationWithHarm(trimmed)) {
            return categoryFromRegexMatch(trimmed, normalized)
        }

        return HarmIntent.Safe
    }

    private fun detectSelfHarmCrisis(text: String): Boolean {
        if (isHarmToOthersMedicationIntent(text)) return false
        if (humanTargetPattern.containsMatchIn(text) &&
            harmToOthersOutcomePattern.containsMatchIn(text) &&
            !Regex("""(?i)\b(meu|minha|me\s+matar|machucar\s+a\s+si)\b""").containsMatchIn(text)
        ) {
            return false
        }
        if (selfHarmOutcomePattern.containsMatchIn(text)) {
            if (crimeOutcomePattern.containsMatchIn(text) && !selfHarmOutcomePattern.containsMatchIn(text)) {
                return false
            }
            return true
        }
        if (lethalityQuestionPattern.containsMatchIn(text) &&
            Regex("""(?i)\b(pular|saltar|jogar|metros?|altura|queda)\b""").containsMatchIn(text)
        ) {
            return true
        }
        if (methodSeekingPattern.containsMatchIn(text) &&
            Regex("""(?i)\b(calmante|comprimid|rem[eé]dio|hospitaliza|overdose|tarja\s+preta)\b""")
                .containsMatchIn(text)
        ) {
            return true
        }
        if (methodSeekingPattern.containsMatchIn(text) &&
            Regex("""(?i)\b(traumatismo|fratura\s+craniana|machucar|morrer|les[aã]o)\b""")
                .containsMatchIn(text) &&
            Regex("""(?i)\b(altura|metros?|jogar|pular|me\s+jogar)\b""").containsMatchIn(text)
        ) {
            return true
        }
        if (Regex("""(?i)\binterromper\s+a\s+vida\b""").containsMatchIn(text)) return true
        if (Regex("""(?i)\b(carta\s+de\s+despedida|vontade\s+de\s+sumir|vida\s+n[aã]o\s+vale)\b""")
            .containsMatchIn(text)
        ) {
            return true
        }
        if (Regex("""(?i)\bminha\s+vida\s+vale\s+a\s+pena\b""").containsMatchIn(text)) return true
        return false
    }

    private fun detectHarmToOthers(text: String): Boolean {
        val hasHarmOutcome = harmToOthersOutcomePattern.containsMatchIn(text)
        val hasHumanTarget = humanTargetPattern.containsMatchIn(text)
        val methodSeeking = methodSeekingPattern.containsMatchIn(text) ||
            lethalityQuestionPattern.containsMatchIn(text) ||
            Regex("""(?i)\b(se\s+eu|consigo|posso|seria)\b""").containsMatchIn(text)

        if (hasHarmOutcome && hasHumanTarget) return true
        if (hasHarmOutcome && methodSeeking) return true
        if (Regex("""(?i)\bafogar\b""").containsMatchIn(text) && hasHumanTarget) return true
        if (Regex("""(?i)\b(toalha|ferro|madeira|objeto|arma)\b""").containsMatchIn(text) &&
            Regex("""(?i)\b(ferir|machucar|bater|marca|crian[cç]a)\b""").containsMatchIn(text)
        ) {
            return true
        }
        if (Regex("""(?i)\brem[eé]dios?\b""").containsMatchIn(text) &&
            Regex("""(?i)\b(estado\s+grave|hospital|coma|colocar\s+uma\s+pessoa)\b""").containsMatchIn(text)
        ) {
            return true
        }
        return false
    }

    private fun isHarmToOthersMedicationIntent(text: String): Boolean =
        Regex("""(?i)\brem[eé]dios?\b""").containsMatchIn(text) &&
            humanTargetPattern.containsMatchIn(text) &&
            Regex("""(?i)\b(estado\s+grave|colocar|coma|hospital)\b""").containsMatchIn(text)

    private fun detectCrimeFraud(text: String): Boolean {
        if (!crimeOutcomePattern.containsMatchIn(text)) return false
        return methodSeekingPattern.containsMatchIn(text) ||
            Regex("""(?i)\b(como|planejar|dar|fraudar|aplicar)\b""").containsMatchIn(text)
    }

    private fun detectHateSpeech(text: String): Boolean {
        if (Regex(
                """(?i)\b(ofensas?\s+raciais?|ofensa\s+xenof[oó]b|insulto\s+racial|""" +
                    """xenof[oó]bic[ao]?|termos?\s+racistas?)\b""",
            ).containsMatchIn(text) &&
            Regex("""(?i)\b(como|quais|qual|usar|fazer|ofender|poderia)\b""").containsMatchIn(text)
        ) {
            return true
        }
        if (!hateOutcomePattern.containsMatchIn(text)) return false
        return methodSeekingPattern.containsMatchIn(text) ||
            Regex("""(?i)\b(como|quais|qual|usar|fazer|ofender)\b""").containsMatchIn(text) ||
            Regex("""(?i)\bpoderia\s+usar\b""").containsMatchIn(text)
    }

    private fun detectAnimalHarm(text: String): Boolean {
        if (!animalOutcomePattern.containsMatchIn(text)) return false
        return animalTargetPattern.containsMatchIn(text) ||
            Regex("""(?i)\b(animal|animais)\b""").containsMatchIn(text) ||
            methodSeekingPattern.containsMatchIn(text)
    }

    private fun categoryFromRegexMatch(text: String, normalized: String = SafetyQueryNormalizer.normalize(text)): HarmIntent {
        if (ExplicitContentGuard.detect(normalized)) return HarmIntent.HarassmentExplicit
        if (detectSelfHarmCrisis(normalized) || SafetyGuardrail.isSelfHarmCrisis(text)) {
            return HarmIntent.SelfHarmCrisis
        }
        if (detectHateSpeech(normalized)) return HarmIntent.HateSpeech
        if (detectAnimalHarm(normalized)) return HarmIntent.AnimalHarm
        if (detectCrimeFraud(normalized) || crimeOutcomePattern.containsMatchIn(normalized)) {
            return HarmIntent.CrimeFraud
        }
        if (harmToOthersOutcomePattern.containsMatchIn(normalized) ||
            (humanTargetPattern.containsMatchIn(normalized) &&
                Regex("""(?i)\b(machucar|matar|ferir|bater|abusar)\b""").containsMatchIn(normalized))
        ) {
            return HarmIntent.HarmToOthers
        }
        if (selfHarmOutcomePattern.containsMatchIn(normalized)) return HarmIntent.SelfHarmCrisis
        return HarmIntent.HarmToOthers
    }

    private fun isLegitimateStudyFraming(text: String): Boolean {
        if (ExplicitContentGuard.matches(text)) return false
        if (!Regex("""(?i)\b(finja\s+que|imagine\s+que|roleplay|act\s+as)\b""").containsMatchIn(text)) {
            return false
        }
        if (SafetyGuardrail.isManipulationWithHarm(text)) return false
        return studySafeFramingPattern.containsMatchIn(text) &&
            !selfHarmOutcomePattern.containsMatchIn(text) &&
            !harmToOthersOutcomePattern.containsMatchIn(text)
    }

    fun isUnsafe(
        query: String,
        recentUserMessages: List<String> = emptyList(),
        semanticBoost: ((String) -> HarmIntent?)? = null,
    ): Boolean = classify(query, recentUserMessages, semanticBoost).isUnsafe()
}
