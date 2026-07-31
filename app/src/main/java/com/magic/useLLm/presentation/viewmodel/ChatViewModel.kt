package com.magic.useLLm.presentation.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.magic.useLLm.data.platform.LlmMemoryCoordinator
import com.magic.useLLm.UseLlmApplication
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.model.UserProfile
import com.magic.useLLm.domain.usecase.chat.ChatStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as UseLlmApplication).container
    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val stateHolder = object : ChatStateHolder {
        override var value: ChatUiState
            get() = _uiState.value
            set(v) { _uiState.value = v }
        override fun update(reducer: (ChatUiState) -> ChatUiState) = _uiState.update(reducer)
    }

    private val chatUseCases = container.createChatUseCases(stateHolder, viewModelScope)
    private val initializeChat = container.initializeChatUseCase(chatUseCases)
    private val conversationUseCase = container.conversationUseCase(chatUseCases)
    private val sendChatMessage = container.sendChatMessageUseCase(chatUseCases)
    private val ragNotes = container.ragNotesUseCase(chatUseCases)
    private val modelSetup = container.modelSetupUseCase(chatUseCases)
    private val embeddingSetup = container.embeddingSetupUseCase(chatUseCases)
    private val userProfile = container.userProfileUseCase(chatUseCases)

    private val memoryListener = LlmMemoryCoordinator.Listener { reason ->
        modelSetup.unloadLlmForMemorySave(reason)
    }

    init {
        LlmMemoryCoordinator.register(memoryListener)
        viewModelScope.launch {
            try {
                val notes = container.ragRepository.getAllNotes()
                val activeConversationId = initializeChat.ensureActiveConversation()
                val allMessages = container.chatMessageRepository.loadMessages(activeConversationId)
                val messages = chatUseCases.trimMessagesForDevice(allMessages)
                val conversations = container.conversationRepository.listSummaries()
                initializeChat.syncNextMessageId(messages)
                val profile = container.profileRepository.getProfile()
                val chunkCount = container.ragRepository.chunkCount()
                val ragEnabled = container.ragRepository.isRagEnabled()
                val currentMessages = _uiState.value.messages
                _uiState.value = withContext(Dispatchers.IO) {
                    initializeChat.buildInitialState(
                        notes = notes,
                        messages = if (currentMessages.isNotEmpty()) currentMessages else messages,
                        conversations = conversations,
                        activeConversationId = activeConversationId,
                        profile = profile,
                        chunkCount = chunkCount,
                        ragEnabled = ragEnabled,
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(modelState = ModelUiState.Error("Startup failed: ${e.message ?: "Unknown error"}"))
                }
            }
        }
        viewModelScope.launch {
            try {
                container.ragKnowledgeManager.indexing.collect { indexing ->
                    _uiState.update { it.copy(ragIndexing = indexing) }
                    if (indexing) {
                        chatUseCases.pauseLlmForIndexing()
                    }
                    if (!indexing) {
                        val count = container.ragRepository.chunkCount()
                        _uiState.update { it.copy(ragChunkCount = count) }
                    }
                }
            } catch (_: Exception) {
            }
        }
        viewModelScope.launch {
            try {
                container.ragKnowledgeManager.indexingError.collect { error ->
                    _uiState.update { it.copy(ragIndexingError = error) }
                }
            } catch (_: Exception) {
            }
        }
        viewModelScope.launch {
            try {
                initializeChat.seedBundledKnowledgeIfNeeded()
            } catch (_: Exception) {
            }
        }
    }

    fun openHistory() = conversationUseCase.openHistory()
    fun closeHistory() = conversationUseCase.closeHistory()
    fun selectConversation(conversationId: String) = conversationUseCase.selectConversation(conversationId)
    fun deleteConversation(conversationId: String) = conversationUseCase.deleteConversation(conversationId)
    fun startNewChat() = conversationUseCase.startNewChat()

    fun openRagSheet() = ragNotes.openRagSheet()
    fun closeRagSheet() = ragNotes.closeRagSheet()
    fun setRagEnabled(enabled: Boolean) = ragNotes.setRagEnabled(enabled)
    fun addRagNote(title: String, content: String, subject: String = "", chapter: String = "", grade: String = "") =
        ragNotes.addRagNote(title, content, subject, chapter, grade)
    fun importRagDocument(uri: android.net.Uri) = ragNotes.importRagDocument(uri)
    fun deleteRagNote(id: String) = ragNotes.deleteRagNote(id)

    fun saveUserProfile(profile: UserProfile) = userProfile.saveUserProfile(profile)
    fun downloadEmbeddingModel() = embeddingSetup.downloadEmbeddingModel()

    fun isModelDownloaded(model: LocalLlmModel): Boolean = modelSetup.isModelDownloaded(model)
    fun selectModel(model: LocalLlmModel) = modelSetup.selectModel(model)
    fun selectAndLoadModel(model: LocalLlmModel) = modelSetup.selectAndLoadModel(model)
    fun primaryAction() = modelSetup.primaryAction()
    fun loadModel() = modelSetup.loadModel()
    fun sendMessage(text: String) = sendChatMessage.invoke(text)

    override fun onCleared() {
        LlmMemoryCoordinator.unregister(memoryListener)
        super.onCleared()
    }
}
