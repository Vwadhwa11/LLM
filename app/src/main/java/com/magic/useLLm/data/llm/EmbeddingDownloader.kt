package com.magic.useLLm.data.llm

import com.magic.useLLm.domain.model.EmbeddingModelCatalog
import com.magic.useLLm.BuildConfig
import com.magic.useLLm.domain.model.ChatDefaults
import com.magic.useLLm.domain.repository.EmbeddingModelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class EmbeddingDownloader(
    private val repository: EmbeddingModelRepository,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .writeTimeout(5, TimeUnit.MINUTES)
        .build(),
) {

    fun download(): Flow<DownloadProgress> = flow {
        val token = BuildConfig.HF_TOKEN.trim()
        if (token.isEmpty()) {
            throw IOException(
                "HF_TOKEN is missing. Add HF_TOKEN=hf_... to local.properties and rebuild.",
            )
        }

        val model = repository.model
        repository.deleteTempDownloads()

        var totalBytesRead = 0L
        var totalBytesExpected = 0L

        val files = listOf(
            DownloadFile(model.tfliteFilename, model.hfRepoId, repository.tfliteFile()),
            DownloadFile(model.tokenizerFilename, model.tokenizerRepoId, repository.tokenizerFile()),
        )

        for (file in files) {
            val temp = repository.tempFile(file.filename)
            temp.parentFile?.mkdirs()
            if (temp.exists()) temp.delete()

            val request = Request.Builder()
                .url(model.fileUrl(file.filename, file.repoId))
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
                        401, 403 ->
                            "Accept the embedding model license on Hugging Face (same account as HF_TOKEN): $licenseLinks"
                        else -> ""
                    }
                    throw IOException(
                        "Embedding download failed (${response.code}): ${response.message}. $hint",
                    )
                }

                val body = response.body
                    ?: throw IOException("Embedding download failed: empty body for ${file.filename}")

                val fileTotal = body.contentLength().takeIf { it > 0 } ?: 0L
                if (fileTotal > 0) totalBytesExpected += fileTotal
                var fileBytesRead = 0L

                body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            fileBytesRead += read
                            totalBytesRead += read
                            emit(
                                DownloadProgress(
                                    bytesRead = totalBytesRead,
                                    totalBytes = totalBytesExpected.takeIf { it > 0 },
                                ),
                            )
                        }
                    }
                }

                if (!temp.exists() || temp.length() == 0L) {
                    temp.delete()
                    throw IOException("Embedding download failed: no data for ${file.filename}")
                }

                if (file.destination.exists()) file.destination.delete()
                if (!temp.renameTo(file.destination)) {
                    temp.copyTo(file.destination, overwrite = true)
                    temp.delete()
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private data class DownloadFile(
        val filename: String,
        val repoId: String,
        val destination: File,
    )
}
