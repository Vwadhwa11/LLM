package com.magic.useLLm.data.repository

import android.content.Context
import com.magic.useLLm.data.platform.DeviceMemoryGuard
import com.magic.useLLm.data.local.prefs.ModelPreferences
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.repository.ModelRepository
import java.io.File

class ModelRepositoryImpl(
    private val context: Context,
    private val modelPreferences: ModelPreferences,
) : ModelRepository {

    private val modelsDir: File
        get() = File(context.filesDir, "models").also { it.mkdirs() }

    override val selectedModel: LocalLlmModel
        get() = modelPreferences.getSelectedModel()

    override fun preferredDownloadFilename(model: LocalLlmModel): String {
        val compact = model.compactModelFilename
        if (compact != null && DeviceMemoryGuard.memoryTier(context).usesCompactArtifact) {
            return compact
        }
        return model.modelFilename
    }

    override fun resolvedModelFilename(model: LocalLlmModel): String {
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

    override fun modelFile(model: LocalLlmModel): File {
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

    override fun fileForFilename(filename: String): File = File(modelsDir, filename)

    override fun tempFile(model: LocalLlmModel, filename: String?): File {
        val name = filename ?: preferredDownloadFilename(model)
        return File(modelsDir, "$name.download")
    }

    override fun isModelDownloaded(model: LocalLlmModel): Boolean {
        val resolved = resolvedModelFilename(model)
        val file = File(modelsDir, resolved)
        if (file.exists() && file.length() > 0L) return true
        if (resolved != model.modelFilename) {
            val fallback = File(modelsDir, model.modelFilename)
            return fallback.exists() && fallback.length() > 0L
        }
        return false
    }

    override fun isFilenameDownloaded(filename: String): Boolean {
        val file = File(modelsDir, filename)
        return file.exists() && file.length() > 0L
    }

    override fun deleteTempDownload(model: LocalLlmModel) {
        tempFile(model).delete()
        model.compactModelFilename?.let { tempFile(model, it).delete() }
        tempFile(model, model.modelFilename).delete()
    }

    override fun deleteModel(model: LocalLlmModel) {
        File(modelsDir, model.modelFilename).delete()
        model.compactModelFilename?.let { File(modelsDir, it).delete() }
        deleteTempDownload(model)
    }

    override fun freeStorageBytes(): Long = modelsDir.usableSpace
}
