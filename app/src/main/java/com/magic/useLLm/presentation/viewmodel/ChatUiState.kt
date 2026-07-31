package com.magic.useLLm.presentation.viewmodel

import com.magic.useLLm.domain.model.ChatMessage
import com.magic.useLLm.domain.model.ConversationSummary
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.model.ModelCatalog
import com.magic.useLLm.domain.model.RagNote
import com.magic.useLLm.domain.model.UserProfile

sealed interface ModelUiState {
    data object Idle : ModelUiState
    data class Downloading(val progress: Float?, val bytesRead: Long, val totalBytes: Long?) : ModelUiState
    data object LoadingModel : ModelUiState
    data object Ready : ModelUiState
    data object Generating : ModelUiState
    data class Error(val message: String) : ModelUiState
}

sealed interface EmbeddingUiState {
    data object Idle : EmbeddingUiState
    data class Downloading(val progress: Float?, val bytesRead: Long, val totalBytes: Long?) : EmbeddingUiState
    data class Error(val message: String) : EmbeddingUiState
}

data class ChatUiState(
    val modelState: ModelUiState = ModelUiState.Idle,
    val selectedModel: LocalLlmModel = ModelCatalog.default,
    val availableModels: List<LocalLlmModel> = ModelCatalog.all,
    val messages: List<ChatMessage> = emptyList(),
    val conversations: List<ConversationSummary> = emptyList(),
    val activeConversationId: String? = null,
    val historyOpen: Boolean = false,
    val isModelOnDevice: Boolean = false,
    val lowStorage: Boolean = false,
    val systemPromptPreview: String = "",
    val ragEnabled: Boolean = true,
    val ragNotes: List<RagNote> = emptyList(),
    val ragSheetOpen: Boolean = false,
    val isEmbeddingOnDevice: Boolean = false,
    val embeddingState: EmbeddingUiState = EmbeddingUiState.Idle,
    val ragIndexing: Boolean = false,
    val ragIndexingError: String? = null,
    val ragChunkCount: Int = 0,
    val userProfile: UserProfile = UserProfile(),
    val llmPausedForIndexing: Boolean = false,
    val modelUnloadedHint: Boolean = false,
    val memoryTierLabel: String? = null,
    val deferEmbeddingDownload: Boolean = false,
)
