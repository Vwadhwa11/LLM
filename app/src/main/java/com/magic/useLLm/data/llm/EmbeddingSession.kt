package com.magic.useLLm.data.llm

import com.magic.useLLm.data.platform.LlmLogger
import com.magic.useLLm.domain.service.MobilePerformanceConfig
import com.magic.useLLm.domain.service.TokenChunker
import android.util.Log
import com.magic.useLLm.domain.repository.EmbeddingModelRepository
import com.magic.useLLm.data.local.rag.EmbeddingVectorUtils
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.Tensor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lazy LiteRT/TFLite session for multilingual-e5-small embeddings.
 * Call [close] before LLM generation to reduce peak RAM.
 */
class EmbeddingSession(
    private val repository: EmbeddingModelRepository,
) {
    private var interpreter: Interpreter? = null
    private var tokenizer: E5Tokenizer? = null
    private val loaded = AtomicBoolean(false)

    @Synchronized
    fun ensureLoaded() {
        if (interpreter != null) return
        val modelPath = repository.tfliteFile()
        val tokenizerPath = repository.tokenizerFile()
        require(modelPath.exists() && tokenizerPath.exists()) {
            "Embedding model not downloaded. Download multilingual-e5-small first."
        }

        try {
            val options = Interpreter.Options().apply {
                setNumThreads(MobilePerformanceConfig.EMBEDDING_INTERPRETER_THREADS)
            }
            interpreter = Interpreter(modelPath, options)
            tokenizer = E5Tokenizer(tokenizerPath)
            loaded.set(true)
            Log.i(TAG, "multilingual-e5-small loaded")
        } catch (e: Exception) {
            throw EmbeddingLoadException(
                "Could not load multilingual-e5-small. Try freeing RAM or restarting the app.",
                e,
            )
        }
    }

    fun embedDocument(text: String, title: String): FloatArray {
        val safeText = TokenChunker.clampForEmbedding(text)
        val safeTitle = title.trim().ifBlank { "none" }
        val passage = "passage: $safeTitle\n$safeText"
        return embed(passage)
    }

    fun embedQuery(text: String): FloatArray {
        val query = "query: ${TokenChunker.clampForEmbedding(text)}"
        return embed(query)
    }

    @Synchronized
    private fun embed(text: String): FloatArray {
        val model = interpreter ?: error("Embedding model not loaded")
        val tok = tokenizer ?: error("Tokenizer not loaded")
        val encoded = tok.encode(text, E5Tokenizer.MAX_SEQ_LEN)

        val inputIdsBuffer = tensorBuffer(model.getInputTensor(0), encoded.inputIds)
        val attentionMaskBuffer = tensorBuffer(model.getInputTensor(1), encoded.attentionMask)
        val outputBuffer = ByteBuffer.allocateDirect(repository.model.embeddingDim * 4)
            .order(ByteOrder.nativeOrder())

        val inputs = arrayOf<Any>(inputIdsBuffer, attentionMaskBuffer)
        val outputs = mapOf(0 to outputBuffer)
        try {
            model.runForMultipleInputsOutputs(inputs, outputs)
        } catch (e: Exception) {
            throw EmbeddingLoadException("Embedding inference failed: ${e.message}", e)
        }

        outputBuffer.rewind()
        val vector = FloatArray(repository.model.embeddingDim) { outputBuffer.getFloat() }
        return EmbeddingVectorUtils.l2Normalize(vector)
    }

    private fun tensorBuffer(tensor: Tensor, values: LongArray): ByteBuffer {
        val seqLen = values.size
        return when (tensor.dataType()) {
            DataType.INT64 -> {
                val buffer = ByteBuffer.allocateDirect(seqLen * 8).order(ByteOrder.nativeOrder())
                for (value in values) buffer.putLong(value)
                buffer.rewind()
                buffer
            }
            DataType.INT32, DataType.UINT8 -> {
                val buffer = ByteBuffer.allocateDirect(seqLen * 4).order(ByteOrder.nativeOrder())
                for (value in values) buffer.putInt(value.toInt())
                buffer.rewind()
                buffer
            }
            else -> error("Unsupported embedding input type: ${tensor.dataType()}")
        }
    }

    @Synchronized
    fun close() {
        interpreter?.close()
        interpreter = null
        tokenizer = null
        loaded.set(false)
    }

    fun isLoaded(): Boolean = loaded.get()

    companion object {
        private const val TAG = "EmbeddingSession"
    }
}

class EmbeddingLoadException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
