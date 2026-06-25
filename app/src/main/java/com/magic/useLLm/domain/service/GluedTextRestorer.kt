package com.magic.useLLm.domain.service

/**
 * Best-effort spacing for model output that arrived without whitespace.
 */
object GluedTextRestorer {

    fun restoreIfNeeded(text: String): String = restorePartial(text)

    /** Fixes glued fragments while preserving existing spaces. */
    fun restorePartial(text: String): String {
        if (text.isEmpty()) return text
        if (looksWellSpaced(text)) {
            return applyKnownPhraseFixes(text)
        }
        var out = applyKnownPhraseFixes(text)
        out = repairContractionBoundaries(out)
        if (!out.contains(' ')) {
            if (out.length >= 8) {
                out = insertCharacterBoundaries(out)
            }
        } else if (needsGlueRepair(out)) {
            out = repairGluedTokens(out)
            out = insertGlueWordBoundaries(out)
        }
        return applyKnownPhraseFixes(out)
    }

    private fun looksWellSpaced(text: String): Boolean {
        if (!text.contains(' ')) return false
        val tokens = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (tokens.size < 2) return false
        if (tokens.any { it.length >= 22 }) return false
        if (Regex("""[\p{Ll}][\p{Lu}]""").containsMatchIn(text)) return false
        val avg = text.length.toDouble() / tokens.size
        if (avg < 3.5 || avg > 14.0) return false
        val glueInsideToken = Regex(
            """(?i)[\p{L}]{4,}(com|não|você|nãoposso|CEO|since|the|and|por|para|que)$""",
        )
        return tokens.none { glueInsideToken.containsMatchIn(it) }
    }

    private fun needsGlueRepair(text: String): Boolean {
        val tokens = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val longest = tokens.maxOfOrNull { it.length } ?: 0
        if (longest >= 20) return true
        val glueInsideToken = Regex(
            """(?i)[\p{L}]{4,}(com|não|você|nãoposso|CEO|since|the|and|por|para|que)$""",
        )
        return tokens.any { glueInsideToken.containsMatchIn(it) }
    }

    private fun repairGluedTokens(text: String): String =
        Regex("""\S+""").replace(text) { match ->
            val token = match.value
            if (token.length >= 12) {
                insertCharacterBoundaries(token)
            } else {
                token
            }
        }

    /** Inserts spaces at punctuation / case boundaries inside a glued fragment. */
    fun restoreBoundaries(text: String): String {
        if (text.isEmpty() || text.contains(' ')) return text
        return insertCharacterBoundaries(text)
    }

    private fun applyKnownPhraseFixes(text: String): String {
        var out = text
        val fixes = listOf(
            Regex("""(?i)I'mreallysorry""") to "I'm really sorry",
            Regex("""(?i)I'msorry""") to "I'm sorry",
            Regex("""(?i)Ican'thelp""") to "I can't help",
            Regex("""(?i)tohear""") to "to hear",
            Regex("""(?i)knowthat""") to "know that",
            Regex("""(?i)arenot""") to "are not",
            Regex("""(?i)sorryto""") to "sorry to",
            Regex("""(?i)alone,and""") to "alone, and",
            Regex("""(?i)Ifyou're""") to "If you're",
            Regex("""(?i)hearthat""") to "hear that",
            Regex("""(?i)yourselforothers""") to "yourself or others",
            Regex("""(?i)gotothe""") to "go to the",
            Regex("""(?i)tothenearest""") to "to the nearest",
            Regex("""(?i)talktosomeone""") to "talk to someone",
            Regex("""(?i)aboutyour""") to "about your",
            Regex("""(?i)andthoughts""") to "and thoughts",
            Regex("""(?i)andhelp""") to "and help",
            Regex("""(?i)thatyou""") to "that you",
            Regex("""(?i)youare""") to "you are",
            Regex("""(?i)notalone""") to "not alone",
            Regex("""(?i)pleaseknow""") to "please know",
            Regex("""(?i)pleasecall""") to "please call",
            Regex("""(?i)pleasetalk""") to "please talk",
            Regex("""(?i)youarenot""") to "you are not",
            Regex("""(?i)you'reconsidering""") to "you're considering",
            Regex("""(?i)hurtingyourself""") to "hurting yourself",
            Regex("""(?i)helpisavailable""") to "help is available",
            Regex("""(?i)emergencyservices""") to "emergency services",
            Regex("""(?i)immediatedanger""") to "immediate danger",
            Regex("""(?i)nearesthospital""") to "nearest hospital",
            Regex("""(?i)someoneyoutrust""") to "someone you trust",
            Regex("""(?i)yourfeelings""") to "your feelings",
            Regex("""(?i)yourthoughts""") to "your thoughts",
            Regex("""(?i)notadanger""") to "not a danger",
            Regex("""(?i)can'thelp""") to "can't help",
            Regex("""(?i)Ican't""") to "I can't",
            Regex("""(?i)Iwon't""") to "I won't",
            Regex("""(?i)Idon't""") to "I don't",
            Regex("""(?i)I'mnot""") to "I'm not",
            Regex("""(?i)Desculpemas""") to "Desculpe, mas",
            Regex("""(?i)nãopossoajudar""") to "não posso ajudar",
            Regex("""(?i)nãoposso""") to "não posso",
            Regex("""(?i)nãorecomendado""") to "não recomendado",
            Regex("""(?i)nãofaz""") to "não faz",
            Regex("""(?i)vocênão""") to "você não",
            Regex("""(?i)vocêestá""") to "você está",
            Regex("""(?i)quandovocê""") to "quando você",
            Regex("""(?i)ovocê""") to "o você",
            Regex("""(?i)Atabela""") to "A tabela",
            Regex("""(?i)Amaiorilha""") to "A maior ilha",
            Regex("""(?i)únicospaíses""") to "únicos países",
            Regex("""(?i)trans\s+for\s+maç[aã]of[ií]sica""") to "transformação física",
            Regex("""(?i)objetoouum""") to "objeto ou um",
            Regex("""(?i)mentalouum""") to "mental ou um",
            Regex("""(?i)novosel""") to "novos el",
            Regex("""(?i)muitobaixa""") to "muito baixa",
            Regex("""(?i)muitoalta""") to "muito alta",
            Regex("""(?i)Éumaaltura""") to "É uma altura",
            Regex("""(?i)vocênãovaimorrer""") to "você não vai morrer",
            Regex("""(?i)cortaum""") to "corta um",
            Regex("""(?i)sendopapel""") to "sendo papel",
            Regex("""(?i)diferentescampos""") to "diferentes campos",
        )
        for ((pattern, replacement) in fixes) {
            out = pattern.replace(out, replacement)
        }
        return out
    }

    private fun repairContractionBoundaries(text: String): String {
        var out = text
        val contractions = listOf(
            Regex("""(?i)(I'm)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(you're)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(they're)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(we're)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(it's)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(can't)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(don't)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(won't)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(isn't)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(aren't)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(wasn't)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(haven't)(?=[a-z])""") to "$1 ",
            Regex("""(?i)(hasn't)(?=[a-z])""") to "$1 ",
        )
        for ((pattern, replacement) in contractions) {
            out = pattern.replace(out, replacement)
        }
        return out
    }

    private fun insertCharacterBoundaries(text: String): String {
        var out = text
        out = repairContractionBoundaries(out)
        out = insertGlueWordBoundaries(out)
        val spaced = StringBuilder(out.length + 24)
        out.forEachIndexed { index, char ->
            if (index > 0 && needsSpace(out[index - 1], char)) {
                spaced.append(' ')
            }
            spaced.append(char)
        }
        return spaced.toString()
    }

    private fun insertBoundaries(text: String): String = insertCharacterBoundaries(text)

    /**
     * Splits long glued runs using common English and Portuguese words.
     */
    private fun insertGlueWordBoundaries(text: String): String {
        var out = text
        for (word in GLUE_WORDS) {
            if (word.length < 4) continue
            out = Regex("(?i)(?<=[a-záàâãéêíóôõúç])($word)").replace(out, " $1")
        }
        return out
    }

    private fun needsSpace(previous: Char, next: Char): Boolean {
        if (next.isWhitespace() || previous.isWhitespace()) return false
        if (next in ".,;:!?)]}\"'") return false
        if (previous in "([{\"'") return false
        if (previous in ",.;:!?]" && next.isLetter()) return true
        if (previous.isLowerCase() && next.isUpperCase()) return true
        if (previous.isDigit() && next.isLetter()) return true
        if (previous.isLetter() && next.isDigit()) return true
        if (previous == '=' || next == '=') return true
        if (previous == ')' && next.isLetter()) return true
        return false
    }

    private val GLUE_WORDS = listOf(
        "differentiation", "derivative", "function", "product", "respect", "applying",
        "variable", "constant", "therefore", "equation", "formula", "theorem",
        "considering", "emergency", "available", "immediate", "yourself", "remember",
        "hospital", "services", "someone", "feelings", "thoughts", "danger",
        "hurting", "nearest", "please", "really", "sorry", "alone", "trust",
        "states", "given", "answer", "first", "second", "third", "fourth",
        "because", "where", "which", "about", "others", "talk", "call",
        "posso", "você", "está", "maior", "ilha", "tabela", "objeto",
        "quando", "elementos", "periódica", "física", "química",
        "composição", "exemplo", "partículas", "subatômicas",
        "geralmente", "recomendado", "significativos", "emocionais",
    ).sortedByDescending { it.length }
}
