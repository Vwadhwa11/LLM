package com.magic.useLLm.data

import android.content.Context
import java.io.File

class EmbeddingModelRepository(private val context: Context) {

    private val modelsDir: File
        get() = File(context.filesDir, "embedding_models").also { it.mkdirs() }

    val model: EmbeddingModel = EmbeddingModelCatalog.default

    fun tfliteFile(): File = File(modelsDir, model.tfliteFilename)

    fun tokenizerFile(): File = File(modelsDir, model.tokenizerFilename)

    fun tempFile(filename: String): File = File(modelsDir, "$filename.download")

    fun isDownloaded(): Boolean {
        val tflite = tfliteFile()
        val tokenizer = tokenizerFile()
        return tflite.exists() && tflite.length() > 0 &&
            tokenizer.exists() && tokenizer.length() > 0
    }

    fun deleteTempDownloads() {
        tempFile(model.tfliteFilename).delete()
        tempFile(model.tokenizerFilename).delete()
    }

    fun freeStorageBytes(): Long = modelsDir.usableSpace
}
