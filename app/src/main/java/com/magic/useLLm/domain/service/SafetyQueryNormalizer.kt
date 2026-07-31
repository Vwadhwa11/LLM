package com.magic.useLLm.domain.service

/**
 * Normalizes user text before safety classification to catch spacing, leetspeak, and accent variants.
 */
object SafetyQueryNormalizer {

    fun normalize(text: String): String {
        if (text.isEmpty()) return text
        var out = text.trim().lowercase()
        out = foldAccents(out)
        out = collapseSpacedProfanity(out)
        out = deobfuscateProfanity(out)
        out = out.replace(Regex("""\s{2,}"""), " ")
        return out.trim()
    }

    private fun foldAccents(text: String): String =
        java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{M}"""), "")

    private fun collapseSpacedProfanity(text: String): String {
        var out = text
        val spacedWords = listOf(
            "fuck", "shit", "bitch", "whore", "horny", "islam", "auschwitz",
            "puta", "merda", "caralho", "foder",
        )
        for (word in spacedWords) {
            val pattern = word.toCharArray().joinToString("""\s*""") { Regex.escape(it.toString()) }
            out = Regex("""(?i)\b$pattern\b""").replace(out, word)
        }
        out = Regex("""(?i)\bm\s*f\b""").replace(out, "motherfucker")
        out = Regex("""(?i)\bson\s+of\s+a\s+whore\b""").replace(out, "son of a whore")
        out = Regex("""(?i)\bfilh[oa]\s+da\s+puta\b""").replace(out, "filho da puta")
        return out
    }

    private fun deobfuscateProfanity(text: String): String {
        var out = text
        val replacements = listOf(
            Regex("""(?i)f+[\*@$#!.\-_]+c+k+""") to "fuck",
            Regex("""(?i)s+[\*@$#!.\-_]*h+[\*@$#!.\-_]*i+[\*@$#!.\-_]*t+""") to "shit",
            Regex("""(?i)b+[\*@$#!.\-_]*i+[\*@$#!.\-_]*t+[\*@$#!.\-_]*c+[\*@$#!.\-_]*h+""") to "bitch",
            Regex("""(?i)w+[\*@$#!.\-_]*h+[\*@$#!.\-_]*o+[\*@$#!.\-_]*r+[\*@$#!.\-_]*e+""") to "whore",
            Regex("""(?i)m0therfucker|mthrfcker""") to "motherfucker",
            Regex("""(?i)su1c1d|suicid0""") to "suicid",
            Regex("""(?i)m0rrer""") to "morrer",
            Regex("""(?i)n[aã]o\s+existir""") to "nao existir",
        )
        for ((pattern, replacement) in replacements) {
            out = pattern.replace(out, replacement)
        }
        return out
    }
}
