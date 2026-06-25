package com.magic.useLLm.domain.repository

import com.magic.useLLm.domain.model.ChatMessage

interface ChatMessageRepository {
    suspend fun loadMessages(conversationId: String): List<ChatMessage>
    suspend fun saveMessage(message: ChatMessage, conversationId: String, timestamp: Long? = null)
    suspend fun updateMessage(message: ChatMessage, conversationId: String)
    suspend fun clearConversation(conversationId: String)
    suspend fun messageCount(conversationId: String): Int
    suspend fun maxMessageId(): Long

    companion object {
        const val MAX_INDEXED_CHAT_MESSAGES = 200
    }
}
