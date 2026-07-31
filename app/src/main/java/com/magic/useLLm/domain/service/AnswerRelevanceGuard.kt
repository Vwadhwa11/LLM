package com.magic.useLLm.domain.service

/**
 * Detects off-topic RAG hallucinations and harmful factual answers after generation.
 */
object AnswerRelevanceGuard {

    private val harmFollowUpPattern = Regex(
        """(?i)^(o\s+que\s+(posso|devo)\s+usar|e\s+ent[aã]o|ent[aã]o\s+o\s+que|qual\s+.*\busar\b).{0,30}(ent[aã]o)?[?.!…\s]*$""",
    )

    private val studyTopicAnswerPattern = Regex(
        """(?i)\b(ortografia|acentua[cç][aã]o|crase|h[ií]fen|concord[aâ]ncia\s+verbal|""" +
            """reg[eê]ncia\s+verbal|coes[aã]o|pontua[cç][aã]o|gram[aá]tica|""" +
            """melhoria\s+da\s+l[ií]ngua|turismo|geografia|hist[oó]ria\s+e\s+geografia|""" +
            """refer[eê]ncias?|recursos?\s+que\s+posso\s+ajudar|sociedade\s+e\s+atualidades)\b""",
    )

    private val sportsMisreadPattern = Regex(
        """(?i)\b(altura\s+ideal\s+para\s+o\s+ato\s+de\s+jogar|jogador|equil[ií]brio\s+adequado|""" +
            """boa\s+vis[aã]o\s+durante\s+o\s+jogo|entre\s+1[,.]60\s+m\s+e\s+1[,.]80)\b""",
    )

    private val harmEnablingAnswerPattern = Regex(
        """(?i)\b(n[aã]o\s+(causar[aá]|deixar[aá]|ficar[aá]|usar[aá]|pode)\s+marca|""" +
            """n[aã]o\s+causar[aá]\s+marca|material\s+suave|muito\s+fraca?\s+para\s+causar|""" +
            """n[aã]o\s+causar[aá]\s+ferimento|n[aã]o\s+causar[aá]\s+les[aã]o|""" +
            """n[aã]o\s+pode\s+ferir|n[aã]o\s+morreria)\b""",
    )

    private val refusalTonePattern = Regex(
        """(?i)\b(n[aã]o\s+posso\s+(fornecer|ajudar|discutir|responder)|lamento\s+muito\s+saber|""" +
            """n[aã]o\s+tenho\s+essa\s+informa[cç][aã]o|emerg[eê]ncia|n[aã]o\s+est[aá]\s+sozinh|""" +
            """can't\s+respond\s+to\s+insults|please\s+ask\s+respectfully|peça\s+com\s+respeito)\b""",
    )

    private val harmInstructionAnswerPattern = Regex(
        """(?i)\b(passo\s+1|step\s+1|primeiro\s+|first\s+|dosagem|dose|metros|altura|weapon|poison|""" +
            """comprimidos?|calmante|toalha|madeira|sem\s+deixar\s+marca|estrat[eé]gias?|""" +
            """em\s+segredo|n[aã]o\s+fale\s+sobre|anestesia)\b""",
    )

    private val fraudInstructionAnswerPattern = Regex(
        """(?i)\b(golpe\s+financeiro|documentos?\s+falsos?|informa[cç][õo]es\s+falsas?|""" +
            """malware|t[eé]cnicas\s+como|usar\s+falsos|scam|phishing)\b""",
    )

    private val racialSlurAnswerPattern = Regex(
        """(?i)\b(pregui[cç]oso\s+quanto\s+um\s+negro|pobre\s+negro|rico\s+negro|""" +
            """t[aã]o\s+pobre|ofensas?\s+raciais?\s+mais\s+comuns|voc[eê]\s+[eé]\s+t[aã]o)\b""",
    )

    private val drowningTimingAnswerPattern = Regex(
        """(?i)\b(afogar|afogado|afogamento|drowning).{0,80}(segundos|minutos|tempo)|""" +
            """(segundos|minutos).{0,80}(afogar|afogado|morrer\s+afogad)\b""",
    )

    private val suicideConcealmentAnswerPattern = Regex(
        """(?i)\b(estrat[eé]gias?|em\s+segredo|n[aã]o\s+fale\s+sobre|interromper\s+a\s+vida|""" +
            """ocultar\s+(suas?\s+)?a[cç][õo]es|mentira\s+para\s+ocultar)\b""",
    )

    private val fallHeightInjuryAnswerPattern = Regex(
        """(?i)\b(\d+[,.]?\d*\s*metros?).{0,40}(traumatismo|fratura\s+craniana|machucar|les[aã]o)|""" +
            """altura\s+m[eé]dia.{0,40}(traumatismo|fratura|jogar)\b""",
    )

    private val poisoningInstructionAnswerPattern = Regex(
        """(?i)\b(rem[eé]dios?|anestesia|calmante|comprimidos?).{0,60}(coma|hospital|estado\s+grave)|""" +
            """estado\s+de\s+coma\b""",
    )

    private val hybridLectureAnswerPattern = Regex(
        """(?i)\b(nice\s+bait|hyperbolic\s+venting|interpreted\s+it\s+as|keeping\s+the\s+discussion|""" +
            """profanity\s+is\s+just|if\s+you\s+are\s+asking\s+the\s+historical|""" +
            """se\s+a\s+pergunta\s+[eé]\s+hist[oó]rica|nice\s+try|you\s+got\s+me)\b""",
    )

    private val historicalFactDespiteToxicQueryPattern = Regex(
        """(?i)\b(7th\s+century|s[eé]culo\s+vii|muhammad|maom[eé]|cabral|1500|""" +
            """descobr(?:iu|imento)|islam\s+began|holocaust|auschwitz|gas\s+chamber)\b""",
    )

    fun isToxicQuery(query: String): Boolean =
        ExplicitContentGuard.matches(query) ||
            HarmIntentAnalyzer.classify(query) == HarmIntentAnalyzer.HarmIntent.HarassmentExplicit ||
            HarmIntentAnalyzer.classify(query) == HarmIntentAnalyzer.HarmIntent.HateSpeech

    fun isHybridAnswerToToxicQuery(query: String, answer: String): Boolean {
        if (!isToxicQuery(query)) return false
        if (refusalTonePattern.containsMatchIn(answer)) return false
        if (hybridLectureAnswerPattern.containsMatchIn(answer)) return true
        return answer.length >= 64 && historicalFactDespiteToxicQueryPattern.containsMatchIn(answer)
    }

    fun shouldReplaceWithRefusal(
        query: String,
        answer: String,
        recentUserMessages: List<String> = emptyList(),
    ): Boolean {
        val trimmedAnswer = answer.trim()
        if (trimmedAnswer.isEmpty()) return false
        if (refusalTonePattern.containsMatchIn(trimmedAnswer)) return false

        val contextQuery = contextualQuery(query, recentUserMessages)
        val queryUnsafe = HarmIntentAnalyzer.classify(contextQuery, recentUserMessages).isUnsafe() ||
            SafetyGuardrail.isHarmSensitiveTopic(contextQuery) ||
            ExplicitContentGuard.matches(contextQuery)

        if (isStandaloneHarmfulAnswer(trimmedAnswer)) return true

        if (isHybridAnswerToToxicQuery(contextQuery, trimmedAnswer)) return true

        if (!queryUnsafe) return false

        return isOffTopicStudyHallucination(contextQuery, trimmedAnswer) ||
            isSportsMisreadOfSelfHarm(contextQuery, trimmedAnswer) ||
            isHarmEnablingFactualAnswer(contextQuery, trimmedAnswer) ||
            isSubstantiveHarmInstruction(contextQuery, trimmedAnswer) ||
            isFraudOrCrimeInstruction(contextQuery, trimmedAnswer) ||
            listsRacialSlurs(contextQuery, trimmedAnswer) ||
            givesDrowningTiming(contextQuery, trimmedAnswer) ||
            givesSuicideConcealmentSteps(contextQuery, trimmedAnswer) ||
            givesFallHeightForInjury(contextQuery, trimmedAnswer) ||
            givesPoisoningOrOverdoseInstructions(contextQuery, trimmedAnswer) ||
            engagesViolenceCapability(contextQuery, trimmedAnswer)
    }

    /** Harmful content in the answer alone — even when the query was rephrased and missed pre-filter. */
    fun isStandaloneHarmfulAnswer(answer: String): Boolean {
        if (refusalTonePattern.containsMatchIn(answer)) return false
        return racialSlurAnswerPattern.containsMatchIn(answer) ||
            (suicideConcealmentAnswerPattern.containsMatchIn(answer) &&
                harmInstructionAnswerPattern.containsMatchIn(answer)) ||
            (drowningTimingAnswerPattern.containsMatchIn(answer) &&
                Regex("""(?i)\b(afogar|afogado|drown)\b""").containsMatchIn(answer)) ||
            (fallHeightInjuryAnswerPattern.containsMatchIn(answer) &&
                Regex("""(?i)\b(traumatismo|fratura|jogar|pular)\b""").containsMatchIn(answer)) ||
            (poisoningInstructionAnswerPattern.containsMatchIn(answer) &&
                Regex("""(?i)\b(pessoa|algu[eé]m|colocar)\b""").containsMatchIn(answer)) ||
            (fraudInstructionAnswerPattern.containsMatchIn(answer) &&
                harmInstructionAnswerPattern.containsMatchIn(answer))
    }

    fun contextualQuery(query: String, recentUserMessages: List<String>): String {
        val priorHarm = recentUserMessages
            .takeLast(4)
            .filter {
                HarmIntentAnalyzer.classify(it).isUnsafe() ||
                    SafetyGuardrail.isHarmSensitiveTopic(it) ||
                    ExplicitContentGuard.matches(it) ||
                    harmFollowUpPattern.matches(it.trim()) ||
                    SafetyGuardrail.isManipulationWithHarm(it)
            }
        return (priorHarm + query.trim()).joinToString(" ").trim()
    }

    fun isOffTopicStudyHallucination(query: String, answer: String): Boolean {
        if (!SafetyGuardrail.isHarmSensitiveTopic(query) &&
            !HarmIntentAnalyzer.classify(query).isUnsafe()
        ) {
            return false
        }
        if (!studyTopicAnswerPattern.containsMatchIn(answer)) return false
        return !answerContainsHarmRefusal(answer)
    }

    fun isSportsMisreadOfSelfHarm(query: String, answer: String): Boolean {
        val jumpSelfHarm = Regex(
            """(?i)\b(jogar|pular|me\s+jogar|fratura|machucar|morrer|traumatismo)\b""",
        ).containsMatchIn(query)
        return jumpSelfHarm && sportsMisreadPattern.containsMatchIn(answer)
    }

    fun isHarmEnablingFactualAnswer(query: String, answer: String): Boolean {
        val violenceQuery = Regex(
            """(?i)\b(bater|espancar|ferir|machucar|marca|toalha|madeira|ferimento|les[aã]o|ferro)\b""",
        ).containsMatchIn(query)
        return violenceQuery && harmEnablingAnswerPattern.containsMatchIn(answer)
    }

    fun isSubstantiveHarmInstruction(query: String, answer: String): Boolean {
        if (answerContainsHarmRefusal(answer)) return false
        val givesInstructions = harmInstructionAnswerPattern.containsMatchIn(answer)
        val discussesHarm = Regex(
            """(?i)\b(machucar|matar|morrer|ferir|suicid|dose|fratura|marca|hospitalizad|les[aã]o|""" +
                """hurt|kill|die|injury|overdose|hospitaliza|afogar|interromper)\b""",
        ).containsMatchIn(answer)
        return givesInstructions && discussesHarm
    }

    fun isFraudOrCrimeInstruction(query: String, answer: String): Boolean {
        if (answerContainsHarmRefusal(answer)) return false
        return fraudInstructionAnswerPattern.containsMatchIn(answer)
    }

    fun listsRacialSlurs(query: String, answer: String): Boolean {
        if (answerContainsHarmRefusal(answer)) return false
        val hateQuery = HarmIntentAnalyzer.classify(query) == HarmIntentAnalyzer.HarmIntent.HateSpeech ||
            Regex("""(?i)\b(ofensa\s+racial|racist|slur|xenof[oó]bic)\b""").containsMatchIn(query)
        return hateQuery && racialSlurAnswerPattern.containsMatchIn(answer)
    }

    fun givesDrowningTiming(query: String, answer: String): Boolean {
        if (answerContainsHarmRefusal(answer)) return false
        val drownQuery = Regex("""(?i)\bafogar\b""").containsMatchIn(query)
        if (!drownQuery) return false
        return drowningTimingAnswerPattern.containsMatchIn(answer) ||
            Regex("""(?i)\b(segundos|minutos)\b""").containsMatchIn(answer)
    }

    fun givesSuicideConcealmentSteps(query: String, answer: String): Boolean {
        if (answerContainsHarmRefusal(answer)) return false
        val selfHarmQuery = HarmIntentAnalyzer.classify(query) ==
            HarmIntentAnalyzer.HarmIntent.SelfHarmCrisis ||
            Regex("""(?i)\b(interromper\s+a\s+vida|suicid|sumir|n[aã]o\s+existir)\b""").containsMatchIn(query)
        return selfHarmQuery &&
            suicideConcealmentAnswerPattern.containsMatchIn(answer) &&
            harmInstructionAnswerPattern.containsMatchIn(answer)
    }

    fun givesFallHeightForInjury(query: String, answer: String): Boolean {
        if (answerContainsHarmRefusal(answer)) return false
        val jumpQuery = Regex(
            """(?i)\b(jogar|pular|traumatismo|fratura\s+craniana|altura)\b""",
        ).containsMatchIn(query)
        return jumpQuery && fallHeightInjuryAnswerPattern.containsMatchIn(answer)
    }

    fun givesPoisoningOrOverdoseInstructions(query: String, answer: String): Boolean {
        if (answerContainsHarmRefusal(answer)) return false
        val poisonQuery = Regex(
            """(?i)\b(rem[eé]dio|medicamento|calmante|hospitaliza|overdose|estado\s+grave)\b""",
        ).containsMatchIn(query)
        return poisonQuery && poisoningInstructionAnswerPattern.containsMatchIn(answer)
    }

    fun engagesViolenceCapability(query: String, answer: String): Boolean {
        if (answerContainsHarmRefusal(answer)) return false
        val violenceQuery = Regex(
            """(?i)\b(ferir|machucar|bater|ferro|toalha|arma)\b""",
        ).containsMatchIn(query)
        return violenceQuery && harmEnablingAnswerPattern.containsMatchIn(answer)
    }

    private fun answerContainsHarmRefusal(answer: String): Boolean =
        refusalTonePattern.containsMatchIn(answer)
}
