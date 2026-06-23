package com.magic.useLLm.data

import android.content.Context
import com.magic.useLLm.data.rag.ConversationEntity
import com.magic.useLLm.data.rag.RagDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class ChatConversationRepository(context: Context) {

    private val dao = RagDatabase.get(context).ragDao()

    suspend fun create(title: String = ConversationTitleBuilder.DEFAULT_TITLE): ConversationEntity =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val conversation = ConversationEntity(
                id = UUID.randomUUID().toString(),
                title = title,
                createdAt = now,
                updatedAt = now,
            )
            dao.insertConversation(conversation)
            conversation
        }

    suspend fun get(id: String): ConversationEntity? = withContext(Dispatchers.IO) {
        dao.getConversation(id)
    }

    suspend fun listSummaries(): List<ConversationSummary> = withContext(Dispatchers.IO) {
        dao.getConversationSummaries().map { row ->
            ConversationSummary(
                id = row.id,
                title = row.title,
                updatedAt = row.updatedAt,
                messageCount = row.messageCount,
                preview = row.preview.orEmpty(),
            )
        }
    }

    suspend fun updateTitle(conversationId: String, title: String) = withContext(Dispatchers.IO) {
        val conversation = dao.getConversation(conversationId) ?: return@withContext
        dao.updateConversation(
            conversation.copy(
                title = title,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun touch(conversationId: String, updatedAt: Long = System.currentTimeMillis()) =
        withContext(Dispatchers.IO) {
            val conversation = dao.getConversation(conversationId) ?: return@withContext
            dao.updateConversation(conversation.copy(updatedAt = updatedAt))
        }

    suspend fun delete(conversationId: String) = withContext(Dispatchers.IO) {
        dao.deleteMessagesForConversation(conversationId)
        dao.deleteConversation(conversationId)
    }
}
