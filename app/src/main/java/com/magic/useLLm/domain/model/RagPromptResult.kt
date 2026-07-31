package com.magic.useLLm.domain.model

data class RagPromptResult(
    val prompt: String,
    val sourceTitles: List<String>,
    val usedRagContext: Boolean,
) {
    fun displaySourceTitles(): List<String> {
        val displayable = sourceTitles
            .map { it.trim() }
            .filter(::isDisplayableSourceTitle)
            .distinct()
        if (displayable.isNotEmpty()) return displayable
        return sourceTitles.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private fun isDisplayableSourceTitle(title: String): Boolean {
        if (title.isEmpty() || title.length > 80 || title.contains('?')) return false
        return title.contains(" — ")
    }

    companion object {
        fun withoutRag(prompt: String): RagPromptResult = RagPromptResult(
            prompt = prompt,
            sourceTitles = emptyList(),
            usedRagContext = false,
        )
    }
}
