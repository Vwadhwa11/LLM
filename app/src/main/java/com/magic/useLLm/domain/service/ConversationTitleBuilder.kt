package com.magic.useLLm.domain.service

object ConversationTitleBuilder {

    const val DEFAULT_TITLE = "New chat"
    const val IMPORTED_TITLE = "Imported chat"
    private const val MAX_TITLE_LENGTH = 48

    fun fromFirstUserMessage(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return DEFAULT_TITLE
        return if (trimmed.length <= MAX_TITLE_LENGTH) {
            trimmed
        } else {
            trimmed.take(MAX_TITLE_LENGTH) + "…"
        }
    }
}
