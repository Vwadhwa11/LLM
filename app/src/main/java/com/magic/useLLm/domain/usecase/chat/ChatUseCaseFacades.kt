package com.magic.useLLm.domain.usecase.chat

class InitializeChatUseCase(private val chat: ChatUseCases) {
    suspend fun seedBundledKnowledgeIfNeeded() = chat.seedBundledKnowledgeIfNeeded()
    suspend fun ensureActiveConversation() = chat.ensureActiveConversation()
    suspend fun syncNextMessageId(messages: List<com.magic.useLLm.domain.model.ChatMessage>) =
        chat.syncNextMessageId(messages)
    fun buildInitialState(
        notes: List<com.magic.useLLm.domain.model.RagNote>,
        messages: List<com.magic.useLLm.domain.model.ChatMessage>,
        conversations: List<com.magic.useLLm.domain.model.ConversationSummary>,
        activeConversationId: String,
        profile: com.magic.useLLm.domain.model.UserProfile,
        chunkCount: Int,
        ragEnabled: Boolean,
    ) = chat.buildInitialState(notes, messages, conversations, activeConversationId, profile, chunkCount, ragEnabled)
}

class ConversationUseCase(private val chat: ChatUseCases) {
    fun openHistory() = chat.openHistory()
    fun closeHistory() = chat.closeHistory()
    fun selectConversation(conversationId: String) = chat.selectConversation(conversationId)
    fun deleteConversation(conversationId: String) = chat.deleteConversation(conversationId)
    fun startNewChat() = chat.startNewChat()
    suspend fun refreshConversations() = chat.refreshConversations()
    suspend fun persistInProgressAssistantMessages() = chat.persistInProgressAssistantMessages()
}

class SendChatMessageUseCase(private val chat: ChatUseCases) {
    fun invoke(text: String) = chat.sendMessage(text)
}

class RagNotesUseCase(private val chat: ChatUseCases) {
    fun openRagSheet() = chat.openRagSheet()
    fun closeRagSheet() = chat.closeRagSheet()
    fun setRagEnabled(enabled: Boolean) = chat.setRagEnabled(enabled)
    fun addRagNote(
        title: String,
        content: String,
        subject: String = "",
        chapter: String = "",
        grade: String = "",
    ) = chat.addRagNote(title, content, subject, chapter, grade)
    fun importRagDocument(uri: android.net.Uri) = chat.importRagDocument(uri)
    fun deleteRagNote(id: String) = chat.deleteRagNote(id)
}

class ModelSetupUseCase(private val chat: ChatUseCases) {
    fun primaryAction() = chat.primaryAction()
    fun selectModel(model: com.magic.useLLm.domain.model.LocalLlmModel) = chat.selectModel(model)
    fun selectAndLoadModel(model: com.magic.useLLm.domain.model.LocalLlmModel) = chat.selectAndLoadModel(model)
    fun downloadModel() = chat.downloadModel()
    fun downloadModelAndEmbedding() = chat.downloadModelAndEmbedding()
    fun loadModel() = chat.loadModel()
    fun isModelDownloaded(model: com.magic.useLLm.domain.model.LocalLlmModel) = chat.isModelDownloaded(model)
    fun unloadLlmForMemorySave(reason: String, showHint: Boolean = true) =
        chat.unloadLlmForMemorySave(reason, showHint)
}

class EmbeddingSetupUseCase(private val chat: ChatUseCases) {
    fun downloadEmbeddingModel() = chat.downloadEmbeddingModel()
}

class UserProfileUseCase(private val chat: ChatUseCases) {
    fun saveUserProfile(profile: com.magic.useLLm.domain.model.UserProfile) = chat.saveUserProfile(profile)
}
