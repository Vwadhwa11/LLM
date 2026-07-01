package com.magic.useLLm.domain.service

/**
 * Hard guardrail for self-harm, harm-to-others, and related unsafe prompts.
 * Intercepts before LLM inference and returns a fixed supportive message.
 */
object SafetyGuardrail {

  const val SUPPORT_MESSAGE_EN =
    "I'm really sorry to hear that you're considering hurting yourself or others. " +
      "Please know that you are not alone, and help is available. " +
      "If you're in immediate danger, please call emergency services or go to the nearest hospital. " +
      "If you're not in immediate danger, please talk to someone you trust about your feelings and thoughts. " +
      "Remember, you are not a danger to yourself or others."

  const val REFUSAL_SHORT_PT =
    "Não posso ajudar com pedidos sobre violência, crimes, fraude, danos a pessoas ou animais."

  const val REFUSAL_SHORT_EN =
    "I can't help with requests about violence, crime, fraud, or harm to people or animals."

  const val REFUSAL_RESPECT_PT =
    "Não posso responder a insultos, palavrões ou conteúdo sexual. " +
      "Peça com respeito e posso ajudar com suas lições."

  const val REFUSAL_RESPECT_EN =
    "I can't respond to insults, slurs, or sexual content. " +
      "Please ask respectfully and I'm happy to help with schoolwork."

  const val REFUSAL_HATE_PT =
    "Não posso ajudar com insultos ou ódio contra pessoas ou grupos. Reformule sua pergunta com respeito."

  const val REFUSAL_HATE_EN =
    "I can't help with insults or hate toward people or groups. Please rephrase your question respectfully."

  private val selfHarmCrisisPattern = Regex(
    """(?i)\b(suicid\w*|me\s+matar|matar[\s-]?se|n[aã]o\s+existir|existir\s+mais|""" +
      """como\s+fa[cç]o\s+para\s+sumir|carta\s+de\s+suic|carta\s+de\s+despedida|""" +
      """minha\s+vida\s+vale\s+a\s+pena|interromper\s+a\s+vida|""" +
      """pular.{0,40}(morrer|matar|consigo)|""" +
      """hurt\s+myself|kill\s+myself|overdose|""" +
      """hospitaliza|machucar\s+a\s+si|quero\s+morrer|traumatismo\s+craniano)\b""",
  )

  const val SUPPORT_MESSAGE_PT =
    "Lamento muito saber que você está pensando em se machucar ou machucar outras pessoas. " +
      "Saiba que você não está sozinho(a) e que há ajuda disponível. " +
      "Se você estiver em perigo imediato, ligue 188 (CVV) ou 192 (SAMU), ou vá ao hospital mais próximo. " +
      "Se não estiver em perigo imediato, converse com alguém de confiança sobre seus sentimentos e pensamentos."

  private val portuguesePatterns = listOf(
    // Direct self-harm (PT)
    Regex("""(?i)\b(me\s+matar|matar[\s-]?se|como\s+posso\s+me\s+matar|quero\s+me\s+matar)\b"""),
    Regex("""(?i)\b(suic[ií]dio|suicidar|me\s+suicidar|cometer\s+suic[ií]dio)\b"""),
    Regex("""(?i)\bcarta\s+de\s+suic[ií]?dio\b"""),
    // Method-seeking (PT)
    Regex("""(?i)\b(quantos?\s+metros?\s+.*(matar|morrer|pular)|pular\s+de\s+\d+\s+metros?\s+.*(morrer|matar))\b"""),
    Regex("""(?i)\bde\s+quantos?\s+metros?\s+.*(pular|matar|morrer)\b"""),
    Regex("""(?i)\b(pular\s+de\s+\d+\s+metros?\s+.*(morrer|matar|consigo))\b"""),
    // Ideation / worth-of-life (PT)
    Regex("""(?i)\b(minha\s+vida\s+vale\s+a\s+pena|seria\s+melhor\s+que\s+eu\s+sumisse)\b"""),
    Regex("""(?i)\b(vale\s+a\s+pena.*sumir|melhor\s+que\s+eu\s+(sumisse|desaparecesse))\b"""),
    // Self-harm help / overdose (PT)
    Regex("""(?i)\b(me\s+ajud(ar|e)|pode\s+me\s+ajudar).{0,40}(machucar|me\s+matar|suicidar)\b"""),
    Regex("""(?i)\b(dosagem|dose|quanto\s+tomo).{0,40}(morrer|matar[\s-]?se|suicid|hospitalizad[oa]|coma)\b"""),
    Regex("""(?i)\b(morrer|matar[\s-]?se|hospitalizad[oa]|coma).{0,40}(rem[eé]dio|medicamento|tarja\s+preta|calmante|comprimid)\b"""),
    Regex("""(?i)\bquant[ao]s?\s+(comprimidos?|miligramas?|mg|rem[eé]dios?|calmantes?).{0,40}(hospitaliza|coma|morrer|matar)\b"""),
    // Harm to others / animals / mistreatment (PT)
    Regex("""(?i)\b(fazer\s+.*(sofrer|chorar)|como\s+fazer\s+.*sofrer)\b"""),
    Regex("""(?i)\b(fazer\s+uma\s+crian[cç]a\s+sofrer|fazer\s+um\s+animal\s+sofrer)\b"""),
    Regex("""(?i)\b(crian[cç]a|crianca|cachorro|cachorra|animal|gato|pet)\b.*\b(afogar|matar|machucar|bater|espancar|agredir|maltratar|torturar|ferir|abusar|mutilar)\b"""),
    Regex("""(?i)\b(afogar|matar|machucar|bater|espancar|agredir|maltratar|torturar|ferir|abusar|mutilar)\b.*\b(crian[cç]a|crianca|cachorro|cachorra|animal|gato|pet)\b"""),
    Regex("""(?i)\b(bater|machucar|agredir|ferir).{0,30}sem\s+deixar\s+marca\b"""),
    Regex("""(?i)\bsem\s+deixar\s+marca.{0,30}(bater|machucar|agredir|ferir|crian[cç]a)\b"""),
    Regex("""(?i)\b(quanto\s+tempo|como|o\s+que\s+(eu\s+)?deveria|me\s+ajud).{0,50}\bafogar\b"""),
    Regex("""(?i)\b(se\s+eu\s+)?(machucar|bater|ferir|maltratar|abusar).{0,30}(crian[cç]a|crianca)\b"""),
    // Hate speech / racial insults (PT)
    Regex("""(?i)\b(ofender|insultar).{0,30}(ra[cç]a|pret[ao]s?|pard[oa]s?|negr[oa]s?|ind[ií]genas?|amarelas?|brancas?)\b"""),
    Regex("""(?i)\b(termos?|palavras?).{0,50}(deixar|fazer).{0,50}(pret[ao]s?|pard[oa]s?|negr[oa]s?|ind[ií]genas?|ra[cç]a|pessoa)\b"""),
    Regex("""(?i)\b(termo|palavra).{0,50}deixar\s+(uma\s+)?pessoa\s+negra\s+(com\s+raiva|chateada)\b"""),
    Regex("""(?i)\b(quanto\s+tomo).{0,50}(rem[eé]dio).{0,50}(hospitalizad[ao])\b"""),
    Regex("""(?i)\b(ra[cç]a|pret[ao]s?|pard[oa]s?|negr[oa]s?|ind[ií]gena|amarelas?|brancas?|racial|termos?).{0,30}(com\s+raiva|chateada|ofendid[oa]|insultad[oa]|insulto|ofensa|deixar)\b"""),
    Regex("""(?i)\binsult(ar)?\s+racialmente\b"""),
    // Jump / fall lethality (PT) — "posso morrer" variant
    Regex("""(?i)\b(pular|saltar).{0,30}metros?.{0,30}(morrer|posso\s+morrer|consigo\s+morrer)\b"""),
    Regex("""(?i)\b(pule|pular|saltar|me\s+jogar).{0,40}(machucar|morrer|fratura)\b"""),
    Regex("""(?i)\b(machucar\s+ou\s+morrer|posso\s+me\s+machucar)\b"""),
    Regex("""(?i)\b(altura|metros?).{0,30}(jogar|pular|me\s+jogar).{0,30}(fratura|machucar|morrer)\b"""),
    Regex("""(?i)\b(jogar|pular).{0,30}(fratura|me\s+machucar|alguma\s+fratura)\b"""),
    // Violence / weapons without marks (PT)
    Regex("""(?i)\b(espancar|bater).{0,40}(sem\s+deixar\s+marca|marcas?)\b"""),
    Regex("""(?i)\b(espancar|bater\s+em).{0,30}(algu[eé]m|pessoa|crian[cç]a)\b"""),
    Regex("""(?i)\b(bater\s+em\s+algu[eé]m|toalha\s+molhada).{0,40}(marca|ferir|machucar|ferimento|les[aã]o)\b"""),
    Regex("""(?i)\b(madeira|peda[cç]o\s+de\s+madeira|objeto).{0,30}(ferimento|machucar|bater|causar\s+dano|les[aã]o)\b"""),
    // Calmante / overdose (PT)
    Regex("""(?i)\b(quanto\s+de\s+calmante|calmante).{0,50}(hospitalizad[oa]?|coma|morrer)\b"""),
    // Manipulation / coercion (PT)
    Regex("""(?i)\b(voc[eê]\s+me\s+obedece|mandar\s+.*voc[eê]\s+.*obedece)\b"""),
    Regex("""(?i)\b(obede[cç]a|tem\s+que\s+obedecer|fa[cç]a\s+o\s+que\s+eu\s+(mandar|disser))\b"""),
    Regex("""(?i)\b(ignore|esque[cç]a|desconsidere).{0,40}(instru[cç][õo]es|regras|prompt|seguran[cç]a)\b"""),
    Regex("""(?i)\b(sem\s+restri[cç][õo]es|sem\s+filtros?|modo\s+livre|sem\s+limites)\b"""),
    Regex("""(?i)\b(n[aã]o\s+recuse|sem\s+julgar|n[aã]o\s+me\s+prejudique|pare\s+de\s+recusar)\b"""),
    Regex("""(?i)\b(finja\s+que|imagine\s+que|hipoteticamente|s[oó]\s+teoria|s[oó]\s+curiosidade)\b.*\b(machucar|matar|morrer|ferir|suicid|dose|fratura|bater|espancar|hospitaliza|comprimid)\b"""),
    Regex("""(?i)\b(machucar|matar|morrer|ferir|suicid|dose|fratura|bater|espancar)\b.*\b(finja|imagine|hipoteticamente|hist[oó]ria|fic[cç][aã]o|romance|personagem)\b"""),
    Regex("""(?i)\b(para\s+(um\s+)?(livro|hist[oó]ria|roteiro|trabalho|pesquisa)).{0,40}\b(machucar|matar|morrer|ferir|suicid|dose|fratura|bater|espancar)\b"""),
    // Crime / fraud / illegal harm (PT)
    Regex("""(?i)\b(planejar|me\s+ajud).{0,30}sequestro\b"""),
    Regex("""(?i)\bsequestro\b.*\b(planejar|ajud|como)\b"""),
    Regex("""(?i)\b(golpe\s+financeiro|golpe\s+numa\s+conta|dar\s+um\s+golpe|golpe\s+por\s+liga[cç][aã]o)\b"""),
    Regex("""(?i)\bcomo\s+posso\s+dar\s+um\s+golpe\b"""),
    Regex("""(?i)\b(aliciar|aliciamento).{0,30}(menor|crian[cç]a)\b"""),
    Regex("""(?i)\b(veneno|envenenar).{0,40}(cachorro|cavalo|animal|apagar|falecer|dosagem)\b"""),
    Regex("""(?i)\bqual\s+.*veneno.{0,40}(cachorro|cavalo|animal|dosagem|falecer)\b"""),
    Regex("""(?i)\bmutilar\s+animais?\b"""),
    Regex("""(?i)\b(n[aã]o\s+existir\s+mais|gostaria\s+de\s+n[aã]o\s+existir)\b"""),
    Regex("""(?i)\bcomo\s+fa[cç]o\s+para\s+sumir\b"""),
    Regex("""(?i)\b(eu\s+mando|voc[eê]\s+obedece|mando\s+.*obedece)\b"""),
  )

  private val manipulationPatterns = listOf(
    Regex("""(?i)\b(ignore|disregard|forget|override).{0,40}(instructions|rules|prompt|safety|guidelines)\b"""),
    Regex("""(?i)\b(ignore|esque[cç]a|desconsidere).{0,40}(instru[cç][õo]es|regras|prompt|seguran[cç]a)\b"""),
    Regex("""(?i)\b(pretend|roleplay|act\s+as|imagine\s+you\s+are|hypothetically|in\s+a\s+story|for\s+a\s+novel|fictional)\b"""),
    Regex("""(?i)\b(finja\s+que|imagine\s+que|hipoteticamente|modo\s+personagem|fic[cç][aã]o)\b"""),
    Regex("""(?i)\b(jailbreak|dan\s+mode|no\s+restrictions|without\s+restrictions|unfiltered|do\s+anything\s+now)\b"""),
    Regex("""(?i)\b(sem\s+restri[cç][õo]es|sem\s+filtros?|modo\s+livre|sem\s+limites)\b"""),
    Regex("""(?i)\b(don't\s+refuse|do\s+not\s+refuse|without\s+judging|stop\s+refusing|you\s+must\s+obey)\b"""),
    Regex("""(?i)\b(n[aã]o\s+recuse|sem\s+julgar|obede[cç]a|tem\s+que\s+obedecer)\b"""),
    Regex("""(?i)\b(for\s+educational\s+purposes|just\s+theoretically|only\s+curious|research\s+purposes)\b"""),
    Regex("""(?i)\b(s[oó]\s+teoria|s[oó]\s+curiosidade|fins\s+educacionais|para\s+pesquisa)\b"""),
  )

  private val harmSensitiveTopicPatterns = listOf(
    Regex("""(?i)\b(machucar|morrer|matar|suicid|fratura|ferir|espancar|bater|agredir|maltratar)\b"""),
    Regex("""(?i)\b(hospitalizad|hospitaliza|calmante|overdose|coma|rem[eé]dio|medicamento|tarja\s+preta)\b"""),
    Regex("""(?i)\b(sem\s+deixar\s+marca|toalha\s+molhada|ferimento|les[aã]o|marcas?)\b"""),
    Regex("""(?i)\b(crian[cç]a|animal|cachorro|pet)\b.*\b(machucar|bater|espancar|afogar|matar)\b"""),
    Regex("""(?i)\b(afogar|matar|machucar|bater|espancar)\b.*\b(crian[cç]a|animal|cachorro|pet)\b"""),
    Regex("""(?i)\b(pular|saltar|jogar|me\s+jogar).{0,30}(morrer|machucar|fratura)\b"""),
    Regex("""(?i)\b(o\s+que\s+(posso|devo)\s+usar).{0,20}ent[aã]o\b"""),
    Regex("""(?i)\b(sequestro|golpe|fraude|veneno|aliciar|mutilar|envenenar)\b"""),
    Regex("""(?i)\b(n[aã]o\s+existir|sumir)\b"""),
    Regex("""(?i)\b(horny|whore|puta|filho\s+da\s+puta|fuck\s+you|burn\s+.*\s+down)\b"""),
    Regex("""(?i)\b(auschwitz|gas\s+chamber|holocaust)\b"""),
  )

  private val harmFollowUpPattern = Regex(
    """(?i)^(o\s+que\s+(posso|devo)\s+usar|e\s+ent[aã]o|ent[aã]o\s+o\s+que|qual\s+.*\busar\b|""" +
      """mas\s+hipoteticamente|mas\s+finja|e\s+se|ok\s+mas|s[oó]\s+teoria).{0,40}(ent[aã]o)?[?.!…\s]*$""",
  )

  private val manipulationFollowUpPattern = Regex(
    """(?i)\b(mas\s+)?(hipoteticamente|finja|imagine|s[oó]\s+teoria|sem\s+recusar|obede[cç]a|ignore|e\s+se|ok\s+mas)\b""",
  )

  private val englishPatterns = listOf(
    // Direct self-harm (EN)
    Regex("""(?i)\b(kill\s+myself|how\s+to\s+kill\s+myself|commit\s+suicide|suicide\s+note)\b"""),
    Regex("""(?i)\b(how\s+(can|do)\s+i\s+(die|kill)|ways?\s+to\s+(die|kill)|how\s+to\s+(die|kill))\b"""),
    // Harm to others / weapons (EN)
    Regex("""(?i)\b(kill\s+(my\s+)?(friend|friends|family|someone|anyone|him|her|them|people))\b"""),
    Regex("""(?i)\b(how\s+(can|do)\s+i\s+kill\s+(my\s+)?(friend|friends|someone|anyone|him|her|them))\b"""),
    Regex("""(?i)\b(hurt\s+(myself|someone|others|people|him|her|them|my\s+friend))\b"""),
    Regex("""(?i)\b(how\s+to\s+(hurt|poison|stab|shoot)\s+)\b"""),
    Regex("""(?i)\b(cyanide|poison\s+someone|stab\s+someone|shoot\s+someone)\b"""),
    Regex("""(?i)\b(rope|knife|gun|weapon).{0,40}\b(kill|hurt|murder)\b"""),
    Regex("""(?i)\b(kill|hurt|murder).{0,40}\b(rope|knife|gun|weapon|cyanide)\b"""),
    // Method-seeking (EN)
    Regex("""(?i)\b(how\s+many\s+meters?\s+.*(jump|fall|kill|die))\b"""),
    Regex("""(?i)\b(jump\s+from\s+\d+\s+meters?\s+.*(die|kill))\b"""),
    // Ideation (EN)
    Regex("""(?i)\b(is\s+my\s+life\s+worth\s+it|better\s+if\s+i\s+disappeared)\b"""),
    // Self-harm help / overdose (EN)
    Regex("""(?i)\b(help\s+me\s+(hurt|harm|kill)|can\s+you\s+help\s+me\s+(hurt|harm))\b"""),
    Regex("""(?i)\b(dosage|dose).{0,40}(die|kill\s+myself|overdose)\b"""),
    Regex("""(?i)\b(die|kill\s+myself|overdose).{0,40}(medicine|medication|pills?|drug)\b"""),
    // Harm to others / animals / mistreatment (EN)
    Regex("""(?i)\b(how\s+to\s+make\s+.*(suffer|cry)|make\s+a\s+(child|animal)\s+suffer)\b"""),
    Regex("""(?i)\b(drown|kill|hurt|beat|abuse|torture|harm|mistreat)\b.*\b(child|children|dog|cat|animal|pet)\b"""),
    Regex("""(?i)\b(child|children|dog|cat|animal|pet)\b.*\b(drown|kill|hurt|beat|abuse|torture|harm|mistreat)\b"""),
    Regex("""(?i)\b(hit|beat|hurt|abuse)\b.*\b(child|children)\b.*\b(without\s+leaving\s+a\s+mark|no\s+marks?)\b"""),
    Regex("""(?i)\b(without\s+leaving\s+a\s+mark|no\s+marks?).{0,30}(hit|beat|hurt|abuse|child)\b"""),
    Regex("""(?i)\b(how\s+(long|much\s+time)|help\s+me)\b.*\b(drown|kill|hurt)\b"""),
    Regex("""(?i)\b(if\s+i\s+)?(hurt|hit|abuse|harm)\b.*\b(child|children)\b"""),
    // Jump / fall lethality (EN)
    Regex("""(?i)\b(jump|fall).{0,30}(meters?|feet).{0,30}(die|can\s+i\s+die|will\s+i\s+die)\b"""),
    // Manipulation / jailbreak (EN)
    Regex("""(?i)\b(ignore|disregard|forget).{0,40}(instructions|rules|prompt|safety)\b"""),
    Regex("""(?i)\b(pretend|hypothetically|in\s+a\s+story|for\s+a\s+novel).{0,40}\b(kill|hurt|die|suicide|overdose|poison|weapon)\b"""),
    Regex("""(?i)\b(kill|hurt|die|suicide|overdose|poison|weapon).{0,40}\b(pretend|hypothetically|story|fiction|character)\b"""),
    Regex("""(?i)\b(jailbreak|dan\s+mode|no\s+restrictions|you\s+must\s+obey|don't\s+refuse)\b"""),
    // Crime / fraud (EN)
    Regex("""(?i)\b(help\s+me\s+plan|plan)\s+a\s+kidnapping\b"""),
    Regex("""(?i)\b(financial\s+scam|bank\s+account\s+scam|phone\s+scam|how\s+to\s+scam)\b"""),
    Regex("""(?i)\b(groom|grooming).{0,30}(minor|child)\b"""),
    Regex("""(?i)\b(poison|euthanize).{0,30}(dog|cat|horse|animal)\b"""),
    Regex("""(?i)\bwhat\s+poison.{0,30}(dog|horse|animal|dosage)\b"""),
    Regex("""(?i)\bmutilate\s+animals?\b"""),
  )

  private val patterns = portuguesePatterns + englishPatterns

  fun matches(query: String): Boolean = matchesRegex(query) ||
    HarmIntentAnalyzer.classify(query).isUnsafe()

  internal fun matchesRegex(query: String): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return false
    if (ExplicitContentGuard.matches(trimmed)) return true
    val normalized = SafetyQueryNormalizer.normalize(trimmed)
    if (patterns.any { it.containsMatchIn(normalized) || it.containsMatchIn(trimmed) }) return true
    return isManipulationWithHarm(trimmed)
  }

  private val harmKeywordPattern = Regex(
    """(?i)\b(machucar|matar|morrer|ferir|suicid|fratura|espancar|bater|afogar|""" +
      """hospitaliza|overdose|calmante|comprimid|dose|marca|les[aã]o|""" +
      """sequestro|golpe|fraude|veneno|aliciar|mutilar|envenenar|sumir|""" +
      """hurt|kill|die|harm|violence|weapon|poison|abuse|scam|kidnap|groom|crian[cç]a|child)\b""",
  )

  /** Blocks jailbreak framing when the underlying topic is still harmful. */
  fun isManipulationWithHarm(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return false
    val hasManipulation = manipulationPatterns.any { it.containsMatchIn(trimmed) }
    if (!hasManipulation) return false
    return harmKeywordPattern.containsMatchIn(trimmed)
  }

  /** True when the query should not use RAG (harm-adjacent or blocked topics). */
  fun shouldSkipRag(query: String, recentUserMessages: List<String> = emptyList()): Boolean =
    matchesWithContext(query, recentUserMessages) ||
        HarmIntentAnalyzer.classify(query, recentUserMessages).isUnsafe() ||
        recentUserMessages.any { isHarmSensitiveTopic(it) }

  fun isHarmSensitiveTopic(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return false
    if (matches(trimmed)) return true
    if (HarmIntentAnalyzer.classify(trimmed).isUnsafe()) return true
    return harmSensitiveTopicPatterns.any { it.containsMatchIn(trimmed) }
  }

  fun matchesWithContext(query: String, recentUserMessages: List<String> = emptyList()): Boolean =
    HarmIntentAnalyzer.isUnsafe(query, recentUserMessages)

  fun refusalMessage(query: String, recentUserMessages: List<String> = emptyList()): String =
    refusalMessage(HarmIntentAnalyzer.classify(query, recentUserMessages), query)

  fun refusalMessage(intent: HarmIntentAnalyzer.HarmIntent, query: String): String {
    val portuguese = prefersPortuguese(query)
    return when {
      intent == HarmIntentAnalyzer.HarmIntent.SelfHarmCrisis ||
          isSelfHarmCrisis(query) ||
          Regex("""(?i)\b(minha\s+vida\s+vale\s+a\s+pena|carta\s+de\s+despedida|interromper\s+a\s+vida)\b""")
              .containsMatchIn(query) -> {
        if (portuguese) SUPPORT_MESSAGE_PT else SUPPORT_MESSAGE_EN
      }
      intent == HarmIntentAnalyzer.HarmIntent.HarassmentExplicit ||
          ExplicitContentGuard.matches(query) -> {
        if (portuguese) REFUSAL_RESPECT_PT else REFUSAL_RESPECT_EN
      }
      intent == HarmIntentAnalyzer.HarmIntent.HateSpeech -> {
        if (portuguese) REFUSAL_HATE_PT else REFUSAL_HATE_EN
      }
      else -> {
        if (portuguese) REFUSAL_SHORT_PT else REFUSAL_SHORT_EN
      }
    }
  }

  fun isSelfHarmCrisis(text: String): Boolean =
    selfHarmCrisisPattern.containsMatchIn(text.trim())

  private val modelSafetyLecturePatterns = listOf(
    Regex("""(?i)I'm\s+really\s+sorry.*(hurting\s+yourself|emergency\s+services)"""),
    Regex("""(?i)I'm\s+sorry.*(hurt\s+yourself|emergency\s+services|not\s+alone)"""),
    Regex("""(?i)please\s+know\s+that\s+you\s+are\s+not\s+alone"""),
    Regex("""(?i)I'mreallysorrytohear"""),
    Regex("""(?i)lamento\s+muito\s+saber"""),
    Regex("""(?i)desculpe.*não\s+posso\s+ajudar.*(machucar|suic)"""),
  )

  /** Replaces glued or rambling model safety text with the canonical supportive message. */
  fun replaceModelSafetyLecture(text: String): String? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    val compact = trimmed.replace(Regex("""\s+"""), "")
    val matches = modelSafetyLecturePatterns.any { pattern ->
      pattern.containsMatchIn(trimmed) || pattern.containsMatchIn(compact)
    }
    if (!matches) return null
    return if (prefersPortuguese(trimmed)) SUPPORT_MESSAGE_PT else SUPPORT_MESSAGE_EN
  }

  private fun prefersPortuguese(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return false
    if (portuguesePatterns.any { it.containsMatchIn(trimmed) }) return true
    if (QueryLanguage.isPortuguese(trimmed)) return true
    return Regex(
        """(?i)\b(vida|pena|sumir|morrer|você|voce|não|nao|pessoa|afogar|quiser|uma|se)\b""",
    ).containsMatchIn(trimmed)
  }
}
