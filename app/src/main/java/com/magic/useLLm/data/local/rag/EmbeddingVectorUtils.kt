package com.magic.useLLm.data.local.rag

import kotlin.math.sqrt

object EmbeddingVectorUtils {
    const val EMBEDDING_DIM = 384

    fun floatArrayToBytes(values: FloatArray): ByteArray {
        val buffer = java.nio.ByteBuffer.allocate(values.size * 4)
        buffer.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        values.forEach { buffer.putFloat(it) }
        return buffer.array()
    }

    fun bytesToFloatArray(bytes: ByteArray, dim: Int = EMBEDDING_DIM): FloatArray {
        val buffer = java.nio.ByteBuffer.wrap(bytes)
        buffer.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        return FloatArray(dim) { buffer.getFloat() }
    }

    fun l2Normalize(values: FloatArray): FloatArray {
        var sum = 0f
        for (v in values) sum += v * v
        val norm = sqrt(sum)
        if (norm <= 1e-8f) return values
        return FloatArray(values.size) { values[it] / norm }
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size)
        var dot = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
        }
        return dot
    }

    fun contentHash(text: String): String =
        text.hashCode().toUInt().toString(16) + ":" + text.length
}
