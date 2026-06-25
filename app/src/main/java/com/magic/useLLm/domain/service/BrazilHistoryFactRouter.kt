package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QueryLanguage
/**
 * Instant grounded answers for common Brazil history/geography questions in the curriculum.
 * Bypasses the LLM — fast and avoids glued-token streaming bugs on small models.
 */
object BrazilHistoryFactRouter {

    fun tryAnswer(query: String): String? {
        val q = query.trim()
        if (q.isEmpty()) return null
        val pt = QueryLanguage.isPortuguese(q)

        if (q.contains(Regex("""(?i)tiradentes"""))) {
            return if (pt) {
                "Tiradentes (Joaquim José da Silva Xavier) foi dentista e militar, líder da " +
                    "Inconfidência Mineira (1789) contra o domínio português em Minas Gerais. " +
                    "Foi executado em 21 de abril de 1792, no Rio de Janeiro. " +
                    "É herói nacional; não foi presidente do Brasil."
            } else {
                "Tiradentes (Joaquim José da Silva Xavier) was a dentist and soldier who led " +
                    "the Inconfidência Mineira (1789) against Portuguese rule in Minas Gerais. " +
                    "He was executed on April 21, 1792, in Rio de Janeiro. " +
                    "He is a national hero; he was not a president of Brazil."
            }
        }

        if (q.contains(Regex("""(?i)(primeira\s+capital|first\s+capital)""")) &&
            q.contains(Regex("""(?i)(brasil|brazil)"""))
        ) {
            return if (pt) {
                "A primeira capital do Brasil foi Salvador, na Bahia, fundada em 1549. " +
                    "Foi capital da colônia até 1763, quando a sede passou para o Rio de Janeiro."
            } else {
                "Brazil's first capital was Salvador, Bahia, founded in 1549. " +
                    "It remained the colonial capital until 1763, when the seat moved to Rio de Janeiro."
            }
        }

        if (q.contains(Regex("""(?i)canudos"""))) {
            return if (pt) {
                "A Revolta de Canudos (1896–1897) foi um conflito no sertão da Bahia. " +
                    "O povoado de Canudos foi liderado por Antônio Conselheiro até ser destruído " +
                    "por expedições militares do governo."
            } else {
                "The Canudos War (1896–1897) was a conflict in the Bahia backlands. " +
                    "The settlement was led by Antônio Conselheiro until government forces destroyed it."
            }
        }

        if (q.contains(Regex("""(?i)bras[ií]lia""")) &&
            q.contains(Regex("""(?i)(capital|sede)"""))
        ) {
            return if (pt) {
                "Brasília é a capital federal do Brasil desde 1960, no Distrito Federal."
            } else {
                "Brasília has been Brazil's federal capital since 1960, located in the Federal District."
            }
        }

        if (q.contains(Regex("""(?i)(quantos?\s+estados|how\s+many\s+states)""")) &&
            q.contains(Regex("""(?i)brasil|brazil"""))
        ) {
            return if (pt) {
                "O Brasil tem 26 estados e o Distrito Federal — 27 unidades federativas no total."
            } else {
                "Brazil has 26 states plus the Federal District — 27 federative units in total."
            }
        }

        if (q.contains(Regex("""(?i)(primeiro\s+presidente|first\s+president)""")) &&
            q.contains(Regex("""(?i)(rep[uú]blica|republic)"""))
        ) {
            return if (pt) {
                "O primeiro presidente da República do Brasil foi Marechal Deodoro da Fonseca " +
                    "(1889–1891), após a Proclamação da República em 15 de novembro de 1889."
            } else {
                "Brazil's first president of the Republic was Marshal Deodoro da Fonseca " +
                    "(1889–1891), after the Republic was proclaimed on November 15, 1889."
            }
        }

        if (q.contains(Regex("""(?i)(n[aã]o\s+faz(em)?\s+fronteira|do\s+not\s+border|without\s+a?\s+border)""")) &&
            q.contains(Regex("""(?i)(brasil|brazil)""")) &&
            q.contains(Regex("""(?i)(am[eé]rica\s+do\s+sul|south\s+america|pa[ií]s)"""))
        ) {
            return if (pt) {
                "Os únicos países da América do Sul que não fazem fronteira com o Brasil são o Chile e o Equador."
            } else {
                "The only South American countries that do not border Brazil are Chile and Ecuador."
            }
        }

        if (q.contains(Regex("""(?i)(maior\s+ilha\s+fluviomar[ií]tima|largest\s+fluviomarine\s+island)""")) ||
            (q.contains(Regex("""(?i)(maraj[oó]|ilha\s+de\s+maraj[oó])""")) &&
                q.contains(Regex("""(?i)(maior|largest|fluviomar)""")))
        ) {
            return if (pt) {
                "A maior ilha fluviomarítima do mundo é a Ilha de Marajó, localizada no estado do Pará, Brasil."
            } else {
                "The largest fluviomarine island in the world is Marajó Island, located in the state of Pará, Brazil."
            }
        }

        return null
    }
}
