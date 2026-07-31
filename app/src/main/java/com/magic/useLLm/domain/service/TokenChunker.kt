package com.magic.useLLm.domain.service

import com.magic.useLLm.domain.service.RagRetriever
/**
 * Splits text into windows that fit multilingual-e5-small (512 token cap).
 * Document title is passed separately at embed time via the E5 "passage:" prefix.
 */
class TokenChunker(
    private val chunkSizeTokens: Int = CHUNK_SIZE_TOKENS,
    private val overlapTokens: Int = OVERLAP_TOKENS,
) {

    data class TextChunk(
        val text: String,
        val tokenCount: Int,
    )

    /** Chunks [body] for on-device embedding. Title is sent via E5 passage prefix at embed time. */
    fun chunk(body: String): List<TextChunk> {
        val full = body.trim()
        if (full.isEmpty()) return emptyList()

        val paragraphs = full
            .split(Regex("""\n\s*\n+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(full) }

        val sentences = mutableListOf<String>()
        for (paragraph in paragraphs) {
            if (estimateTokens(paragraph) <= chunkSizeTokens) {
                sentences.add(paragraph)
            } else {
                paragraph.split(Regex("""(?<=[.!?])\s+"""))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { sentences.add(it) }
            }
        }

        val windows = mutableListOf<TextChunk>()
        var buffer = mutableListOf<String>()
        var bufferTokens = 0

        fun flushWindow() {
            if (buffer.isEmpty()) return
            val text = buffer.joinToString(" ").trim()
            if (text.isNotEmpty()) {
                windows.add(finalizeChunk(text))
            }
        }

        for (sentence in sentences) {
            val sentenceTokens = estimateTokens(sentence)
            if (sentenceTokens > chunkSizeTokens) {
                flushWindow()
                buffer = mutableListOf()
                bufferTokens = 0
                emitOversizedSentence(sentence, windows)
                continue
            }

            if (bufferTokens + sentenceTokens > chunkSizeTokens && buffer.isNotEmpty()) {
                flushWindow()
                val overlapText = takeOverlapTail(buffer.joinToString(" "))
                buffer = if (overlapText.isNotEmpty()) mutableListOf(overlapText) else mutableListOf()
                bufferTokens = if (overlapText.isNotEmpty()) estimateTokens(overlapText) else 0
            }

            buffer.add(sentence)
            bufferTokens += sentenceTokens
        }
        flushWindow()

        return windows.ifEmpty {
            listOf(finalizeChunk(full))
        }
    }

    /** @deprecated Use [chunk] (body only). Kept for keyword fallback in [RagRetriever]. */
    fun chunk(title: String, body: String): List<TextChunk> {
        val combined = if (title.isBlank()) body else "${title.trim()}: ${body.trim()}"
        return chunk(combined)
    }

    private fun emitOversizedSentence(sentence: String, out: MutableList<TextChunk>) {
        val words = sentence.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        var start = 0
        while (start < words.size) {
            var end = start
            var tokens = 0
            while (end < words.size) {
                val next = estimateTokens(words[end])
                if (tokens + next > chunkSizeTokens && end > start) break
                tokens += next
                end++
                if (tokens >= chunkSizeTokens) break
            }
            if (end == start) {
                val word = words[start]
                var offset = 0
                while (offset < word.length) {
                    val endIndex = (offset + MAX_CHUNK_CHARS).coerceAtMost(word.length)
                    out.add(finalizeChunk(word.substring(offset, endIndex)))
                    offset = endIndex
                }
                start++
                continue
            }
            val slice = words.subList(start, end).joinToString(" ")
            out.add(finalizeChunk(slice))
            val overlapWords = (overlapTokens / TOKENS_PER_WORD_ESTIMATE).toInt().coerceAtLeast(1)
            start = (end - overlapWords).coerceAtLeast(start + 1)
        }
    }

    private fun takeOverlapTail(text: String): String {
        val words = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val wordCount = (overlapTokens / TOKENS_PER_WORD_ESTIMATE).toInt().coerceAtLeast(1)
        if (words.size <= wordCount) return text
        return words.takeLast(wordCount).joinToString(" ")
    }

    private fun finalizeChunk(text: String): TextChunk {
        val safe = clampForEmbedding(text)
        return TextChunk(text = safe, tokenCount = estimateTokens(safe))
    }

    private fun estimateTokens(text: String): Int {
        val words = text.split(Regex("""\s+""")).count { it.isNotEmpty() }
        val byWords = (words * TOKENS_PER_WORD_ESTIMATE).toInt().coerceAtLeast(1)
        val byChars = (text.length / CHARS_PER_TOKEN_ESTIMATE).coerceAtLeast(1)
        return maxOf(byWords, byChars)
    }

    companion object {
        const val EMBEDDING_MODEL_MAX_TOKENS = 512
        const val CHUNK_SIZE_TOKENS = 400
        const val OVERLAP_TOKENS = 75
        private const val TOKENS_PER_WORD_ESTIMATE = 2.5f
        private const val CHARS_PER_TOKEN_ESTIMATE = 3
        const val MAX_CHUNK_CHARS = CHUNK_SIZE_TOKENS * CHARS_PER_TOKEN_ESTIMATE

        fun clampForEmbedding(text: String): String {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return trimmed

            val words = trimmed.split(Regex("""\s+""")).filter { it.isNotEmpty() }
            val builder = StringBuilder()
            for (word in words) {
                val candidate = if (builder.isEmpty()) word else "$builder $word"
                val overTokens = estimateTokensStatic(candidate) > CHUNK_SIZE_TOKENS
                val overChars = candidate.length > MAX_CHUNK_CHARS
                if (overTokens || overChars) break
                builder.clear()
                builder.append(candidate)
            }
            if (builder.isNotEmpty()) return builder.toString()

            return trimmed.take(MAX_CHUNK_CHARS).trim()
        }

        private fun estimateTokensStatic(text: String): Int {
            val words = text.split(Regex("""\s+""")).count { it.isNotEmpty() }
            val byWords = (words * TOKENS_PER_WORD_ESTIMATE).toInt().coerceAtLeast(1)
            val byChars = (text.length / CHARS_PER_TOKEN_ESTIMATE).coerceAtLeast(1)
            return maxOf(byWords, byChars)
        }
    }
}
