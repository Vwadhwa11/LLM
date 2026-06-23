package com.magic.useLLm.data

import android.content.Context
import com.magic.useLLm.data.rag.ChatMessageEntity
import com.magic.useLLm.data.rag.RagDatabase
import com.magic.useLLm.viewmodel.ChatMessage
import com.magic.useLLm.viewmodel.MessageRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ChatMessageRepository(context: Context) {

    private val dao = RagDatabase.get(context).ragDao()

    suspend fun loadMessages(conversationId: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        dao.getMessagesForConversation(conversationId).map { entity ->
            ChatMessage(
                id = entity.id,
                role = if (entity.role == MessageRole.User.name) MessageRole.User else MessageRole.Assistant,
                text = entity.text,
                thinkingText = entity.thinkingText,
            )
        }.sortedBy { it.id }
    }

    suspend fun saveMessage(
        message: ChatMessage,
        conversationId: String,
        timestamp: Long? = null,
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getChatMessageById(message.id)
        val effectiveTimestamp = timestamp
            ?: existing?.timestamp
            ?: System.currentTimeMillis()
        dao.insertChatMessage(
            ChatMessageEntity(
                id = message.id,
                conversationId = conversationId,
                role = message.role.name,
                text = message.text,
                thinkingText = message.thinkingText,
                timestamp = effectiveTimestamp,
            ),
        )
    }

    suspend fun updateMessage(message: ChatMessage, conversationId: String) =
        saveMessage(message, conversationId)

    suspend fun clearConversation(conversationId: String) = withContext(Dispatchers.IO) {
        dao.deleteMessagesForConversation(conversationId)
    }

    suspend fun messageCount(conversationId: String): Int = withContext(Dispatchers.IO) {
        dao.chatMessageCountForConversation(conversationId)
    }

    suspend fun maxMessageId(): Long = withContext(Dispatchers.IO) {
        dao.maxChatMessageId()
    }

    companion object {
        const val MAX_INDEXED_CHAT_MESSAGES = 200
    }
}
