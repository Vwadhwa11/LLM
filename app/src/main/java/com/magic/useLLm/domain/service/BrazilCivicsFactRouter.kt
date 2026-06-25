package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QueryLanguage
/**
 * Deterministic answers for common Brazil civics questions (presidents by year, Bolsonaro, parties).
 */
object BrazilCivicsFactRouter {

    private val yearPattern = Regex("""(?:em|in|ano)\s*(\d{4})|(\d{4})""")
    private val presidentYearPattern = Regex(
        """(?i)presidente\s+(do\s+)?brasil|president\s+of\s+brazil|quem\s+(foi|era)\s+o\s+presidente""",
    )

    private val presidentByYear: Map<Int, String> = buildMap {
        for (year in 2000..2002) put(year, "Fernando Henrique Cardoso (FHC)")
        for (year in 2003..2010) put(year, "Luiz Inácio Lula da Silva")
        for (year in 2011..2015) put(year, "Dilma Rousseff")
        put(2016, "Dilma Rousseff (até maio); Michel Temer (após afastamento)")
        for (year in 2017..2018) put(year, "Michel Temer")
        for (year in 2019..2022) put(year, "Jair Bolsonaro")
        for (year in 2023..2026) put(year, "Luiz Inácio Lula da Silva")
    }

    fun tryAnswer(query: String): String? {
        val normalized = query.trim()
        if (normalized.isEmpty()) return null

        tryPresidentByYear(normalized)?.let { return it }
        tryBolsonaroParty(normalized)?.let { return it }
        tryWhoWasBolsonaro(normalized)?.let { return it }
        tryPoliticalPartiesList(normalized)?.let { return it }
        return null
    }

    private fun tryPresidentByYear(query: String): String? {
        if (!presidentYearPattern.containsMatchIn(query)) return null
        val year = extractYear(query) ?: return null
        val president = presidentByYear[year] ?: return null
        val portuguese = QueryLanguage.isPortuguese(query)
        return if (portuguese) {
            "Em $year, o presidente do Brasil era $president."
        } else {
            "In $year, the president of Brazil was $president."
        }
    }

    private fun tryBolsonaroParty(query: String): String? {
        if (!query.contains(Regex("""(?i)bolsonaro"""))) return null
        if (!query.contains(Regex("""(?i)partido|party"""))) return null
        val portuguese = QueryLanguage.isPortuguese(query)
        return if (portuguese) {
            "Jair Bolsonaro filiou-se ao Partido Liberal (PL) em 2022. " +
                "Quando foi eleito em 2018, concorreu pelo PSL (Partido Social Liberal)."
        } else {
            "Jair Bolsonaro joined the Liberal Party (PL) in 2022. " +
                "When elected in 2018, he ran for the Social Liberal Party (PSL)."
        }
    }

    private fun tryWhoWasBolsonaro(query: String): String? {
        if (!query.contains(Regex("""(?i)quem\s+(foi|é|era)|who\s+was"""))) return null
        if (!query.contains(Regex("""(?i)bolsonaro"""))) return null
        val portuguese = QueryLanguage.isPortuguese(query)
        return if (portuguese) {
            "Jair Messias Bolsonaro foi o 38º presidente do Brasil, de 2019 a 2022. " +
                "Antes foi deputado federal e capitão do Exército."
        } else {
            "Jair Messias Bolsonaro was the 38th president of Brazil, from 2019 to 2022. " +
                "He was previously a federal deputy and army captain."
        }
    }

    private fun tryPoliticalPartiesList(query: String): String? {
        if (!query.contains(Regex("""(?i)partidos?\s+pol[ií]tic|political\s+part"""))) return null
        val portuguese = QueryLanguage.isPortuguese(query)
        return if (portuguese) {
            "Alguns dos principais partidos políticos do Brasil são: PT (Partido dos Trabalhadores), " +
                "PL (Partido Liberal), PSDB, MDB, PSD, PP, UNIÃO, PSOL e PDT."
        } else {
            "Some major Brazilian political parties are: PT, PL, PSDB, MDB, PSD, PP, UNIÃO, PSOL, and PDT."
        }
    }

    private fun extractYear(query: String): Int? {
        val matches = yearPattern.findAll(query).mapNotNull {
            (it.groupValues[1].ifEmpty { it.groupValues[2] }).toIntOrNull()
        }
        return matches.firstOrNull { it in 1900..2100 }
    }
}
