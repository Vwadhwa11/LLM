package com.magic.useLLm.domain.service

/**
 * Strips chat-role prefixes the model sometimes copies from the history block.
 */
object AssistantResponseSanitizer {

    private val LEADING_LABEL = Regex("""^(?i)(Assistant|Student|User)\s*:\s*""")
    private val CONTROL_TOKEN = Regex("""<\|[^|>]+\|>""")

    fun stripLeadingLabel(text: String): String =
        stripControlTokens(LEADING_LABEL.replaceFirst(text, ""))

    fun stripControlTokens(text: String): String =
        CONTROL_TOKEN.replace(text, "")

    /** Buffers early stream chunks until a leading label can be removed or ruled out. */
    class Streaming {
        private val pending = StringBuilder()
        private var resolved = false

        fun take(chunk: String): String {
            if (resolved || chunk.isEmpty()) {
                return if (resolved) stripControlTokens(chunk) else ""
            }
            pending.append(chunk)
            val text = pending.toString()
            val match = LEADING_LABEL.find(text)
            if (match != null) {
                resolved = true
                val rest = text.substring(match.range.last + 1)
                pending.clear()
                return stripControlTokens(rest)
            }
            if (!mightBeLeadingLabel(text)) {
                resolved = true
                val out = pending.toString()
                pending.clear()
                return stripControlTokens(out)
            }
            return ""
        }

        fun flush(): String {
            if (resolved) return ""
            resolved = true
            val text = pending.toString()
            pending.clear()
            return stripLeadingLabel(text)
        }

        /**
         * Only hold bytes while the stream could still be an "Assistant:" / "Student:" prefix.
         * Single letters like "A" must pass through immediately (fixes empty answers).
         */
        private fun mightBeLeadingLabel(text: String): Boolean {
            if (text.length >= 14) return false
            val lower = text.lowercase()
            val labels = listOf("assistant", "student", "user")
            if (labels.any { lower.startsWith(it) && lower.length <= it.length + 2 }) {
                return true
            }
            return labels.any { label -> label.startsWith(lower) && lower.length >= 2 }
        }
    }
}
