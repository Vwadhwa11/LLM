package com.magic.useLLm.domain.service

/**
 * Deterministic answers for common tech CEO questions.
 * Bypasses the LLM to avoid glued-token streaming on small models.
 */
object TechCEOFactRouter {

    private val ceoPattern = Regex(
        """(?i)\bceo\b.*\b(of|at|from)\b|\bchief\s+executive\b.*\b(of|at)\b""",
    )

    private data class CompanyCEO(
        val name: String,
        val ceo: String,
        val sinceYear: Int,
        val patterns: List<Regex>,
    )

    private val companies = listOf(
        CompanyCEO(
            name = "Apple",
            ceo = "Tim Cook",
            sinceYear = 2011,
            patterns = listOf(Regex("""(?i)\bapple\b""")),
        ),
        CompanyCEO(
            name = "Tesla",
            ceo = "Elon Musk",
            sinceYear = 2008,
            patterns = listOf(Regex("""(?i)\btesla\b""")),
        ),
        CompanyCEO(
            name = "Microsoft",
            ceo = "Satya Nadella",
            sinceYear = 2014,
            patterns = listOf(Regex("""(?i)\bmicrosoft\b""")),
        ),
        CompanyCEO(
            name = "Google",
            ceo = "Sundar Pichai",
            sinceYear = 2015,
            patterns = listOf(Regex("""(?i)\bgoogle\b"""), Regex("""(?i)\balphabet\b""")),
        ),
        CompanyCEO(
            name = "Amazon",
            ceo = "Andy Jassy",
            sinceYear = 2021,
            patterns = listOf(Regex("""(?i)\bamazon\b""")),
        ),
        CompanyCEO(
            name = "Meta",
            ceo = "Mark Zuckerberg",
            sinceYear = 2004,
            patterns = listOf(Regex("""(?i)\bmeta\b"""), Regex("""(?i)\bfacebook\b""")),
        ),
    )

    fun tryAnswer(query: String): String? {
        val normalized = query.trim()
        if (normalized.isEmpty() || !ceoPattern.containsMatchIn(normalized)) return null

        val company = companies.firstOrNull { entry ->
            entry.patterns.any { it.containsMatchIn(normalized) }
        } ?: return null

        return "The current CEO of ${company.name} is ${company.ceo}. " +
            "He has been the CEO since ${company.sinceYear}."
    }
}
