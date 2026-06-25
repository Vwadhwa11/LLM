package com.magic.useLLm.data.rag

import com.magic.useLLm.data.llm.EmbeddingSession
import com.magic.useLLm.domain.service.MobilePerformanceConfig
import com.magic.useLLm.domain.service.TokenChunker
import com.magic.useLLm.domain.model.RagNote
import com.magic.useLLm.data.local.rag.EmbeddingVectorUtils
import com.magic.useLLm.data.local.rag.RagChunkEntity
import com.magic.useLLm.data.local.rag.RagDao
import com.magic.useLLm.data.local.rag.RagDocumentEntity
import com.magic.useLLm.data.local.rag.RagEmbeddingEntity
import com.magic.useLLm.data.local.rag.RagSourceType
import kotlinx.coroutines.delay

class RagIndexer(
    private val dao: RagDao,
    private val embeddingSession: EmbeddingSession,
    private val embeddingModelId: String,
    private val embeddingDim: Int,
    private val maxChunksPerDocument: Int = MobilePerformanceConfig.MAX_CHUNKS_PER_DOCUMENT,
    private val tokenChunker: TokenChunker = TokenChunker(),
) {
    suspend fun indexDocument(
        id: String,
        sourceType: RagSourceType,
        title: String,
        body: String,
        subject: String = "",
        chapter: String = "",
        grade: String = "",
        createdAt: Long = System.currentTimeMillis(),
        updatedAt: Long = System.currentTimeMillis(),
    ) {
        val trimmedBody = body.trim()
        if (trimmedBody.isEmpty() && title.trim().isEmpty()) {
            dao.deleteDocument(id)
            return
        }

        val hash = EmbeddingVectorUtils.contentHash("$title\n$trimmedBody")
        val existing = dao.getDocument(id)
        if (existing != null && existing.contentHash == hash) return

        val document = RagDocumentEntity(
            id = id,
            sourceType = sourceType.name,
            title = title.trim().ifEmpty { "Untitled" },
            body = trimmedBody,
            subject = subject.trim(),
            chapter = chapter.trim(),
            grade = grade.trim(),
            createdAt = existing?.createdAt ?: createdAt,
            updatedAt = updatedAt,
            contentHash = hash,
        )

        val textChunks = tokenChunker.chunk(document.body)
        if (textChunks.isEmpty()) {
            dao.replaceDocumentChunks(document, emptyList(), emptyList())
            return
        }

        embeddingSession.ensureLoaded()
        val chunkEntities = mutableListOf<RagChunkEntity>()
        val embeddingEntities = mutableListOf<RagEmbeddingEntity>()

        val embeddableChunks = textChunks.filter { it.text.isNotBlank() }
        if (embeddableChunks.isEmpty()) {
            dao.replaceDocumentChunks(document, emptyList(), emptyList())
            return
        }

        val chunksToEmbed = embeddableChunks.take(maxChunksPerDocument)
        chunksToEmbed.forEachIndexed { index, chunk ->
            if (index > 0) {
                delay(MobilePerformanceConfig.INDEX_CHUNK_DELAY_MS)
            }
            val chunkId = "${id}_$index"
            val vector = embeddingSession.embedDocument(chunk.text, document.title)
            chunkEntities.add(
                RagChunkEntity(
                    id = chunkId,
                    documentId = id,
                    chunkIndex = index,
                    text = chunk.text,
                    tokenCount = chunk.tokenCount,
                ),
            )
            embeddingEntities.add(
                RagEmbeddingEntity(
                    chunkId = chunkId,
                    embedding = EmbeddingVectorUtils.floatArrayToBytes(vector),
                    dim = vector.size,
                    embeddingModelId = embeddingModelId,
                ),
            )
        }

        dao.replaceDocumentChunks(document, chunkEntities, embeddingEntities)
    }

    suspend fun indexNote(note: RagNote) {
        indexDocument(
            id = note.id,
            sourceType = RagSourceType.NOTE,
            title = note.title,
            body = note.content,
            subject = note.subject,
            chapter = note.chapter,
            grade = note.grade,
            updatedAt = note.updatedAtMillis,
        )
    }

    suspend fun indexNote(noteId: String, title: String, content: String) {
        indexDocument(
            id = noteId,
            sourceType = RagSourceType.NOTE,
            title = title,
            body = content,
        )
    }

    suspend fun indexProfileDocument(profileBody: String) {
        indexDocument(
            id = PROFILE_DOCUMENT_ID,
            sourceType = RagSourceType.USER_PROFILE,
            title = "Student profile",
            body = profileBody,
        )
    }

    suspend fun indexChatMessage(
        messageId: Long,
        role: RagSourceType,
        text: String,
        timestamp: Long,
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        if (role == RagSourceType.CHAT_ASSISTANT && trimmed.length < 20) return

        indexDocument(
            id = "chat_$messageId",
            sourceType = role,
            title = if (role == RagSourceType.CHAT_USER) "Chat question" else "Chat answer",
            body = trimmed,
            createdAt = timestamp,
            updatedAt = timestamp,
        )
    }

    suspend fun deleteDocument(id: String) {
        dao.deleteDocument(id)
    }

    suspend fun reindexAllNotes(notes: List<RagNote>) {
        for (note in notes) {
            indexNote(note)
        }
    }

    suspend fun purgeStaleEmbeddings() {
        dao.deleteStaleEmbeddings(embeddingModelId, embeddingDim)
    }

    suspend fun purgeNonNoteDocuments() {
        dao.deleteDocumentsNotOfSource(RagSourceType.NOTE.name)
    }

    companion object {
        const val PROFILE_DOCUMENT_ID = "user_profile_doc"
        const val MAX_DOCUMENTS = 500
        const val MAX_CHUNKS = 10_000
    }
}
