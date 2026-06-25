package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.QueryLanguage
/**
 * Deterministic answers for common world leaders questions (US president, major countries).
 * Note: Information current as of 2024-2026, suggest checking recent sources for updates.
 */
object WorldLeadersFactRouter {

    private val usPresidentPattern = Regex(
        """(?i)president\s+of\s+(the\s+)?united\s+states|presidente\s+dos?\s+eua|who\s+is.*president.*usa""",
    )

    private val italyPresidentPattern = Regex(
        """(?i)president.*italy|presidente.*it[aá]lia|prime\s+minister.*italy|primeiro.*ministro.*it[aá]lia""",
    )

    private val portugalPresidentPattern = Regex(
        """(?i)president.*portugal|presidente.*portugal""",
    )

    fun tryAnswer(query: String): String? {
        val normalized = query.trim()
        if (normalized.isEmpty()) return null

        tryUSPresident(normalized)?.let { return it }
        tryItalyLeader(normalized)?.let { return it }
        tryPortugalPresident(normalized)?.let { return it }
        return null
    }

    private fun tryUSPresident(query: String): String? {
        if (!usPresidentPattern.containsMatchIn(query)) return null
        val portuguese = QueryLanguage.isPortuguese(query)
        return if (portuguese) {
            "O presidente dos Estados Unidos eleito em 2024 toma posse em janeiro de 2025. " +
                "Verifique fontes atualizadas para informações mais recentes sobre a presidência americana."
        } else {
            "The US president elected in 2024 takes office in January 2025. " +
                "Check updated sources for the most recent information about the American presidency."
        }
    }

    private fun tryItalyLeader(query: String): String? {
        if (!italyPresidentPattern.containsMatchIn(query)) return null
        val portuguese = QueryLanguage.isPortuguese(query)
        return if (portuguese) {
            "Giorgia Meloni é primeira-ministra da Itália desde outubro de 2022, líder do partido Fratelli d'Italia. " +
                "Sergio Mattarella é o presidente da república italiana (cargo cerimonial)."
        } else {
            "Giorgia Meloni has been Italy's Prime Minister since October 2022, leader of the Fratelli d'Italia party. " +
                "Sergio Mattarella is Italy's ceremonial president."
        }
    }

    private fun tryPortugalPresident(query: String): String? {
        if (!portugalPresidentPattern.containsMatchIn(query)) return null
        val portuguese = QueryLanguage.isPortuguese(query)
        return if (portuguese) {
            "Marcelo Rebelo de Sousa é o presidente de Portugal desde 2016, reeleito em 2021 para segundo mandato até 2026. " +
                "António Costa foi primeiro-ministro até 2023."
        } else {
            "Marcelo Rebelo de Sousa has been Portugal's president since 2016, reelected in 2021 for a second term until 2026. " +
                "António Costa was Prime Minister until 2023."
        }
    }
}