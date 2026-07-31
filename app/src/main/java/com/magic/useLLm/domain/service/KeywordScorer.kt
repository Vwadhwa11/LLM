package com.magic.useLLm.domain.service

/**
 * Keyword overlap scoring for hybrid RAG retrieval.
 */
object KeywordScorer {

    /** Minimum non-stopword token overlap before keyword retrieval counts as relevant. */
    const val MIN_KEYWORD_OVERLAP = 2

    private val STOP_WORDS = setOf(
        "the", "and", "with", "from", "that", "this", "what", "when", "where", "which",
        "who", "how", "why", "are", "was", "were", "for", "not", "you", "your", "have",
        "has", "had", "can", "does", "did", "about", "into", "than", "then", "them",
        "they", "their", "there", "these", "those", "will", "would", "could", "should",
        "que", "uma", "uns", "umas", "dos", "das", "nos", "nas", "pelo", "pela",
        "como", "para", "por", "com", "sem", "mais", "muito", "sobre", "entre",
        "qual", "quais", "quem", "onde", "quando", "isso", "essa", "esse", "esta",
        "este", "são", "ser", "foi", "era", "tem", "ter", "seu", "sua", "seus",
        "suas", "ele", "ela", "eles", "elas", "você", "voce", "não", "nao",
    )

    data class ScoredChunk<T>(
        val chunk: T,
        val score: Int,
        val matchedTokens: Set<String> = emptySet(),
    )

    fun <T> scoreChunks(
        chunks: List<T>,
        query: String,
        titleSelector: (T) -> String,
        textSelector: (T) -> String,
        subjectSelector: (T) -> String = { "" },
        chapterSelector: (T) -> String = { "" },
        gradeSelector: (T) -> String = { "" },
        profileSubjects: String = "",
        profileGrade: String = "",
    ): List<ScoredChunk<T>> {
        val trimmed = query.trim()
        if (trimmed.length < 4) return emptyList()

        val queryTokens = meaningfulTokens(trimmed)
        if (queryTokens.isEmpty()) return emptyList()

        return chunks
            .map { chunk ->
                val title = titleSelector(chunk)
                val subject = subjectSelector(chunk)
                val chapter = chapterSelector(chunk)
                val metadata = "$title ${textSelector(chunk)} $subject $chapter " +
                    "${gradeSelector(chunk)} $profileSubjects $profileGrade"
                val chunkTokens = tokenize(metadata)
                val titleTokens = tokenize("$title $subject $chapter")
                val matched = queryTokens.filter { qt -> chunkTokens.any { ct -> tokensMatch(qt, ct) } }.toSet()
                val overlap = matched.size
                val titleBonus = if (matched.any { it in titleTokens }) 2 else 0
                ScoredChunk(chunk, overlap + titleBonus, matched)
            }
            .filter { it.score > 0 }
            .sortedWith(
                compareByDescending<ScoredChunk<T>> { it.score }
                    .thenByDescending { meaningfulCount(it.matchedTokens) }
                    .thenByDescending { textSelector(it.chunk).length },
            )
    }

    fun isRelevant(scored: ScoredChunk<*>?, queryMeaningfulTokenCount: Int = 1): Boolean {
        if (scored == null) return false
        val meaningful = scored.matchedTokens.filterNot { it in STOP_WORDS }
        if (queryMeaningfulTokenCount <= 1) {
            return meaningful.isNotEmpty() && meaningful.any { it.length >= 4 }
        }
        if (meaningful.size >= MIN_KEYWORD_OVERLAP) return true
        if (meaningful.size == 1 && meaningful.single().length >= 6) return true
        return false
    }

    fun meaningfulTokenCount(query: String): Int =
        meaningfulTokens(query.trim()).size

    fun reciprocalRankFusion(
        vectorRankedIds: List<String>,
        keywordRankedIds: List<String>,
        k: Int = RRF_K,
    ): Map<String, Float> {
        val scores = mutableMapOf<String, Float>()
        vectorRankedIds.forEachIndexed { index, id ->
            scores[id] = (scores[id] ?: 0f) + 1f / (k + index + 1)
        }
        keywordRankedIds.forEachIndexed { index, id ->
            scores[id] = (scores[id] ?: 0f) + 1f / (k + index + 1)
        }
        return scores
    }

    fun meaningfulTokens(text: String): Set<String> =
        tokenize(text).filterNot { it in STOP_WORDS }.toSet()

    private fun meaningfulCount(tokens: Set<String>): Int =
        tokens.count { it !in STOP_WORDS }

    private fun tokensMatch(query: String, candidate: String): Boolean {
        if (query == candidate) return true
        if (query.length >= 4 && candidate.length >= 4) {
            if (query.startsWith(candidate) || candidate.startsWith(query)) return true
            val distance = levenshtein(query, candidate)
            val maxLen = maxOf(query.length, candidate.length)
            if (distance <= 2 && maxLen >= 5) return true
        }
        return false
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = minOf(
                    curr[j] + 1,
                    prev[j + 1] + 1,
                    prev[j] + cost,
                )
            }
            for (j in prev.indices) prev[j] = curr[j]
        }
        return prev[b.length]
    }

    fun tokenize(text: String): Set<String> =
        Regex("""[\p{L}\p{N}]{3,}""")
            .findAll(text.lowercase())
            .map { it.value }
            .toSet()

    private const val RRF_K = 60
}
