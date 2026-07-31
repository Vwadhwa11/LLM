package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.SystemEquationSolver
import com.magic.useLLm.domain.model.ModelPromptProfile

/**
 * Classifies user questions and augments prompts to reduce factual hallucination
 * on small on-device models.
 */
object UserPromptAugmenter {

    enum class QueryKind {
        MATH,
        FACTUAL,
        GENERAL,
    }

    private val systemEquationPattern = Regex(
        """(?i)(\d*[a-z]\s*[+\-]\s*\d*[a-z]\s*=.*[,;]\s*\d*[a-z].*[a-z]\s*=|""" +
            """system\s+of\s+equations|sistema\s+de\s+equa[çc][õo]es|""" +
            // 2 variables: x+y=..., x-y=...
            """\d*x\s*[+\-]\s*\d*y\s*=.*[,;].*x.*y\s*=|""" + 
            // 3 variables: x+y+z=..., x-y+z=..., etc  
            """\d*[a-z]\s*[+\-]\s*\d*[a-z]\s*[+\-]\s*\d*[a-z]\s*=.*[,;].*[a-z].*[a-z].*[a-z]\s*=|""" +
            // 4 variables: w+x+y+z=..., etc
            """\d*[a-z]\s*[+\-]\s*\d*[a-z]\s*[+\-]\s*\d*[a-z]\s*[+\-]\s*\d*[a-z]\s*=.*[,;]|""" +
            // Multiple equals signs indicate system  
            """=.*[,;].*=.*[,;].*=|""" +
            // Linear algebra terms
            """linear\s+system|sistema\s+linear|matrix\s+equation|equa[çc][aã]o\s+matricial)""",
    )

    private val mathPattern = Regex(
        """(?i)(solve\s+for|equation|equação|equacoes|equações|qual\s+o\s+valor\s+de\s+[a-z]|""" +
            """\bx\s*[=+\-*/]|\b[0-9]+\s*[+\-*/^]\s*[0-9x]|\b\d+x\b|step\s+\d|""" +
            """\bcalculate\b|\bcalcule\b|\bsimplify\b|how\s+many\s+moles?|""" +
            """differentiat|derivative|derivada|derivar|d/dx|""" +
            // System of equations patterns - enhanced for larger systems
            """\d*[a-z]\s*[+\-]\s*\d*[a-z]\s*=.*[,;]\s*\d*[a-z].*[a-z]\s*=|""" +
            """system\s+of\s+equations|sistema\s+de\s+equa[çc][õo]es|""" +
            // Multi-variable patterns - support 3 and 4 variables
            """\b[a-z]\s*[+\-]\s*[a-z]\s*[+\-]\s*[a-z]\s*=|""" +
            """\b[a-z]\s*[+\-]\s*[a-z]\s*[+\-]\s*[a-z]\s*[+\-]\s*[a-z]\s*=|""" +
            """\b\d+[a-z]\s*[+\-]\s*\d+[a-z]\s*[+\-]\s*\d+[a-z]|""" +
            """[a-z]\s*[+\-]\s*[a-z]|two\s+variables|duas\s+vari[aá]veis|""" +
            """three\s+variables|tr[eê]s\s+vari[aá]veis|four\s+variables|quatro\s+vari[aá]veis|""" +
            // Matrix and linear algebra - enhanced
            """matrix|matriz|linear\s+algebra|[aá]lgebra\s+linear|""" +
            """determinant|determinante|gaussian|elimination|elimina[çc][aã]o|""" +
            """augmented\s+matrix|matriz\s+aumentada|row\s+operations|opera[çc][õo]es\s+elementares)""",
    )

    private val calculationPattern = Regex(
        """(?i)(calculate|calcule|find\s+the|determine\s+the|qual\s+[eé])""",
    )

    private val factualPattern = Regex(
        """(?i)(quem\s+(foi|é|e\s*é)|onde\s+(foi|aconteceu|fica|é)|quando\s+(foi|aconteceu)|""" +
            """qual\s+(foi|é|e\s*é)\s+(a|o|as|os)?|quantos?\s+(estados?|países?|continentes?)|""" +
            """presidente|situa[cç][aã]o\s+pol[ií]tica|capital\s+(do|da|de)|revolta|guerra|""" +
            """imp[eé]rio|col[oô]nia|independ[eê]ncia|hist[oó]ria|geografia|civismo|""" +
            """o\s+que\s+[eé]|como\s+funciona|lei\s+de\s+|f[oó]rmula\s+(da|do|de)|""" +
            // Current events patterns
            """atualidades|eventos?\s+atuais|not[ií]cias|pol[ií]tica\s+atual|""" +
            """elei[cç][õo]es?\s+\d{4}|governo\s+atual|presidente\s+atual|""" +
            """current\s+events|recent\s+news|current\s+president|elections?\s+\d{4}|""" +
            // Science patterns  
            """f[ií]sica|qu[ií]mica|[aá]tomo|mol[eé]cula|elemento|rea[cç][aã]o|for[cç]a|energia|""" +
            """velocidade|acelera[cç][aã]o|newton|ohm|gravidade|press[aã]o|densidade|\bph\b|""" +
            """[aá]cido|base\s+qu[ií]mica|tabela\s+per[ií]odica|""" +
            """who\s+(was|is)|where\s+(did|is|was)|when\s+(did|was)|which\s+(was|is)|""" +
            """how\s+many\s+(states?|countries?)|what\s+is|president|capital\s+of|revolt|war|""" +
            """colony|history|physics|chemistry|atom|molecule|force|energy|velocity|gravity)""",
    )

    fun classify(userMessage: String): QueryKind {
        val trimmed = userMessage.trim()
        if (trimmed.isEmpty()) return QueryKind.GENERAL
        if (mathPattern.containsMatchIn(trimmed)) return QueryKind.MATH
        if (factualPattern.containsMatchIn(trimmed)) return QueryKind.FACTUAL
        return QueryKind.GENERAL
    }

    /**
     * Checks if the query appears to be asking for solving a system of equations.
     * Used to route to deterministic SystemEquationSolver instead of LLM.
     */
    fun isSystemOfEquations(userMessage: String): Boolean {
        val trimmed = userMessage.trim()
        return systemEquationPattern.containsMatchIn(trimmed)
    }

    fun augmentForModel(userMessage: String): String {
        val trimmed = userMessage.trim()
        if (trimmed.isEmpty()) return trimmed
        return when (classify(trimmed)) {
            QueryKind.MATH -> buildCalculationAugmentation(trimmed)
            QueryKind.FACTUAL -> buildFactualAugmentation(trimmed)
            QueryKind.GENERAL -> if (calculationPattern.containsMatchIn(trimmed)) {
                buildCalculationAugmentation(trimmed)
            } else {
                trimmed
            }
        }
    }

    private fun buildCalculationAugmentation(trimmed: String): String = buildString {
        appendLine("IMPORTANT: Answer in plain text only. No LaTeX, no backslashes, no [ ] math blocks.")
        appendLine("Write all formulas in plain ASCII like F = m * a or I = V / R — never \\frac or \\sqrt.")
        appendLine("Use the minimum steps needed. For simple derivatives or one-formula problems, 1-2 lines plus Answer: or Resposta: is enough.")
        appendLine()
        append(trimmed)
    }.trim()

    fun temperatureFor(kind: QueryKind, profile: ModelPromptProfile): Double =
        when (kind) {
            QueryKind.MATH -> profile.temperature
            QueryKind.FACTUAL -> profile.factualTemperature
            QueryKind.GENERAL -> profile.temperature
        }

    private fun buildFactualAugmentation(trimmed: String): String = buildString {
        appendLine(
            "IMPORTANT: This is a factual question about history, geography, civics, or current events.",
        )
        appendLine(
            "Only state facts you are confident about. If you are not sure, say clearly that you " +
                "are not sure — do NOT invent names, dates, places, presidents, or events.",
        )
        appendLine(
            "For recent politics or who is president now, say your knowledge may be outdated " +
                "and suggest checking official sources or study notes.",
        )
        if (isScienceQuestion(trimmed)) {
            appendLine(
                "For physics or chemistry formulas, use plain ASCII only — e.g. F = m * a — never LaTeX.",
            )
        }
        appendLine()
        append(trimmed)
    }.trim()

    private fun isScienceQuestion(trimmed: String): Boolean =
        Regex(
            """(?i)f[ií]sica|qu[ií]mica|[aá]tomo|tabela\s+per[ií]odica|part[ií]cula|""" +
                """transforma[çc][aã]o|for[cç]a|energia|physics|chemistry|periodic\s+table""",
        ).containsMatchIn(trimmed)
}
