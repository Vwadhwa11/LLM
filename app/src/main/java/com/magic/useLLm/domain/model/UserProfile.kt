package com.magic.useLLm.domain.model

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
