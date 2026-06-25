package com.magic.useLLm.data.local.rag

data class ChunkWithEmbedding(
    val chunkId: String,
    val documentId: String,
    val title: String,
    val text: String,
    val subject: String = "",
    val chapter: String = "",
    val grade: String = "",
    val sourceType: String = "",
    val embedding: FloatArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as ChunkWithEmbedding
        return chunkId == other.chunkId
    }

    override fun hashCode(): Int = chunkId.hashCode()
}
