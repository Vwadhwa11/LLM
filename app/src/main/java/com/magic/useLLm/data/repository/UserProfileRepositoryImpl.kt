package com.magic.useLLm.data.repository

import android.content.Context
import com.magic.useLLm.data.local.rag.RagDatabase
import com.magic.useLLm.data.local.rag.UserProfileEntity
import com.magic.useLLm.domain.model.UserProfile
import com.magic.useLLm.domain.repository.UserProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class UserProfileRepositoryImpl(context: Context) : UserProfileRepository {

    private val dao = RagDatabase.get(context).ragDao()

    override suspend fun getProfile(): UserProfile = withContext(Dispatchers.IO) {
        val fields = dao.getAllProfileFields().associate { it.key to it.value }
        UserProfile(
            studentName = fields[KEY_NAME].orEmpty(),
            grade = fields[KEY_GRADE].orEmpty(),
            subjects = fields[KEY_SUBJECTS].orEmpty(),
            locale = fields[KEY_LOCALE].orEmpty(),
        )
    }

    override suspend fun saveProfile(profile: UserProfile) = withContext(Dispatchers.IO) {
        upsert(KEY_NAME, profile.studentName)
        upsert(KEY_GRADE, profile.grade)
        upsert(KEY_SUBJECTS, profile.subjects)
        upsert(KEY_LOCALE, profile.locale)
    }

    private suspend fun upsert(key: String, value: String) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            dao.deleteProfileField(key)
        } else {
            dao.upsertProfileField(UserProfileEntity(key = key, value = trimmed))
        }
    }

    companion object {
        const val KEY_NAME = "student_name"
        const val KEY_GRADE = "grade"
        const val KEY_SUBJECTS = "subjects"
        const val KEY_LOCALE = "locale"
    }
}
