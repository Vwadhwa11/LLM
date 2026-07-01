package com.magic.useLLm.data.llm

import com.magic.useLLm.domain.service.GluedTextRestorer
import com.magic.useLLm.domain.service.PlainTextResponseSanitizer
import com.magic.useLLm.domain.service.StreamTextNormalizer
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.Message

/**
 * Extracts display text from LiteRT streaming [Message] chunks.
 *
 * LiteRT may send cumulative [Content.Text] arrays or token slices without leading
 * spaces. This assembler tracks what was already emitted and inserts boundaries.
 *
 * Call [StreamAssembler.finalizeRendered] once after the stream ends (not per chunk).
 */
@OptIn(ExperimentalApi::class)
object LlmMessageTextExtractor {

    data class ChunkText(
        val answerText: String,
        val thinkingText: String = "",
    )

    class StreamAssembler {
        private var seenContentParts = 0
        private var lastCumulativeText = ""
        private var lastEmittedChar: Char? = null
        private var lastMessage: Message? = null

        fun consume(message: Message): ChunkText {
            lastMessage = message
            val thinking = message.channels["thought"].orEmpty()
            val channelAnswer = message.channels
                .filterKeys { it != "thought" }
                .values
                .joinToString("")
            if (channelAnswer.isNotBlank()) {
                return ChunkText(
                    answerText = maybeSanitizeLatex(emitDelta(channelAnswer)),
                    thinkingText = maybeSanitizeLatex(thinking),
                )
            }

            val parts = message.contents.contents.mapNotNull { content ->
                when (content) {
                    is Content.Text -> content.text
                    else -> null
                }
            }
            if (parts.isEmpty()) {
                return ChunkText(answerText = "", thinkingText = maybeSanitizeLatex(thinking))
            }

            if (parts.size == 1) {
                return ChunkText(
                    answerText = maybeSanitizeLatex(emitDelta(parts[0])),
                    thinkingText = maybeSanitizeLatex(thinking),
                )
            }

            if (parts.size < seenContentParts) {
                resetEmissionState()
            }
            if (seenContentParts == 0 && lastCumulativeText.isNotEmpty() && parts.firstOrNull() == lastCumulativeText) {
                seenContentParts = 1
            }
            val newParts = parts.drop(seenContentParts)
            seenContentParts = parts.size
            val delta = joinWithBoundaries(newParts)
            return ChunkText(
                answerText = maybeSanitizeLatex(delta),
                thinkingText = maybeSanitizeLatex(thinking),
            )
        }

        fun finalizeRendered(
            conversation: Conversation,
            extraContext: Map<String, Any>,
        ): String? {
            val streamed = lastCumulativeText.trim()
            if (streamed.isEmpty()) return null

            val glued = maybeSanitizeLatex(GluedTextRestorer.restoreIfNeeded(streamed))
            val message = lastMessage
            val rendered = if (message != null) {
                try {
                    maybeSanitizeLatex(
                        GluedTextRestorer.restoreIfNeeded(
                            conversation.renderMessageIntoString(message, extraContext).trim(),
                        ),
                    )
                } catch (_: Exception) {
                    ""
                }
            } else {
                ""
            }

            val candidates = listOf(streamed, glued, rendered).filter { it.isNotBlank() }.distinct()
            val best = candidates.maxByOrNull { textQualityScore(it) } ?: return null
            return StreamTextNormalizer.normalize(best)
        }

        fun reset() {
            resetEmissionState()
            lastMessage = null
        }

        private fun emitDelta(cumulativeOrDelta: String): String {
            if (cumulativeOrDelta.isEmpty()) return ""

            val delta = when {
                cumulativeOrDelta.startsWith(lastCumulativeText) ->
                    cumulativeOrDelta.substring(lastCumulativeText.length)
                lastCumulativeText.isEmpty() -> cumulativeOrDelta
                else -> cumulativeOrDelta
            }
            if (delta.isEmpty()) return ""

            lastCumulativeText = if (cumulativeOrDelta.startsWith(lastCumulativeText)) {
                cumulativeOrDelta
            } else {
                lastCumulativeText + delta
            }

            val independentWord = lastCumulativeText.isNotEmpty() &&
                !cumulativeOrDelta.startsWith(lastCumulativeText)
            val spaced = spaceChunk(lastEmittedChar, delta, allowWordSeparation = independentWord)
            if (spaced.isNotEmpty()) {
                lastEmittedChar = spaced.last()
            }
            return spaced
        }

        private fun joinWithBoundaries(parts: List<String>): String {
            if (parts.isEmpty()) return ""
            val out = StringBuilder()
            for (part in parts) {
                if (part.isEmpty()) continue
                val chunk = spaceChunk(
                    lastEmittedChar,
                    part,
                    allowWordSeparation = part.length >= 3,
                )
                out.append(chunk)
                if (part.isNotEmpty()) {
                    lastEmittedChar = part.last()
                }
            }
            lastCumulativeText += parts.joinToString("")
            return out.toString()
        }

        private fun spaceChunk(previous: Char?, chunk: String, allowWordSeparation: Boolean): String {
            if (chunk.isEmpty()) return ""
            if (chunk.first().isWhitespace()) return chunk
            val body = if (!chunk.contains(' ') && chunk.any { it in ",.;:!?" }) {
                GluedTextRestorer.restoreBoundaries(chunk)
            } else if (!chunk.contains(' ') && chunk.length >= 20) {
                GluedTextRestorer.restoreBoundaries(chunk)
            } else {
                chunk
            }
            if (previous == null) return body
            return if (needsSpaceBetween(previous, body, allowWordSeparation)) {
                " $body"
            } else {
                body
            }
        }

        /**
         * Decides whether to insert a space before [chunk] when appending to streamed output.
         *
         * LiteRT sends cumulative text or token slices. Cumulative deltas are usually sub-word
         * suffixes ("ian", "ático") but can also be whole next words ("developing", "model").
         * Multi-part content is usually one token per part; the same suffix vs word distinction
         * applies.
         */
        private fun needsSpaceBetween(
            previous: Char,
            chunk: String,
            allowWordSeparation: Boolean,
        ): Boolean {
            if (chunk.isEmpty()) return false
            val next = chunk.first()
            if (next.isWhitespace() || previous.isWhitespace()) return false
            if (next in ".,;:!?)]}\"'") return false
            if (previous in "([{\"'") return false
            if (previous in ",.;:!?]" && next.isLetter()) return true
            if (previous.isLowerCase() && next.isUpperCase()) return true
            if (previous.isDigit() && next.isLetter()) return true
            if (previous.isLetter() && next.isDigit()) return true
            if (isSingleLetterArticle(previous) && chunk.length >= 2 && next.isLetter()) {
                return true
            }
            // Name fragments: "N" + "arendra", "Tim" + "Cook"
            if (previous.isUpperCase() && next.isLowerCase() && chunk.length >= 2) {
                return false
            }
            if (!previous.isLetterOrDigit() || !next.isLetterOrDigit()) return false

            // BPE sub-word continuation — keep glued (e.g. "mathematic" + "ian", "matem" + "ático")
            if (isBpeSuffixContinuation(previous, chunk)) return false

            // Whole next word — insert space (cumulative "including" + "developing", multi-part tokens)
            if (allowWordSeparation || isLikelyNewWord(chunk)) return true

            return false
        }

        /** True when [chunk] continues the previous token rather than starting a new word. */
        private fun isBpeSuffixContinuation(previous: Char, chunk: String): Boolean {
            if (!previous.isLetter() || !chunk.all { it.isLetter() }) return false
            val lower = chunk.lowercase()
            if (lower in BPE_SUFFIX_FRAGMENTS) return true
            if (chunk.length <= 4 && chunk.first().isLowerCase() && previous.isLowerCase() &&
                !isLikelyStandaloneWord(chunk)
            ) {
                return true
            }
            return false
        }

        /** True when [chunk] is a standalone word that should be spaced from the prior token. */
        private fun isLikelyNewWord(chunk: String): Boolean {
            if (chunk.length < 4) return false
            val lower = chunk.lowercase()
            if (lower in STANDALONE_SHORT_WORDS) return true
            if (lower in COMMON_WORD_STARTERS) return true
            // Longer lowercase deltas in cumulative streams are usually the next full word.
            return chunk.length >= 5 && chunk.first().isLowerCase()
        }

        private fun isLikelyStandaloneWord(chunk: String): Boolean =
            chunk.lowercase() in STANDALONE_SHORT_WORDS

        private fun isSingleLetterArticle(ch: Char): Boolean =
            ch.uppercaseChar() in SINGLE_LETTER_ARTICLES

        private fun resetEmissionState() {
            seenContentParts = 0
            lastCumulativeText = ""
            lastEmittedChar = null
        }
    }

    /** Higher score = better-formed text (penalize single-letter fragments and glued words). */
    internal fun textQualityScore(text: String): Int {
        if (text.isEmpty()) return Int.MIN_VALUE
        var score = text.length
        val fragmented = Regex("""(?<=\s)\p{L}{1,2}(?=\s)""")
        score -= fragmented.findAll(text).count() * 8
        val gluedCaps = Regex("""[\p{Ll}][\p{Lu}]""")
        score -= gluedCaps.findAll(text).count() * 6
        val missingSpaces = Regex("""[\p{Ll}]{5,}[\p{Lu}]""")
        score -= missingSpaces.findAll(text).count() * 10
        return score
    }

    private fun maybeSanitizeLatex(text: String): String =
        if (text.contains('\\') || text.contains("$$") ||
            text.contains("""\frac""") || text.contains("""\sqrt""") ||
            text.contains("""\[""") || text.contains("""\(""")
        ) {
            PlainTextResponseSanitizer.sanitizePartial(text)
        } else {
            text
        }

    private val SINGLE_LETTER_ARTICLES = setOf('A', 'O', 'E', 'I')

    private val STANDALONE_SHORT_WORDS = setOf(
        "a", "an", "as", "at", "be", "by", "do", "go", "he", "if", "in", "is", "it",
        "me", "my", "no", "of", "on", "or", "so", "to", "up", "us", "we",
        "and", "are", "but", "can", "did", "for", "had", "has", "her", "him", "his",
        "how", "its", "let", "may", "new", "not", "now", "old", "one", "our", "out",
        "own", "say", "she", "the", "too", "two", "use", "was", "way", "who", "why",
        "you", "all", "any", "get", "man", "men", "put", "see", "set", "try",
        "era", "foi", "que", "com", "das", "dos", "uma", "uns",
        "o", "a", "e", "as", "os", "de", "em", "na", "no", "se",
        "during", "model", "known", "views", "built", "best", "full",
    )

    /** BPE tails that must stay glued to the preceding stem. */
    private val BPE_SUFFIX_FRAGMENTS = setOf(
        // English
        "ian", "ing", "ion", "ent", "ant", "est", "ful", "ous", "ive", "ity",
        "ism", "ist", "ize", "ise", "able", "ment", "ness", "less", "ward", "wise",
        "ical", "tics", "tion", "sion", "ence", "ance", "ally", "edly", "ting",
        "ted", "ter", "ers", "ors", "ies", "ied", "ily", "ily", "ous", "ive",
        "tical", "ology", "ical", "eous", "uous", "built",
        // Portuguese
        "ção", "coes", "ções", "ado", "ada", "ido", "ida", "ivo", "iva",
        "ático", "atica", "adores", "adora", "mente", "ismo", "ista", "istas",
        "amento", "imento", "ncia", "ncia", "ável", "avel", "ível", "ivel",
        "ário", "aria", "ório", "oria", "eiro", "eira",
    )

    /** Common word-initial fragments that indicate a new word, not a BPE suffix. */
    private val COMMON_WORD_STARTERS = setOf(
        "developing", "development", "theoretical", "progressive", "significant",
        "precursor", "computers", "computer", "including", "efforts", "improve",
        "design", "lifetime", "modern", "british", "scientist", "mathematician",
        "conhecido", "criador", "computadores", "computação", "cientista",
    )
}
