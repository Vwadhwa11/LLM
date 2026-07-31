package com.magic.useLLm.data.llm

import com.magic.useLLm.domain.model.LlmStreamChunk
private const val THINK_OPEN = "<" + "think" + ">"
private const val THINK_CLOSE = "</" + "think" + ">"

/**
 * Splits Qwen3 streamed output into reasoning (inside thinking tags) and final answer.
 * Emits partial text as it arrives so the UI can update while generating.
 */
class ThinkingStreamSplitter {

    private val buffer = StringBuilder()
    private var insideThinking = false

    fun consume(chunk: String): LlmStreamChunk {
        if (chunk.isNotEmpty()) {
            buffer.append(chunk)
        }
        return drain()
    }

    fun flush(): LlmStreamChunk {
        val chunk = drain(flushRemainder = true)
        buffer.clear()
        insideThinking = false
        return chunk
    }

    private fun drain(flushRemainder: Boolean = false): LlmStreamChunk {
        val thinking = StringBuilder()
        val answer = StringBuilder()

        while (buffer.isNotEmpty()) {
            if (!insideThinking) {
                val openIndex = TagPatterns.findEarliestOpenTag(buffer.toString())
                if (openIndex < 0) {
                    emitSafePrefix(buffer, answer, TagPatterns.OPEN_TAGS, flushRemainder)
                    break
                }
                if (openIndex > 0) {
                    val slice = buffer.substring(0, openIndex)
                    answer.append(slice)
                    buffer.delete(0, openIndex)
                    continue
                }
                val openTag = TagPatterns.openTagAt(buffer.toString(), 0) ?: break
                buffer.delete(0, openTag.length)
                insideThinking = true
            } else {
                val closeIndex = TagPatterns.findCloseTagAfterOpen(buffer.toString(), 0)
                if (closeIndex < 0) {
                    emitSafePrefix(buffer, thinking, TagPatterns.CLOSE_TAGS, flushRemainder)
                    break
                }
                if (closeIndex > 0) {
                    thinking.append(buffer.substring(0, closeIndex))
                    buffer.delete(0, closeIndex)
                }
                val closeTag = TagPatterns.closeTagAt(buffer.toString(), closeIndex) ?: break
                buffer.delete(closeIndex, closeIndex + closeTag.length)
                insideThinking = false
            }
        }

        return LlmStreamChunk(
            thinkingText = thinking.toString(),
            answerText = answer.toString(),
        )
    }

    /** Emit buffer text but keep a suffix that might be the start of a tag. */
    private fun emitSafePrefix(
        buffer: StringBuilder,
        out: StringBuilder,
        tags: List<String>,
        flushRemainder: Boolean,
    ) {
        val text = buffer.toString()
        if (text.isEmpty()) return
        if (flushRemainder) {
            out.append(text)
            buffer.clear()
            return
        }
        val safeLen = TagPatterns.safePrefixLength(text, tags)
        if (safeLen > 0) {
            out.append(text.substring(0, safeLen))
            buffer.delete(0, safeLen)
        }
    }

    private object TagPatterns {
        val OPEN_TAGS = listOf(
            "<think>",
            "<|redacted_thinking|>",
            "<|think|>",
            THINK_OPEN,
        )

        val CLOSE_TAGS = listOf(
            "</think>",
            "<|/redacted_thinking|>",
            "<|channel|>",
            THINK_CLOSE,
        )

        fun safePrefixLength(text: String, tags: List<String>): Int {
            if (text.isEmpty()) return 0
            var holdBack = 0
            for (tag in tags) {
                for (prefixLen in tag.length - 1 downTo 1) {
                    val prefix = tag.substring(0, prefixLen)
                    if (text.endsWith(prefix, ignoreCase = true)) {
                        holdBack = maxOf(holdBack, prefixLen)
                    }
                }
            }
            return (text.length - holdBack).coerceAtLeast(0)
        }

        fun findEarliestOpenTag(text: String): Int {
            var earliest = -1
            for (tag in OPEN_TAGS) {
                val index = text.indexOf(tag, ignoreCase = true)
                if (index >= 0 && (earliest < 0 || index < earliest)) {
                    earliest = index
                }
            }
            return earliest
        }

        fun openTagAt(text: String, index: Int): String? {
            for (tag in OPEN_TAGS) {
                if (text.regionMatches(index, tag, 0, tag.length, ignoreCase = true)) {
                    return tag
                }
            }
            return null
        }

        fun findCloseTagAfterOpen(text: String, searchFrom: Int): Int {
            var earliest = -1
            for (tag in CLOSE_TAGS) {
                val index = text.indexOf(tag, searchFrom, ignoreCase = true)
                if (index >= 0 && (earliest < 0 || index < earliest)) {
                    earliest = index
                }
            }
            return earliest
        }

        fun closeTagAt(text: String, index: Int): String? {
            for (tag in CLOSE_TAGS) {
                if (text.regionMatches(index, tag, 0, tag.length, ignoreCase = true)) {
                    return tag
                }
            }
            return null
        }
    }
}
