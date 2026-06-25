package com.magic.useLLm.domain.repository

import com.magic.useLLm.domain.model.Conversation
import com.magic.useLLm.domain.model.ConversationSummary

interface ChatConversationRepository {
    suspend fun create(title: String = "New chat"): Conversation
    suspend fun get(id: String): Conversation?
    suspend fun listSummaries(): List<ConversationSummary>
    suspend fun updateTitle(conversationId: String, title: String)
    suspend fun touch(conversationId: String, updatedAt: Long = System.currentTimeMillis())
    suspend fun delete(conversationId: String)
}
