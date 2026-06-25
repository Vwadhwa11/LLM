package com.magic.useLLm.data.repository

import android.content.Context
import com.magic.useLLm.domain.service.ConversationTitleBuilder
import com.magic.useLLm.data.local.rag.ConversationEntity
import com.magic.useLLm.data.local.rag.RagDatabase
import com.magic.useLLm.domain.model.Conversation
import com.magic.useLLm.domain.model.ConversationSummary
import com.magic.useLLm.domain.repository.ChatConversationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class ChatConversationRepositoryImpl(context: Context) : ChatConversationRepository {

    private val dao = RagDatabase.get(context).ragDao()

    override suspend fun create(title: String): Conversation = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val entity = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = title,
            createdAt = now,
            updatedAt = now,
        )
        dao.insertConversation(entity)
        entity.toDomain()
    }

    override suspend fun get(id: String): Conversation? = withContext(Dispatchers.IO) {
        dao.getConversation(id)?.toDomain()
    }

    override suspend fun listSummaries(): List<ConversationSummary> = withContext(Dispatchers.IO) {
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

    override suspend fun updateTitle(conversationId: String, title: String) = withContext(Dispatchers.IO) {
        val conversation = dao.getConversation(conversationId) ?: return@withContext
        dao.updateConversation(
            conversation.copy(
                title = title,
                updatedAt = System.currentTimeMillis(),
            ),
        )
    }

    override suspend fun touch(conversationId: String, updatedAt: Long) = withContext(Dispatchers.IO) {
        val conversation = dao.getConversation(conversationId) ?: return@withContext
        dao.updateConversation(conversation.copy(updatedAt = updatedAt))
    }

    override suspend fun delete(conversationId: String) = withContext(Dispatchers.IO) {
        dao.deleteMessagesForConversation(conversationId)
        dao.deleteConversation(conversationId)
    }

    private fun ConversationEntity.toDomain() = Conversation(
        id = id,
        title = title,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    companion object {
        val DEFAULT_TITLE: String = ConversationTitleBuilder.DEFAULT_TITLE
    }
}
