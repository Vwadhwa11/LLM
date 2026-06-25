package com.magic.useLLm.data.local.prefs

import android.content.Context

class ChatPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getActiveConversationId(): String? =
        prefs.getString(KEY_ACTIVE_CONVERSATION_ID, null)

    fun setActiveConversationId(conversationId: String) {
        prefs.edit().putString(KEY_ACTIVE_CONVERSATION_ID, conversationId).apply()
    }

    fun clearActiveConversationId() {
        prefs.edit().remove(KEY_ACTIVE_CONVERSATION_ID).apply()
    }

    companion object {
        private const val PREFS_NAME = "llm_chat_prefs"
        private const val KEY_ACTIVE_CONVERSATION_ID = "active_conversation_id"
    }
}
