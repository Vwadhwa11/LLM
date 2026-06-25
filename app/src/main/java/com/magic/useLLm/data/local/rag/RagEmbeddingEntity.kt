package com.magic.useLLm.data.local.rag

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "rag_embeddings",
    foreignKeys = [
        ForeignKey(
            entity = RagChunkEntity::class,
            parentColumns = ["id"],
            childColumns = ["chunkId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class RagEmbeddingEntity(
    @PrimaryKey val chunkId: String,
    val embedding: ByteArray,
    val dim: Int,
    val embeddingModelId: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as RagEmbeddingEntity
        return chunkId == other.chunkId
    }

    override fun hashCode(): Int = chunkId.hashCode()
}
