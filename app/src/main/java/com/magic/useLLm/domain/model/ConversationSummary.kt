package com.magic.useLLm.domain.model

data class ConversationSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messageCount: Int,
    val preview: String,
)
