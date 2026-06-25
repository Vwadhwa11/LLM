package com.magic.useLLm.data.repository

import android.content.Context
import com.magic.useLLm.domain.model.EmbeddingModelCatalog
import com.magic.useLLm.domain.repository.EmbeddingModelRepository
import java.io.File

class EmbeddingModelRepositoryImpl(private val context: Context) : EmbeddingModelRepository {

    private val modelsDir: File
        get() = File(context.filesDir, "embedding_models").also { it.mkdirs() }

    override val model = EmbeddingModelCatalog.default

    override fun tfliteFile(): File = File(modelsDir, model.tfliteFilename)

    override fun tokenizerFile(): File = File(modelsDir, model.tokenizerFilename)

    override fun tempFile(filename: String): File = File(modelsDir, "$filename.download")

    override fun isDownloaded(): Boolean {
        val tflite = tfliteFile()
        val tokenizer = tokenizerFile()
        return tflite.exists() && tflite.length() > 0 &&
            tokenizer.exists() && tokenizer.length() > 0
    }

    override fun deleteTempDownloads() {
        tempFile(model.tfliteFilename).delete()
        tempFile(model.tokenizerFilename).delete()
    }

    override fun freeStorageBytes(): Long = modelsDir.usableSpace
}
