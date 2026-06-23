package com.magic.useLLm.data

import android.content.Context
import com.magic.useLLm.data.rag.RagDatabase
import com.magic.useLLm.data.rag.UserProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class UserProfile(
    val studentName: String = "",
    val grade: String = "",
    val subjects: String = "",
    val locale: String = "",
) {
    fun toBody(): String {
        val parts = buildList {
            if (studentName.isNotBlank()) add("name=$studentName")
            if (grade.isNotBlank()) add("grade=$grade")
            if (subjects.isNotBlank()) add("subjects=$subjects")
            if (locale.isNotBlank()) add("locale=$locale")
        }
        return if (parts.isEmpty()) "" else parts.joinToString(", ")
    }

    fun isEmpty(): Boolean = toBody().isEmpty()
}

class UserProfileRepository(context: Context) {

    private val dao = RagDatabase.get(context).ragDao()

    suspend fun getProfile(): UserProfile = withContext(Dispatchers.IO) {
        val fields = dao.getAllProfileFields().associate { it.key to it.value }
        UserProfile(
            studentName = fields[KEY_NAME].orEmpty(),
            grade = fields[KEY_GRADE].orEmpty(),
            subjects = fields[KEY_SUBJECTS].orEmpty(),
            locale = fields[KEY_LOCALE].orEmpty(),
        )
    }

    suspend fun saveProfile(profile: UserProfile) = withContext(Dispatchers.IO) {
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
