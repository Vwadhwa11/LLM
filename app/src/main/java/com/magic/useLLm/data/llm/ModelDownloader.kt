package com.magic.useLLm.data.llm

import com.magic.useLLm.data.platform.LlmLogger
import com.magic.useLLm.BuildConfig
import com.magic.useLLm.domain.model.ChatDefaults
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.repository.ModelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

data class DownloadProgress(
    val bytesRead: Long,
    val totalBytes: Long?,
)

class ModelDownloader(
    private val repository: ModelRepository,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .writeTimeout(5, TimeUnit.MINUTES)
        .build(),
) {

    fun download(model: LocalLlmModel = repository.selectedModel): Flow<DownloadProgress> = flow {
        val token = BuildConfig.HF_TOKEN.trim()
        if (token.isEmpty()) {
            throw IOException(
                "HF_TOKEN is missing. Add HF_TOKEN=hf_... to local.properties and rebuild.",
            )
        }

        val preferredFilename = repository.preferredDownloadFilename(model)
        val fallbackFilename = if (preferredFilename != model.modelFilename) {
            model.modelFilename
        } else {
            null
        }

        var lastError: IOException? = null
        for (filename in listOfNotNull(preferredFilename, fallbackFilename).distinct()) {
            try {
                downloadToFile(model, filename, token) { progress ->
                    emit(progress)
                }
                lastError = null
                break
            } catch (e: IOException) {
                lastError = e
                repository.tempFile(model, filename).delete()
                if (filename == preferredFilename && fallbackFilename != null) {
                    LlmLogger.w(
                        "Compact model $filename unavailable (${e.message}); " +
                            "falling back to ${model.modelFilename}",
                    )
                }
            }
        }
        if (lastError != null) {
            throw lastError
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun kotlinx.coroutines.flow.FlowCollector<DownloadProgress>.downloadToFile(
        model: LocalLlmModel,
        filename: String,
        token: String,
        onProgress: suspend (DownloadProgress) -> Unit,
    ) {
        val destination = repository.fileForFilename(filename)
        val temp = repository.tempFile(model, filename)
        temp.parentFile?.mkdirs()
        if (temp.exists()) {
            temp.delete()
        }

        val request = Request.Builder()
            .url(model.downloadUrl(filename))
            .header("Authorization", "Bearer $token")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val licenseLinks = model.licenseRepoIds
                    .mapIndexed { index, repoId ->
                        "${index + 1}) ${ChatDefaults.huggingFaceRepoUrl(repoId)}"
                    }
                    .joinToString(" ")
                val hint = when (response.code) {
                    401, 403 -> """
                        Accept the model license on Hugging Face (same account as HF_TOKEN):
                        $licenseLinks
                        Then rebuild the app.
                    """.trimIndent().replace("\n", " ")
                    else -> ""
                }
                throw IOException("Download failed (${response.code}): ${response.message}.$hint")
            }

            val body = response.body
                ?: throw IOException("Download failed: empty response body")

            val totalBytes = body.contentLength().takeIf { it > 0 }
            var bytesRead = 0L

            body.byteStream().use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        bytesRead += read
                        onProgress(DownloadProgress(bytesRead = bytesRead, totalBytes = totalBytes))
                    }
                }
            }

            if (!temp.exists() || temp.length() == 0L) {
                temp.delete()
                throw IOException("Download failed: no data written to ${temp.name}")
            }

            if (destination.exists()) {
                destination.delete()
            }
            if (!temp.renameTo(destination)) {
                temp.copyTo(destination, overwrite = true)
                temp.delete()
            }
        }
    }
}
