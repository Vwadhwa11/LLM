package com.magic.useLLm.data.local.rag

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "rag_documents",
    indices = [
        Index(value = ["sourceType"]),
        Index(value = ["updatedAt"]),
        Index(value = ["subject"]),
        Index(value = ["chapter"]),
    ],
)
data class RagDocumentEntity(
    @PrimaryKey val id: String,
    val sourceType: String,
    val title: String,
    val body: String,
    val subject: String = "",
    val chapter: String = "",
    val grade: String = "",
    val createdAt: Long,
    val updatedAt: Long,
    val contentHash: String,
)
