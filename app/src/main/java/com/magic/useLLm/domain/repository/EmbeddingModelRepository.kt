package com.magic.useLLm.domain.repository

import com.magic.useLLm.domain.model.EmbeddingModel
import com.magic.useLLm.domain.model.UserProfile
import java.io.File

interface EmbeddingModelRepository {
    val model: EmbeddingModel
    fun tfliteFile(): File
    fun tokenizerFile(): File
    fun tempFile(filename: String): File
    fun isDownloaded(): Boolean
    fun deleteTempDownloads()
    fun freeStorageBytes(): Long
}

interface UserProfileRepository {
    suspend fun getProfile(): UserProfile
    suspend fun saveProfile(profile: UserProfile)
}
