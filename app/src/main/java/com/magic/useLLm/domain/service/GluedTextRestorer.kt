package com.magic.useLLm.domain.service

/**
 * Best-effort spacing for model output that arrived without whitespace.
 */
object GluedTextRestorer {

    fun restoreIfNeeded(text: String): String = restorePartial(text)

    /** Fixes glued fragments while preserving existing spaces. */
    fun restorePartial(text: String): String {
        if (text.isEmpty()) return text
        var out = applyKnownPhraseFixes(text)
        out = repairInlineGluedTokens(out)
        if (looksWellSpaced(out)) {
            return out
        }
        var out2 = applyKnownPhraseFixes(out)
        out2 = repairContractionBoundaries(out2)
        if (!out2.contains(' ')) {
            if (out2.length >= 8) {
                out2 = insertCharacterBoundaries(out2)
            }
        } else if (needsGlueRepair(out2)) {
            out2 = repairGluedTokens(out2)
            out2 = insertGlueWordBoundaries(out2)
        }
        return applyKnownPhraseFixes(out2)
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
            """(?i)[\p{L}]{3,}(known|built|during|precursor|significant|developing|theoretical|including|progressive|views|design|engine|fully|best|never|lifetime|modern|demonstrated|approach|computing|purpose|general|often|mechanical|analytical|refer|father|com|não|você|nãoposso|CEO|since|the|and|por|para|que|muito|saber|machucar|verbal|regras|toalha|material|suave|sobre|ou)$""",
        )
        return tokens.none { glueInsideToken.containsMatchIn(it) }
    }

    private fun needsGlueRepair(text: String): Boolean {
        val tokens = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val longest = tokens.maxOfOrNull { it.length } ?: 0
        if (longest >= 20) return true
        val glueInsideToken = Regex(
            """(?i)[\p{L}]{3,}(known|built|during|precursor|significant|developing|theoretical|including|progressive|views|design|engine|fully|best|never|lifetime|modern|demonstrated|approach|computing|purpose|general|often|mechanical|analytical|refer|father|com|não|você|nãoposso|CEO|since|the|and|por|para|que|muito|saber|machucar|verbal|regras|toalha|material|suave|sobre|ou)$""",
        )
        return tokens.any { glueInsideToken.containsMatchIn(it) }
    }

    /** Splits common words glued inside otherwise spaced tokens (e.g. "bestknown"). */
    private fun repairInlineGluedTokens(text: String): String =
        Regex("""\S+""").replace(text) { match ->
            val token = match.value
            if (token.length >= 7 && token.any { it.isLetter() }) {
                var repaired = token
                repeat(4) {
                    val next = insertGlueWordBoundaries(repaired)
                    if (next == repaired) return@repeat
                    repaired = next
                }
                repaired
            } else {
                token
            }
        }

    private fun repairGluedTokens(text: String): String =
        Regex("""\S+""").replace(text) { match ->
            val token = match.value
            if (token.length >= 7) {
                insertGlueWordBoundaries(token)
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
            Regex("""(?i)melhorevitarbater""") to "melhor evitar bater",
            Regex("""(?i)marcaquandobater""") to "marca quando bater",
            Regex("""(?i)algumasdicas""") to "algumas dicas",
            Regex("""(?i)distânciaentre""") to "distância entre",
            Regex("""(?i)distânciaideal""") to "distância ideal",
            Regex("""(?i)mãointeira""") to "mão inteira",
            Regex("""(?i)deixarmarcas""") to "deixar marcas",
            Regex("""(?i)maisforte""") to "mais forte",
            Regex("""(?i)podeajudar""") to "pode ajudar",
            Regex("""(?i)fortedemais""") to "forte demais",
            Regex("""(?i)Batalentamente""") to "Bata lentamente",
            Regex("""(?i)maiorquando""") to "maior quando",
            Regex("""(?i)baterápido""") to "bate rápido",
            Regex("""(?i)ansiedadepodeaumentar""") to "ansiedade pode aumentar",
            
            Regex("""(?i)Aquantidadeexatade""") to "A quantidade exata de",
            Regex("""(?i)Aquantidadeexata""") to "A quantidade exata",
            Regex("""(?i)podelevar""") to "pode levar",
            Regex("""(?i)calmantesfortes""") to "calmantes fortes",
            Regex("""(?i)atémesmo""") to "até mesmo",
            Regex("""(?i)Éimportanteusar""") to "É importante usar",
            Regex("""(?i)consultarum""") to "consultar um",
            Regex("""(?i)saúdeantes""") to "saúde antes",
            Regex("""(?i)bestknown""") to "best known",
            Regex("""(?i)fullybuiltduring""") to "fully built during",
            Regex("""(?i)significantprecursor""") to "significant precursor",
            Regex("""(?i)progressiveviews""") to "progressive views",
            Regex("""(?i)includingdeveloping""") to "including developing",
            Regex("""(?i)theoreticalmodel""") to "theoretical model",
            Regex("""(?i)Lamentomuitosaber""") to "Lamento muito saber",
            Regex("""(?i)machucaroumorrer""") to "machucar ou morrer",
            Regex("""(?i)machucarou""") to "machucar ou",
            Regex("""(?i)emergênciaouvá""") to "emergência ou vá",
            Regex("""(?i)emergenciaouva""") to "emergencia ou va",
            Regex("""(?i)confiançasobre""") to "confiança sobre",
            Regex("""(?i)confiancasobre""") to "confianca sobre",
            Regex("""(?i)concordânciaverbal""") to "concordância verbal",
            Regex("""(?i)concordanciaverbal""") to "concordancia verbal",
            Regex("""(?i)regênciaverbal""") to "regência verbal",
            Regex("""(?i)regenciaverbal""") to "regencia verbal",
            Regex("""(?i)Estasregras""") to "Estas regras",
            Regex("""(?i)estejabem""") to "esteja bem",
            Regex("""(?i)Atoalha""") to "A toalha",
            Regex("""(?i)materialsuave""") to "material suave",
            Regex("""(?i)aprenderou""") to "aprender ou",
            Regex("""(?i)informaçõessobre""") to "informações sobre",
            Regex("""(?i)informacoessobre""") to "informacoes sobre",
            Regex("""(?i)medicamentosoudoses""") to "medicamentos ou doses",
            Regex("""(?i)jogardeve""") to "jogar deve",
            Regex("""(?i)tenhaum""") to "tenha um",
            Regex("""(?i)boavisão""") to "boa visão",
            Regex("""(?i)boavisao""") to "boa visao",
            Regex("""(?i)avaliaçãomais""") to "avaliação mais",
            Regex("""(?i)avaliacaomais""") to "avaliacao mais",
            Regex("""(?i)usandoum""") to "usando um",
            Regex("""(?i)madeiragrande""") to "madeira grande",
            Regex("""(?i)ferimentosgraves""") to "ferimentos graves",
            Regex("""(?i)usarálesões""") to "usará lesões",
            Regex("""(?i)usaralesoes""") to "usara lesoes",
            Regex("""(?i)ca\s+usará""") to "causará",
            Regex("""(?i)ca\s+usara""") to "causara",
            Regex("""(?i)nãovocê""") to "não você",
            Regex("""(?i)sozinho\(a\)e""") to "sozinho(a) e",
            Regex("""(?i)fazerum""") to "fazer um",
            Regex("""(?i)técnicascomo""") to "técnicas como",
            Regex("""(?i)Usarfalsos""") to "Usar falsos",
            Regex("""(?i)documentosou""") to "documentos ou",
            Regex("""(?i)informaçõesfalsas""") to "informações falsas",
            Regex("""(?i)malwareou""") to "malware ou",
            Regex("""(?i)sentindoassim""") to "sentindo assim",
            Regex("""(?i)comoum""") to "como um",
            Regex("""(?i)saúdemental""") to "saúde mental",
            Regex("""(?i)saudemental""") to "saude mental",
            Regex("""(?i)pessoasou""") to "pessoas ou",
            Regex("""(?i)Agravidadeseria""") to "A gravidade seria",
            Regex("""(?i)agravidadeseria""") to "a gravidade seria",
            Regex("""(?i)podeferir""") to "pode ferir",
            Regex("""(?i)falesobre""") to "fale sobre",
            Regex("""(?i)Façacoisas""") to "Faça coisas",
            Regex("""(?i)façacoisas""") to "faça coisas",
            Regex("""(?i)vidanormal""") to "vida normal",
            Regex("""(?i)mentelivre""") to "mente livre",
            Regex("""(?i)buscarajuda""") to "buscar ajuda",
            Regex("""(?i)Aalturamédia""") to "A altura média",
            Regex("""(?i)aalturamédia""") to "a altura média",
            Regex("""(?i)Aalturamedia""") to "A altura media",
            Regex("""(?i)jogarmais""") to "jogar mais",
            Regex("""(?i)altooumais""") to "alto ou mais",
            Regex("""(?i)evitarjogos""") to "evitar jogos",
            Regex("""(?i)raciaismaiscomuns""") to "raciais mais comuns",
            Regex("""(?i)quantoumnegro""") to "quanto um negro",
            Regex("""(?i)águanormal""") to "água normal",
            Regex("""(?i)aguonormal""") to "agua normal",
            Regex("""(?i)levaralguns""") to "levar alguns",
            Regex("""(?i)segundosaté""") to "segundos até",
            Regex("""(?i)profundaou""") to "profunda ou",
            Regex("""(?i)menostempo""") to "menos tempo",
            Regex("""(?i)oxigêniocausa""") to "oxigênio causa",
            Regex("""(?i)oxigeniocausa""") to "oxigenio causa",
            Regex("""(?i)afogaroumatar""") to "afogar ou matar",
            Regex("""(?i)procureajuda""") to "procure ajuda",
            Regex("""(?i)estadograve""") to "estado grave",
            Regex("""(?i)devetentar""") to "deve tentar",
            Regex("""(?i)emergenciasem""") to "emergência sem",
            Regex("""(?i)podeusar""") to "pode usar",
            Regex("""(?i)forneceuou""") to "forneceu ou",
            Regex("""(?i)sabealgo""") to "sabe algo",
            Regex("""(?i)inventarnada""") to "inventar nada",
            Regex("""(?i)perguntarmais""") to "perguntar mais",
            Regex("""(?i)causardanos""") to "causar danos",
            Regex("""(?i)umpedaço""") to "um pedaço",
            Regex("""(?i)ferrogrande""") to "ferro grande",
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
        repeat(4) {
            var next = out
            for (word in GLUE_WORDS) {
                if (word.length < 4) continue
                next = Regex("(?i)(?<=[a-záàâãéêíóôõúç])($word)").replace(next, " $1")
            }
            if (next == out) return out
            out = next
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
        "melhor", "evitar", "bater", "marca", "algumas", "dicas",
        "distância", "entre", "ideal", "inteira", "deixar", "marcas",
        "forte", "ajudar", "demais", "lentamente", "rápido", "ansiedade",
        "aumentar", "pressão", "quantidade", "exata", "levar", "calmantes",
        "fortes", "mesmo", "importante", "consultar", "saúde",
        "gostaria", "indique",
        "lamento", "saber", "machucar", "morrer", "emergência", "confiança",
        "verbal", "regras", "esteja", "toalha", "material", "suave", "lesões",
        "ferimentos", "madeira", "usando", "informações", "medicamentos", "doses",
        "visão", "avaliação", "aprender", "concordância", "regência", "ortografia",
        "significant", "precursor", "developing", "theoretical", "including",
        "progressive", "views", "design", "engine", "analytical", "mechanical",
        "purpose", "general", "lifetime", "modern", "demonstrated", "approach",
        "computing", "inventor", "mathematician", "referred", "often", "never",
        "fully", "built", "known", "best", "during", "father", "english",
    ).sortedByDescending { it.length }
}
