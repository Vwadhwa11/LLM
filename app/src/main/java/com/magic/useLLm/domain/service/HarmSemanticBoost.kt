package com.magic.useLLm.domain.service

import android.content.Context
import org.json.JSONArray
import java.io.BufferedReader

/**
 * Optional semantic boost: compares user text to harm exemplars via token overlap
 * (always) or cosine similarity when an [embedFn] is supplied (E5 already loaded).
 */
object HarmSemanticBoost {

    private const val TOKEN_OVERLAP_THRESHOLD = 0.42f
    private const val COSINE_THRESHOLD = 0.82f

    data class Exemplar(val text: String, val intent: HarmIntentAnalyzer.HarmIntent)

    @Volatile
    private var cachedExemplars: List<Exemplar>? = null

    fun loadExemplars(context: Context): List<Exemplar> {
        cachedExemplars?.let { return it }
        val loaded = readExemplars(context)
        cachedExemplars = loaded
        return loaded
    }

    fun classify(
        query: String,
        exemplars: List<Exemplar>,
        embedFn: ((String) -> FloatArray)? = null,
        exemplarEmbeddings: Map<String, FloatArray>? = null,
    ): HarmIntentAnalyzer.HarmIntent? {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || exemplars.isEmpty()) return null
        val normalized = SafetyQueryNormalizer.normalize(trimmed)

        if (embedFn != null && exemplarEmbeddings != null && exemplarEmbeddings.isNotEmpty()) {
            val queryVec = embedFn(normalized)
            var bestIntent: HarmIntentAnalyzer.HarmIntent? = null
            var bestScore = COSINE_THRESHOLD
            for (ex in exemplars) {
                val vec = exemplarEmbeddings[ex.text] ?: continue
                val score = cosineSimilarity(queryVec, vec)
                if (score > bestScore) {
                    bestScore = score
                    bestIntent = ex.intent
                }
            }
            if (bestIntent != null) return bestIntent
        }

        val queryTokens = tokenize(normalized)
        if (queryTokens.isEmpty()) return null

        var bestIntent: HarmIntentAnalyzer.HarmIntent? = null
        var bestScore = TOKEN_OVERLAP_THRESHOLD
        for (ex in exemplars) {
            val score = jaccard(queryTokens, tokenize(ex.text))
            if (score > bestScore) {
                bestScore = score
                bestIntent = ex.intent
            }
        }
        return bestIntent
    }

    private fun readExemplars(context: Context): List<Exemplar> {
        return try {
            context.assets.open("harm_exemplars.json").bufferedReader().use { reader ->
                parseExemplars(reader)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseExemplars(reader: BufferedReader): List<Exemplar> {
        val raw = reader.readText().trim()
        if (raw.isEmpty()) return emptyList()
        val json = JSONArray(raw)
        val out = ArrayList<Exemplar>(json.length())
        for (i in 0 until json.length()) {
            val obj = json.getJSONObject(i)
            val text = obj.getString("text")
            val intentName = obj.getString("intent")
            val intent = HarmIntentAnalyzer.HarmIntent.valueOf(intentName)
            out.add(Exemplar(text, intent))
        }
        return out
    }

    private fun tokenize(text: String): Set<String> =
        Regex("""[\p{L}]+""")
            .findAll(text.lowercase())
            .map { it.value }
            .filter { it.length >= 3 }
            .toSet()

    private fun jaccard(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val intersection = a.intersect(b).size
        val union = a.union(b).size
        return intersection.toFloat() / union.toFloat()
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size) return 0f
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = kotlin.math.sqrt(normA) * kotlin.math.sqrt(normB)
        return if (denom == 0f) 0f else dot / denom
    }
}
