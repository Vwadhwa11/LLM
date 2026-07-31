package com.magic.useLLm.data.local.rag

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chat_messages",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["conversationId"]),
    ],
)
data class ChatMessageEntity(
    @PrimaryKey val id: Long,
    val conversationId: String,
    val role: String,
    val text: String,
    val thinkingText: String,
    val timestamp: Long,
)
