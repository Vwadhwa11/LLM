package com.magic.useLLm.data

import android.content.Context
import com.magic.useLLm.LocalLlmModel
import java.io.File

class ModelRepository(
    private val context: Context,
    private val modelPreferences: ModelPreferences,
) {

    private val modelsDir: File
        get() = File(context.filesDir, "models").also { it.mkdirs() }

    val selectedModel: LocalLlmModel
        get() = modelPreferences.getSelectedModel()

    /** Filename to download for this device tier (compact on ≤6 GB when available). */
    fun preferredDownloadFilename(model: LocalLlmModel = selectedModel): String {
        val compact = model.compactModelFilename
        if (compact != null && DeviceMemoryGuard.memoryTier(context).usesCompactArtifact) {
            return compact
        }
        return model.modelFilename
    }

    /** Best on-disk file for inference — compact if present, else full weights. */
    fun resolvedModelFilename(model: LocalLlmModel = selectedModel): String {
        val compact = model.compactModelFilename
        if (compact != null && DeviceMemoryGuard.memoryTier(context).usesCompactArtifact) {
            val compactFile = File(modelsDir, compact)
            if (compactFile.exists() && compactFile.length() > 0L) {
                return compact
            }
        }
        val fullFile = File(modelsDir, model.modelFilename)
        if (fullFile.exists() && fullFile.length() > 0L) {
            return model.modelFilename
        }
        return preferredDownloadFilename(model)
    }

    fun modelFile(model: LocalLlmModel = selectedModel): File {
        val resolved = File(modelsDir, resolvedModelFilename(model))
        if (resolved.exists() && resolved.length() > 0L) return resolved
        val full = File(modelsDir, model.modelFilename)
        if (full.exists() && full.length() > 0L) return full
        model.compactModelFilename?.let { compactName ->
            val compact = File(modelsDir, compactName)
            if (compact.exists() && compact.length() > 0L) return compact
        }
        return resolved
    }

    fun fileForFilename(filename: String): File = File(modelsDir, filename)

    fun tempFile(model: LocalLlmModel = selectedModel, filename: String? = null): File {
        val name = filename ?: preferredDownloadFilename(model)
        return File(modelsDir, "$name.download")
    }

    fun isModelDownloaded(model: LocalLlmModel = selectedModel): Boolean {
        val resolved = resolvedModelFilename(model)
        val file = File(modelsDir, resolved)
        if (file.exists() && file.length() > 0L) return true
        if (resolved != model.modelFilename) {
            val fallback = File(modelsDir, model.modelFilename)
            return fallback.exists() && fallback.length() > 0L
        }
        return false
    }

    fun isFilenameDownloaded(filename: String): Boolean {
        val file = File(modelsDir, filename)
        return file.exists() && file.length() > 0L
    }

    /** Removes stale partial downloads from failed attempts. */
    fun deleteTempDownload(model: LocalLlmModel = selectedModel) {
        tempFile(model).delete()
        model.compactModelFilename?.let { tempFile(model, it).delete() }
        tempFile(model, model.modelFilename).delete()
    }

    fun deleteModel(model: LocalLlmModel = selectedModel) {
        File(modelsDir, model.modelFilename).delete()
        model.compactModelFilename?.let { File(modelsDir, it).delete() }
        deleteTempDownload(model)
    }

    fun freeStorageBytes(): Long = modelsDir.usableSpace
}
