package com.magic.useLLm.data.rag

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey val key: String,
    val value: String,
)
