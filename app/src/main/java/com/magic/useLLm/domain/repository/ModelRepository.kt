package com.magic.useLLm.domain.repository

import com.magic.useLLm.domain.model.ChatMessage
import com.magic.useLLm.domain.model.LocalLlmModel
import java.io.File

interface ModelRepository {
    val selectedModel: LocalLlmModel
    fun preferredDownloadFilename(model: LocalLlmModel = selectedModel): String
    fun resolvedModelFilename(model: LocalLlmModel = selectedModel): String
    fun modelFile(model: LocalLlmModel = selectedModel): File
    fun fileForFilename(filename: String): File
    fun tempFile(model: LocalLlmModel = selectedModel, filename: String? = null): File
    fun isModelDownloaded(model: LocalLlmModel = selectedModel): Boolean
    fun isFilenameDownloaded(filename: String): Boolean
    fun deleteTempDownload(model: LocalLlmModel = selectedModel)
    fun deleteModel(model: LocalLlmModel = selectedModel)
    fun freeStorageBytes(): Long
}
