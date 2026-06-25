package com.magic.useLLm.domain.repository

import com.magic.useLLm.domain.model.RagNote

interface RagRepository {
    suspend fun isRagEnabled(): Boolean
    suspend fun setRagEnabled(enabled: Boolean)
    suspend fun getAllNotes(): List<RagNote>
    suspend fun addNote(
        title: String,
        content: String,
        subject: String = "",
        chapter: String = "",
        grade: String = "",
    ): RagNote
    suspend fun deleteNote(id: String)
    suspend fun chunkCount(): Int
    suspend fun documentCount(): Int
    suspend fun isCorpusEmpty(): Boolean
    suspend fun hasDocument(id: String): Boolean
    suspend fun getBundledContentHash(id: String): String?
    suspend fun upsertBundledNote(
        id: String,
        title: String,
        content: String,
        subject: String = "",
        chapter: String = "",
        grade: String = "",
    ): RagNote
}
