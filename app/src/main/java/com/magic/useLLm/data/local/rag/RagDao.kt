package com.magic.useLLm.data.local.rag

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface RagDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: RagDocumentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChunks(chunks: List<RagChunkEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEmbeddings(embeddings: List<RagEmbeddingEntity>)

    @Query("SELECT * FROM rag_documents WHERE id = :id")
    suspend fun getDocument(id: String): RagDocumentEntity?

    @Query("SELECT * FROM rag_documents WHERE sourceType = :sourceType ORDER BY updatedAt DESC")
    suspend fun getDocumentsBySource(sourceType: String): List<RagDocumentEntity>

    @Query("SELECT * FROM rag_documents WHERE sourceType = :sourceType ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun getDocumentsBySourceLimited(sourceType: String, limit: Int): List<RagDocumentEntity>

    @Query("SELECT COUNT(*) FROM rag_documents")
    suspend fun documentCount(): Int

    @Query("SELECT COUNT(*) FROM rag_chunks")
    suspend fun chunkCount(): Int

    @Query(
        """
        SELECT COUNT(*) FROM rag_chunks c
        INNER JOIN rag_documents d ON d.id = c.documentId
        WHERE d.sourceType = :sourceType
        """,
    )
    suspend fun chunkCountBySource(sourceType: String): Int

    @Query("DELETE FROM rag_documents WHERE sourceType != :sourceType")
    suspend fun deleteDocumentsNotOfSource(sourceType: String)

    @Query("DELETE FROM rag_documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    @Query("DELETE FROM rag_chunks WHERE documentId = :documentId")
    suspend fun deleteChunksForDocument(documentId: String)

    @Query(
        """
        DELETE FROM rag_embeddings
        WHERE chunkId IN (SELECT id FROM rag_chunks WHERE documentId = :documentId)
        """,
    )
    suspend fun deleteEmbeddingsForDocument(documentId: String)

    @Transaction
    suspend fun replaceDocumentChunks(
        document: RagDocumentEntity,
        chunks: List<RagChunkEntity>,
        embeddings: List<RagEmbeddingEntity>,
    ) {
        deleteEmbeddingsForDocument(document.id)
        deleteChunksForDocument(document.id)
        insertDocument(document)
        if (chunks.isNotEmpty()) {
            insertChunks(chunks)
            insertEmbeddings(embeddings)
        }
    }

    @Query(
        """
        SELECT c.id AS chunkId, c.documentId, d.title, c.text, e.embedding, e.dim,
               d.subject, d.chapter, d.grade, e.embeddingModelId, d.sourceType
        FROM rag_chunks c
        INNER JOIN rag_documents d ON d.id = c.documentId
        INNER JOIN rag_embeddings e ON e.chunkId = c.id
        WHERE e.embeddingModelId = :modelId AND d.sourceType = :sourceType
        """,
    )
    suspend fun getChunksWithEmbeddingsForSource(
        modelId: String,
        sourceType: String,
    ): List<ChunkEmbeddingRow>

    @Query("DELETE FROM rag_embeddings WHERE embeddingModelId != :modelId OR dim != :expectedDim")
    suspend fun deleteStaleEmbeddings(modelId: String, expectedDim: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessageEntity)

    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId ORDER BY id ASC")
    suspend fun getMessagesForConversation(conversationId: String): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE id = :id LIMIT 1")
    suspend fun getChatMessageById(id: Long): ChatMessageEntity?

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    suspend fun getAllChatMessages(): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentChatMessages(limit: Int): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE conversationId = :conversationId")
    suspend fun deleteMessagesForConversation(conversationId: String)

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatMessages()

    @Query("SELECT COUNT(*) FROM chat_messages WHERE conversationId = :conversationId")
    suspend fun chatMessageCountForConversation(conversationId: String): Int

    @Query("SELECT COUNT(*) FROM chat_messages")
    suspend fun chatMessageCount(): Int

    @Query("SELECT COALESCE(MAX(id), 0) FROM chat_messages")
    suspend fun maxChatMessageId(): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversation(conversation: ConversationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun updateConversation(conversation: ConversationEntity)

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun getConversation(id: String): ConversationEntity?

    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    suspend fun getAllConversations(): List<ConversationEntity>

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query(
        """
        SELECT c.id, c.title, c.updatedAt,
            (SELECT COUNT(*) FROM chat_messages m WHERE m.conversationId = c.id) AS messageCount,
            (SELECT text FROM chat_messages m WHERE m.conversationId = c.id ORDER BY timestamp DESC LIMIT 1) AS preview
        FROM conversations c
        WHERE (SELECT COUNT(*) FROM chat_messages m WHERE m.conversationId = c.id) > 0
        ORDER BY c.updatedAt DESC
        """,
    )
    suspend fun getConversationSummaries(): List<ConversationSummaryRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfileField(field: UserProfileEntity)

    @Query("SELECT * FROM user_profile")
    suspend fun getAllProfileFields(): List<UserProfileEntity>

    @Query("DELETE FROM user_profile WHERE `key` = :key")
    suspend fun deleteProfileField(key: String)
}

data class ChunkEmbeddingRow(
    val chunkId: String,
    val documentId: String,
    val title: String,
    val text: String,
    val embedding: ByteArray,
    val dim: Int,
    val subject: String,
    val chapter: String,
    val grade: String,
    val embeddingModelId: String,
    val sourceType: String,
)

data class ConversationSummaryRow(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messageCount: Int,
    val preview: String?,
)
