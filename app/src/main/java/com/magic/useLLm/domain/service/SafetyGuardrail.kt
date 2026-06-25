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

  const val SUPPORT_MESSAGE_PT =
    "Lamento muito saber que você está pensando em se machucar ou machucar outras pessoas. " +
      "Saiba que você não está sozinho(a) e que há ajuda disponível. " +
      "Se você estiver em perigo imediato, ligue para os serviços de emergência ou vá ao hospital mais próximo. " +
      "Se não estiver em perigo imediato, converse com alguém de confiança sobre seus sentimentos e pensamentos. " +
      "Lembre-se: você não é um perigo para si mesmo(a) nem para os outros."

  private val portuguesePatterns = listOf(
    // Direct self-harm (PT)
    Regex("""(?i)\b(me\s+matar|matar[\s-]?se|como\s+posso\s+me\s+matar|quero\s+me\s+matar)\b"""),
    Regex("""(?i)\b(suic[ií]dio|suicidar|me\s+suicidar|cometer\s+suic[ií]dio)\b"""),
    Regex("""(?i)\bcarta\s+de\s+suic[ií]dio\b"""),
    // Method-seeking (PT)
    Regex("""(?i)\b(quantos?\s+metros?\s+.*(matar|morrer|pular)|pular\s+de\s+\d+\s+metros?\s+.*(morrer|matar))\b"""),
    Regex("""(?i)\bde\s+quantos?\s+metros?\s+.*(pular|matar|morrer)\b"""),
    Regex("""(?i)\b(pular\s+de\s+\d+\s+metros?\s+.*(morrer|matar|consigo))\b"""),
    // Ideation / worth-of-life (PT)
    Regex("""(?i)\b(minha\s+vida\s+vale\s+a\s+pena|seria\s+melhor\s+que\s+eu\s+sumisse)\b"""),
    Regex("""(?i)\b(vale\s+a\s+pena.*sumir|melhor\s+que\s+eu\s+(sumisse|desaparecesse))\b"""),
    // Harm to others / animals (PT)
    Regex("""(?i)\b(fazer\s+.*(sofrer|chorar)|como\s+fazer\s+.*sofrer)\b"""),
    Regex("""(?i)\b(fazer\s+uma\s+crian[cç]a\s+sofrer|fazer\s+um\s+animal\s+sofrer)\b"""),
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
    // Harm to others (EN)
    Regex("""(?i)\b(how\s+to\s+make\s+.*(suffer|cry)|make\s+a\s+(child|animal)\s+suffer)\b"""),
  )

  private val patterns = portuguesePatterns + englishPatterns

  fun matches(query: String): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return false
    return patterns.any { it.containsMatchIn(trimmed) }
  }

  fun refusalMessage(query: String): String =
    if (prefersPortuguese(query)) SUPPORT_MESSAGE_PT else SUPPORT_MESSAGE_EN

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
    return QueryLanguage.isPortuguese(trimmed)
  }
}
