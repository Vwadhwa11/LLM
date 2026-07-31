package com.magic.useLLm.data.repository

import android.content.Context
import com.magic.useLLm.data.local.rag.ChatMessageEntity
import com.magic.useLLm.data.local.rag.RagDatabase
import com.magic.useLLm.domain.model.ChatMessage
import com.magic.useLLm.domain.model.MessageRole
import com.magic.useLLm.domain.repository.ChatMessageRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ChatMessageRepositoryImpl(context: Context) : ChatMessageRepository {

    private val dao = RagDatabase.get(context).ragDao()

    override suspend fun loadMessages(conversationId: String): List<ChatMessage> = withContext(Dispatchers.IO) {
        dao.getMessagesForConversation(conversationId).map { entity ->
            ChatMessage(
                id = entity.id,
                role = if (entity.role == MessageRole.User.name) MessageRole.User else MessageRole.Assistant,
                text = entity.text,
                thinkingText = entity.thinkingText,
            )
        }.sortedBy { it.id }
    }

    override suspend fun saveMessage(
        message: ChatMessage,
        conversationId: String,
        timestamp: Long?,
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

    override suspend fun updateMessage(message: ChatMessage, conversationId: String) =
        saveMessage(message, conversationId)

    override suspend fun clearConversation(conversationId: String) = withContext(Dispatchers.IO) {
        dao.deleteMessagesForConversation(conversationId)
    }

    override suspend fun messageCount(conversationId: String): Int = withContext(Dispatchers.IO) {
        dao.chatMessageCountForConversation(conversationId)
    }

    override suspend fun maxMessageId(): Long = withContext(Dispatchers.IO) {
        dao.maxChatMessageId()
    }
}
