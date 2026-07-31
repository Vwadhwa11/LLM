package com.magic.useLLm.domain.model

data class RagNote(
    val id: String,
    val title: String,
    val content: String,
    val subject: String = "",
    val chapter: String = "",
    val grade: String = "",
    val updatedAtMillis: Long,
)
