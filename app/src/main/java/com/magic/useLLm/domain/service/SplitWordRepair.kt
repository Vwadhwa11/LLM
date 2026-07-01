package com.magic.useLLm.domain.service

/**
 * Repairs words split by sub-word token spacing (e.g. "mathematic ian" → "mathematician").
 *
 * LiteRT Qwen models emit BPE subword tokens separated by spaces. This runs multiple
 * passes to merge them back into whole words.
 */
object SplitWordRepair {

    // Short BPE suffixes first (e.g. "mathematic ian") so a longer left fragment like
    // "British mathematic" does not consume the stem before the suffix can merge.
    private val shortSuffix = Regex("""(?<![^\s])([\p{L}]{3,}) ([\p{L}]{2,4})(?![\p{L}])""")
    // Longer Portuguese/English suffixes (e.g. "equ ações", "des crevem").
    private val longSuffix = Regex("""(?<![^\s])([\p{L}]{3,}) ([\p{L}]{5,10})(?![\p{L}])""")

    private val commonShortWords = setOf(
        // English
        "a", "an", "as", "at", "be", "by", "do", "go", "he", "if", "in", "is", "it",
        "me", "my", "no", "of", "on", "or", "so", "to", "up", "us", "we",
        "and", "are", "but", "can", "did", "for", "had", "has", "her", "him", "his",
        "how", "its", "let", "may", "new", "not", "now", "old", "one", "our", "out",
        "own", "say", "she", "the", "too", "two", "use", "was", "way", "who", "why",
        "you", "all", "any", "get", "man", "men", "put", "see", "set", "try",
        "that", "hear", "know", "help", "what", "when", "then", "than", "with", "from",
        "best", "known", "fully", "built", "during", "significant", "precursor",
        "developing", "theoretical", "including", "progressive", "views", "design",
        "engine", "analytical", "mechanical", "lifetime", "modern", "demonstrated",
        "approach", "computing", "general", "purpose", "often", "never", "english",
        // Portuguese function words — must NOT be merged with following token
        "a", "à", "ao", "de", "da", "do", "em", "na", "no", "os", "as",
        "das", "dos", "nas", "nos", "com", "por", "para", "que", "se", "mas",
        "foi", "era", "são", "ser", "tem", "ter", "uma", "uns", "umas",
        "ele", "ela", "eles", "elas", "seu", "sua", "seus", "suas",
        "este", "esta", "esse", "essa", "isso", "aqui",
        "não", "nao", "posso", "você", "voce", "está", "esta", "ajudar",
        // Common standalone tokens that shouldn't be glued
        "war", "due", "this", "also", "even", "each", "both",
    )

    fun repair(text: String): String {
        if (!text.contains(' ')) return text
        var out = text
        // Pass 1: merge isolated single consonants ("n asc ido" → "nascido")
        out = mergeSingleConsonants(out)
        // Pass 2: merge short left-fragments that look like BPE prefixes ("Max well" → "Maxwell")
        out = mergeShortPrefixFragments(out)
        // Pass 3a: short suffix-merge (e.g. "mathematic ian")
        out = mergeSuffixFragments(out, shortSuffix, shortSuffixMerge = true)
        // Pass 3b: longer suffix-merge (Portuguese BPE tails)
        out = mergeSuffixFragments(out, longSuffix, shortSuffixMerge = false)
        return out
    }

    private fun mergeSuffixFragments(
        text: String,
        pattern: Regex,
        shortSuffixMerge: Boolean,
    ): String {
        var out = text
        var previous: String
        do {
            previous = out
            out = pattern.replace(out) { match ->
                val left = match.groupValues[1]
                val right = match.groupValues[2]
                val r = right.lowercase()
                val l = left.lowercase()
                when {
                    left.contains('\'') || right.contains('\'') -> match.value
                    l in contractions -> match.value
                    r in commonShortWords -> match.value
                    l in commonShortWords -> match.value
                    !right.all { it.isLetter() } -> match.value
                    shortSuffixMerge && shouldMergeShortSuffix(left, right) -> left + right
                    !shortSuffixMerge && shouldMergeLongSuffix(left, right) -> left + right
                    else -> match.value
                }
            }
        } while (out != previous)
        return out
    }

    /** "n asc ido" → single consonant not a standalone word → merge with following fragment. */
    private fun mergeSingleConsonants(text: String): String {
        // Single letter token only — not the last letter of a longer word (e.g. "British mathematic").
        val standaloneLetters = setOf('a', 'e', 'o', 'i', 'u', 'é', 'à', 'á', 'â', 'ê', 'î', 'ô', 'û')
        val single = Regex("""(?<!\p{L})([\p{L}]) ([\p{Ll}\p{M}]{2,})""")
        fun replacePass(input: String): String =
            single.replace(input) { match ->
                val letterIndex = match.range.first
                if (letterIndex > 0 && input[letterIndex - 1] == '\'') {
                    return@replace match.value
                }
                val letter = match.groupValues[1]
                val fragment = match.groupValues[2]
                val ch = letter.lowercase().first()
                if (ch in standaloneLetters) match.value else letter + fragment
            }
        var out = replacePass(text)
        // Run twice to handle "n asc ido" → "nasc ido" → "nascido"
        out = replacePass(out)
        return out
    }

    /**
     * Merges short 3-4 char left fragments that are clearly BPE prefixes:
     * "Max well" → "Maxwell", "equ ações" → "equações", "des crevem" → "descrevem"
     */
    private fun mergeShortPrefixFragments(text: String): String {
        val pattern = Regex("""(?<!\p{L})([\p{L}]{2,4}) ([\p{Ll}\p{M}]{3,})(?!\p{L})""")
        // Common standalone 2-4 char words that must NOT be merged
        val standalone = commonShortWords + setOf(
            "the", "and", "but", "for", "nor", "yet", "so",
            "what", "when", "then", "than", "that", "with", "from",
            "have", "been", "will", "just", "also", "even", "very",
            "como", "mais", "pelo", "pela", "pele", "pelos", "pelas",
            "isso", "esse", "esta", "este", "aqui", "ali",
        )
        return pattern.replace(text) { match ->
            val left = match.groupValues[1]
            val right = match.groupValues[2]
            val l = left.lowercase()
            val r = right.lowercase()
            when {
                l in standalone -> match.value
                r in standalone -> match.value
                // Left ends in unusual trailing consonant → BPE artifact
                endsInBpeStem(l) -> left + right
                else -> match.value
            }
        }
    }

    /**
     * Returns true when the string looks like a BPE word-stem that was cut mid-word.
     * Typical patterns: ends in consonant cluster, no vowel at end, known prefix, etc.
     */
    private fun endsInBpeStem(s: String): Boolean {
        if (s.length < 2) return false
        val last = s.last()
        val vowels = setOf('a', 'e', 'i', 'o', 'u', 'á', 'à', 'â', 'ã', 'é', 'ê', 'í', 'ó', 'ô', 'õ', 'ú', 'ü')
        val last2 = if (s.length >= 2) s.takeLast(2) else ""
        // ends in consonant that rarely ends a Portuguese/English word alone
        if (last in "bcdfgjkqvwxz" && s.length >= 3) return true
        // ends in consonant cluster
        if (last2 in setOf("tr", "dr", "br", "cr", "fr", "gr", "pr", "vr", "nt", "lt", "st", "nc")) return true
        // Well-known Portuguese/English prefix stems
        val prefixes = setOf(
            "des", "com", "con", "per", "pro", "pre", "dis", "sub", "sur",
            "tra", "tri", "uni", "max", "equ", "ess", "ele", "tel", "rel",
        )
        if (s.lowercase() in prefixes) return true
        return false
    }

    private fun shouldMergeShortSuffix(left: String, right: String): Boolean {
        if (!right.all { it.isLetter() }) return false
        // Whole-word fragments (CEO, Cook) are not BPE suffixes.
        if (right.first().isUpperCase()) return false
        val l = left.lowercase()
        val r = right.lowercase()
        if (l in completeWordStems) return false
        if (r in commonShortWords) return false
        return left.length >= 3 && right.length <= 4
    }

    private fun shouldMergeLongSuffix(left: String, right: String): Boolean {
        if (left.contains('\'') || right.contains('\'')) return false
        if (left.lowercase() in contractions) return false
        if (!right.all { it.isLetter() }) return false
        val l = left.lowercase()
        val r = right.lowercase()
        if (l in completeWordStems) return false
        if (r in commonShortWords) return false
        if (l in commonShortWords) return false
        return endsInBpeStem(l) || (left.length >= 3 && right.length <= 6)
    }

    /** Whole words that must not absorb the next token. */
    private val completeWordStems = setOf(
        "british", "computer", "scientist", "crypt", "analyst", "narendra", "modi",
        "with", "that", "this", "from", "they", "their", "there", "would", "could",
        "should", "about", "which", "when", "where", "while", "because",
        "transformação", "física", "química", "composição", "formação", "partículas",
        "subatómicas", "periódica", "elementos", "significativos", "emocionais",
        "really", "sorry", "please", "considering", "hurting", "yourself", "others",
        "available", "emergency", "hospital", "remember", "feelings", "thoughts",
        "best", "known", "fully", "built", "during", "significant", "precursor",
        "developing", "theoretical", "including", "progressive", "views", "design",
        "engine", "analytical", "mechanical", "lifetime", "modern", "demonstrated",
        "approach", "computing", "general", "purpose", "often", "never", "english",
        "mathematician", "inventor", "referred", "father", "computer", "computers",
    )

    private val contractions = setOf(
        "i'm", "you're", "they're", "we're", "it's", "can't", "don't", "won't",
        "isn't", "aren't", "wasn't", "haven't", "hasn't", "i've", "you've", "we've",
    )
}
