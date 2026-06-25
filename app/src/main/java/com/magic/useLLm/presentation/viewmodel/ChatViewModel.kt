package com.magic.useLLm.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.magic.useLLm.LocalLlmModel
import com.magic.useLLm.LlmContextLimits
import com.magic.useLLm.ModelCatalog
import com.magic.useLLm.LlmMemoryCoordinator
import com.magic.useLLm.ModelPromptProfile
import com.magic.useLLm.data.AssistantResponseSanitizer
import com.magic.useLLm.data.BundledKnowledgeSeeder
import com.magic.useLLm.data.ChatConversationRepository
import com.magic.useLLm.data.ChatMessageRepository
import com.magic.useLLm.data.ChatPreferences
import com.magic.useLLm.data.ConversationSummary
import com.magic.useLLm.data.ConversationTitleBuilder
import com.magic.useLLm.data.ConversationPromptBuilder
import com.magic.useLLm.data.DeviceMemoryGuard
import com.magic.useLLm.data.DocumentTextExtractor
import com.magic.useLLm.data.EmbeddingDownloader
import com.magic.useLLm.data.EmbeddingModelRepository
import com.magic.useLLm.data.BrazilCivicsFactRouter
import com.magic.useLLm.data.BrazilHistoryFactRouter
import com.magic.useLLm.data.FactualGuardrail
import com.magic.useLLm.data.GenericGreetingDetector
import com.magic.useLLm.data.IncompleteResponseDetector
import com.magic.useLLm.data.LlmLogger
import com.magic.useLLm.data.LlmMessageTextExtractor
import com.magic.useLLm.data.LlmSession
import com.magic.useLLm.data.MobilePerformanceConfig
import com.magic.useLLm.data.ResponsePostProcessor
import com.magic.useLLm.data.StreamTextNormalizer
import com.magic.useLLm.data.ModelDownloader
import com.magic.useLLm.data.QuestionRouter
import com.magic.useLLm.data.RagPromptResult
import com.magic.useLLm.data.ModelPreferences
import com.magic.useLLm.data.ModelRepository
import com.magic.useLLm.data.RagKnowledgeManager
import com.magic.useLLm.data.RagPromptBuilder
import com.magic.useLLm.data.RagQueryPolicy
import com.magic.useLLm.data.RagNote
import com.magic.useLLm.data.RagRepository
import com.magic.useLLm.data.RagRetriever
import com.magic.useLLm.data.SystemPromptLoader
import com.magic.useLLm.data.UserProfile
import com.magic.useLLm.data.UserProfileRepository
import com.magic.useLLm.data.UserPromptAugmenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class ChatMessage(
    val id: Long,
    val role: MessageRole,
    val text: String,
    /** Qwen3 reasoning shown separately from [text] (the student-facing answer). */
    val thinkingText: String = "",
    /** Study notes used for this answer (shown in UI; not persisted across app restarts). */
    val sourceNotes: List<String> = emptyList(),
    val answerKind: QuestionRouter.AnswerKind? = null,
)

enum class MessageRole {
    User,
    Assistant,
}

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
    /** True when the chat model was unloaded to free RAM for note indexing. */
    val llmPausedForIndexing: Boolean = false,
    /** Shown after the LLM was unloaded to save RAM; next send reloads the model. */
    val modelUnloadedHint: Boolean = false,
    val memoryTierLabel: String? = null,
    val deferEmbeddingDownload: Boolean = false,
)

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val modelPreferences = ModelPreferences(application)
    private val repository = ModelRepository(application, modelPreferences)
    private val ragRepository = RagRepository(application)
    private val chatMessageRepository = ChatMessageRepository(application)
    private val conversationRepository = ChatConversationRepository(application)
    private val chatPreferences = ChatPreferences(application)
    private val profileRepository = UserProfileRepository(application)
    private val embeddingRepository = EmbeddingModelRepository(application)
    private val ragKnowledgeManager = RagKnowledgeManager(application)
    private val downloader = ModelDownloader(repository)
    private val embeddingDownloader = EmbeddingDownloader(embeddingRepository)
    private val llmSession = LlmSession(application)
    private var nextMessageId = 0L

    private suspend fun syncNextMessageId(messages: List<ChatMessage> = _uiState.value.messages) {
        val dbMax = chatMessageRepository.maxMessageId()
        val localMax = messages.maxOfOrNull { it.id } ?: 0L
        nextMessageId = maxOf(dbMax, localMax, nextMessageId)
    }
    private var generationJob: Job? = null
    private var idleUnloadJob: Job? = null
    /** Bumped on new chat / conversation switch so in-flight generation cannot repopulate the UI. */
    private var chatSessionEpoch = 0
    private val memoryListener = LlmMemoryCoordinator.Listener { reason ->
        unloadLlmForMemorySave(reason)
    }

    companion object {
        private const val MIN_ANSWER_CHARS_BEFORE_CANCEL = 96
        private const val MAX_CONTINUATION_ROUNDS = 2

        // Moved to DeviceMemoryGuard.generationTimeoutMs() with query-aware timing
    }

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    // History helpers
    fun openHistory() {
        viewModelScope.launch {
            refreshConversations()
            _uiState.update { it.copy(historyOpen = true) }
        }
    }

    fun closeHistory() {
        _uiState.update { it.copy(historyOpen = false) }
    }

    fun selectConversation(conversationId: String) {
        if (conversationId == _uiState.value.activeConversationId) {
            closeHistory()
            return
        }
        generationJob?.cancel()
        generationJob = null
        llmSession.cancelGeneration()
        chatSessionEpoch++
        viewModelScope.launch {
            persistInProgressAssistantMessages()
            chatPreferences.setActiveConversationId(conversationId)
            val messages = sanitizeLoadedMessages(chatMessageRepository.loadMessages(conversationId))
            syncNextMessageId(messages)
            if (llmSession.isLoaded) {
                llmSession.resetConversation()
            }
            _uiState.update { state ->
                state.copy(
                    messages = messages,
                    activeConversationId = conversationId,
                    historyOpen = false,
                    modelState = if (state.modelState == ModelUiState.Generating) {
                        ModelUiState.Ready
                    } else {
                        state.modelState
                    },
                )
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            conversationRepository.delete(conversationId)
            val activeId = _uiState.value.activeConversationId
            if (conversationId == activeId) {
                generationJob?.cancel()
                generationJob = null
                llmSession.cancelGeneration()
                val conversation = conversationRepository.create()
                chatPreferences.setActiveConversationId(conversation.id)
                syncNextMessageId(emptyList())
                llmSession.resetConversation()
                _uiState.update { state ->
                    state.copy(
                        messages = emptyList(),
                        activeConversationId = conversation.id,
                        modelState = if (state.modelState == ModelUiState.Generating) {
                            ModelUiState.Ready
                        } else {
                            state.modelState
                        },
                    )
                }
            }
            refreshConversations()
        }
    }

    private suspend fun refreshConversations() {
        val conversations = conversationRepository.listSummaries()
        _uiState.update { it.copy(conversations = conversations) }
    }

    private suspend fun ensureActiveConversation(): String {
        val currentId = _uiState.value.activeConversationId
        if (currentId != null && conversationRepository.get(currentId) != null) {
            return currentId
        }
        val savedId = chatPreferences.getActiveConversationId()
        if (savedId != null && conversationRepository.get(savedId) != null) {
            return savedId
        }
        val mostRecent = conversationRepository.listSummaries().firstOrNull()
        if (mostRecent != null) {
            chatPreferences.setActiveConversationId(mostRecent.id)
            return mostRecent.id
        }
        val conversation = conversationRepository.create()
        chatPreferences.setActiveConversationId(conversation.id)
        return conversation.id
    }

    private suspend fun maybeSetConversationTitle(conversationId: String, firstUserText: String) {
        val conversation = conversationRepository.get(conversationId) ?: return
        if (conversation.title != ConversationTitleBuilder.DEFAULT_TITLE) return
        conversationRepository.updateTitle(
            conversationId,
            ConversationTitleBuilder.fromFirstUserMessage(firstUserText),
        )
    }

    init {
        LlmMemoryCoordinator.register(memoryListener)
        viewModelScope.launch {
            try {
                val notes = ragRepository.getAllNotes()
                val activeConversationId = ensureActiveConversation()
                val allMessages = chatMessageRepository.loadMessages(activeConversationId)
                val messages = trimMessagesForDevice(allMessages)
                val conversations = conversationRepository.listSummaries()
                syncNextMessageId(messages)
                val profile = profileRepository.getProfile()
                val chunkCount = ragRepository.chunkCount()
                val ragEnabled = ragRepository.isRagEnabled()
                val currentMessages = _uiState.value.messages
                _uiState.value = withContext(Dispatchers.IO) {
                    buildInitialState(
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
                LlmLogger.e("UI: startup failed", e)
                _uiState.update {
                    it.copy(
                        modelState = ModelUiState.Error(
                            "Startup failed: ${e.message ?: "Unknown error"}",
                        ),
                    )
                }
            }
        }
        viewModelScope.launch {
            try {
                ragKnowledgeManager.indexing.collect { indexing ->
                    if (indexing) {
                        pauseLlmForIndexing()
                    }
                    _uiState.update { it.copy(ragIndexing = indexing) }
                    if (!indexing) {
                        val count = ragRepository.chunkCount()
                        _uiState.update { it.copy(ragChunkCount = count) }
                    }
                }
            } catch (e: Exception) {
                LlmLogger.e("UI: indexing observer failed", e)
            }
        }
        viewModelScope.launch {
            try {
                ragKnowledgeManager.indexingError.collect { error ->
                    _uiState.update { it.copy(ragIndexingError = error) }
                }
            } catch (e: Exception) {
                LlmLogger.e("UI: indexing error observer failed", e)
            }
        }
        viewModelScope.launch {
            try {
                seedBundledKnowledgeIfNeeded()
            } catch (e: Exception) {
                LlmLogger.e("UI: bundled knowledge seed failed", e)
            }
        }
    }

    private suspend fun seedBundledKnowledgeIfNeeded() {
        val seeded = BundledKnowledgeSeeder(getApplication(), ragRepository).seedAllIfNeeded()
        if (seeded.isEmpty()) return
        seeded.forEach { note ->
            LlmLogger.i("Bundled curriculum note seeded: ${note.title}")
        }
        refreshRagInState()
        if (DeviceMemoryGuard.shouldDeferAutoReindex(getApplication())) {
            LlmLogger.i("RAG: deferred auto-reindex until notes sheet opened (memory-save device)")
            return
        }
        if (embeddingRepository.isDownloaded()) {
            pauseLlmForIndexing()
            ragKnowledgeManager.scheduleNotesReindex()
        }
    }

    private fun trimMessagesForDevice(messages: List<ChatMessage>): List<ChatMessage> {
        val max = if (DeviceMemoryGuard.promptTier(getApplication()) == DeviceMemoryGuard.PromptTier.CONSTRAINED) {
            LlmContextLimits.CONSTRAINED_MAX_UI_MESSAGES
        } else {
            Int.MAX_VALUE
        }
        val trimmed = if (messages.size <= max) messages else messages.takeLast(max)
        return sanitizeLoadedMessages(trimmed)
    }

    /** Drops empty assistant placeholders left from cancelled or failed generations. */
    private fun sanitizeLoadedMessages(messages: List<ChatMessage>): List<ChatMessage> =
        messages.filterNot { message ->
            message.role == MessageRole.Assistant &&
                message.text.isBlank() &&
                message.thinkingText.isBlank()
        }

    private fun buildInitialState(
        notes: List<RagNote>,
        messages: List<ChatMessage>,
        conversations: List<ConversationSummary>,
        activeConversationId: String,
        profile: UserProfile,
        chunkCount: Int,
        ragEnabled: Boolean,
    ): ChatUiState {
        val model = repository.selectedModel
        repository.deleteTempDownload(model)
        embeddingRepository.deleteTempDownloads()
        return ChatUiState(
            selectedModel = model,
            availableModels = DeviceMemoryGuard.availableModels(getApplication()),
            isModelOnDevice = repository.isModelDownloaded(model),
            lowStorage = repository.freeStorageBytes() < model.minFreeBytes,
            systemPromptPreview = SystemPromptLoader.preview(getApplication()),
            memoryTierLabel = DeviceMemoryGuard.memoryTierLabel(getApplication()),
            deferEmbeddingDownload = DeviceMemoryGuard.shouldDeferEmbeddingDownload(getApplication()),
            ragEnabled = ragEnabled,
            ragNotes = notes,
            messages = messages,
            conversations = conversations,
            activeConversationId = activeConversationId,
            isEmbeddingOnDevice = embeddingRepository.isDownloaded(),
            ragChunkCount = chunkCount,
            userProfile = profile,
        )
    }

    private fun unloadLlmForMemorySave(reason: String, showHint: Boolean = true) {
        if (!llmSession.isLoaded) return
        if (_uiState.value.modelState == ModelUiState.Generating) return
        viewModelScope.launch {
            persistInProgressAssistantMessages()
            generationJob?.cancel()
            generationJob = null
            llmSession.cancelGeneration()
            llmSession.close()
            idleUnloadJob?.cancel()
            _uiState.update {
                it.copy(
                    modelState = ModelUiState.Idle,
                    modelUnloadedHint = showHint,
                    llmPausedForIndexing = false,
                )
            }
            LlmLogger.i("UI: LLM unloaded ($reason)")
        }
    }

    private fun scheduleIdleUnloadIfNeeded() {
        idleUnloadJob?.cancel()
        if (!DeviceMemoryGuard.unloadOnIdle(getApplication())) return
        idleUnloadJob = viewModelScope.launch {
            kotlinx.coroutines.delay(LlmContextLimits.SIX_GB_IDLE_UNLOAD_MS)
            if (_uiState.value.modelState == ModelUiState.Ready) {
                unloadLlmForMemorySave("idle timeout")
            }
        }
    }

    private suspend fun ensureLlmLoaded(model: LocalLlmModel): Boolean {
        if (llmSession.isLoaded) return true
        if (_uiState.value.ragIndexing) {
            LlmLogger.w("UI: cannot load model while indexing")
            return false
        }
        val blocked = DeviceMemoryGuard.loadBlockedReason(getApplication(), model)
        if (blocked != null) {
            _uiState.update { it.copy(modelState = ModelUiState.Error(blocked)) }
            return false
        }
        _uiState.update { it.copy(modelState = ModelUiState.LoadingModel, modelUnloadedHint = false) }
        return try {
            ragKnowledgeManager.releaseMemoryForInference()
            llmSession.load(repository.modelFile(model), model)
            _uiState.update { it.copy(modelState = ModelUiState.Ready, modelUnloadedHint = false) }
            true
        } catch (e: Throwable) {
            LlmLogger.e("UI: failed to load model for send", e)
            _uiState.update {
                it.copy(modelState = ModelUiState.Error(e.message ?: "Failed to load model"))
            }
            false
        }
    }

    private fun finishGenerationSession() {
        val app = getApplication<Application>()
        when {
            DeviceMemoryGuard.unloadAfterGeneration(app) -> {
                llmSession.close()
                _uiState.update {
                    it.copy(
                        modelState = ModelUiState.Idle,
                        modelUnloadedHint = true,
                    )
                }
                LlmLogger.i("UI: LLM unloaded after generation (memory-save tier)")
            }
            DeviceMemoryGuard.unloadOnIdle(app) -> {
                _uiState.update { it.copy(modelState = ModelUiState.Ready, modelUnloadedHint = false) }
                scheduleIdleUnloadIfNeeded()
            }
            else -> {
                _uiState.update { it.copy(modelState = ModelUiState.Ready, modelUnloadedHint = false) }
            }
        }
    }

    private fun removeEmptyAssistantMessage(assistantIndex: Int) {
        _uiState.update { state ->
            if (assistantIndex !in state.messages.indices) return@update state
            val message = state.messages[assistantIndex]
            if (message.role != MessageRole.Assistant) return@update state
            if (message.text.isNotBlank() || message.thinkingText.isNotBlank()) return@update state
            state.copy(messages = state.messages.filterIndexed { index, _ -> index != assistantIndex })
        }
    }

    private suspend fun refreshRagEnabled(): Boolean = ragRepository.isRagEnabled()

    private suspend fun pauseLlmForIndexing() {
        if (!llmSession.isLoaded) return
        persistInProgressAssistantMessages()
        generationJob?.cancel()
        generationJob = null
        llmSession.cancelGeneration()
        llmSession.close()
        _uiState.update {
            it.copy(
                modelState = ModelUiState.Idle,
                llmPausedForIndexing = true,
            )
        }
        LlmLogger.i("UI: LLM unloaded to free RAM for note indexing")
    }

    private fun refreshRagInState(updateSheet: Boolean? = null) {
        viewModelScope.launch {
            val notes = ragRepository.getAllNotes()
            val chunkCount = ragRepository.chunkCount()
            val ragEnabled = refreshRagEnabled()
            RagRetriever.invalidateChunkCache()
            _uiState.update { state ->
                state.copy(
                    ragEnabled = ragEnabled,
                    ragNotes = notes,
                    ragChunkCount = chunkCount,
                    ragSheetOpen = updateSheet ?: state.ragSheetOpen,
                )
            }
        }
    }

    fun openRagSheet() {
        viewModelScope.launch {
            val profile = profileRepository.getProfile()
            _uiState.update { it.copy(userProfile = profile) }
            refreshRagInState(updateSheet = true)
            val notes = ragRepository.getAllNotes()
            val chunkCount = ragRepository.chunkCount()
            if (embeddingRepository.isDownloaded() && chunkCount == 0 && notes.isNotEmpty()) {
                pauseLlmForIndexing()
                ragKnowledgeManager.scheduleNotesReindex()
            }
        }
    }

    fun closeRagSheet() {
        _uiState.update { it.copy(ragSheetOpen = false) }
    }

    fun setRagEnabled(enabled: Boolean) {
        viewModelScope.launch {
            ragRepository.setRagEnabled(enabled)
            refreshRagInState()
        }
    }

    fun addRagNote(
        title: String,
        content: String,
        subject: String = "",
        chapter: String = "",
        grade: String = "",
    ) {
        if (content.trim().isEmpty()) return
        viewModelScope.launch {
            val note = ragRepository.addNote(
                title = title,
                content = content,
                subject = subject,
                chapter = chapter,
                grade = grade,
            )
            refreshRagInState()
            if (!embeddingRepository.isDownloaded()) {
                _uiState.update {
                    it.copy(
                        ragIndexingError = "Note saved. Download the embedding model to index it for RAG.",
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(ragIndexingError = null) }
            pauseLlmForIndexing()
            ragKnowledgeManager.scheduleNoteIndex(note)
        }
    }

    fun importRagDocument(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(ragIndexingError = null) }
            val result = DocumentTextExtractor(getApplication()).extract(uri)
            result.onFailure { error ->
                _uiState.update {
                    it.copy(ragIndexingError = error.message ?: "Could not import file.")
                }
                return@launch
            }
            val extracted = result.getOrThrow()
            val note = ragRepository.addNote(
                title = extracted.title,
                content = extracted.content,
            )
            refreshRagInState()
            if (!embeddingRepository.isDownloaded()) {
                _uiState.update {
                    it.copy(
                        ragIndexingError = "File imported. Download the embedding model to index it for RAG.",
                    )
                }
                return@launch
            }
            pauseLlmForIndexing()
            ragKnowledgeManager.scheduleNoteIndex(note)
        }
    }

    fun deleteRagNote(id: String) {
        viewModelScope.launch {
            ragRepository.deleteNote(id)
            refreshRagInState()
            ragKnowledgeManager.scheduleNoteDelete(id)
        }
    }

    fun saveUserProfile(profile: UserProfile) {
        viewModelScope.launch {
            profileRepository.saveProfile(profile)
            _uiState.update { it.copy(userProfile = profile) }
        }
    }

    fun downloadEmbeddingModel() {
        if (_uiState.value.embeddingState is EmbeddingUiState.Downloading) return
        viewModelScope.launch {
            try {
                performEmbeddingDownload()
            } catch (e: Exception) {
                embeddingRepository.deleteTempDownloads()
                _uiState.update {
                    it.copy(
                        embeddingState = EmbeddingUiState.Error(e.message ?: "Embedding download failed"),
                        isEmbeddingOnDevice = embeddingRepository.isDownloaded(),
                    )
                }
            }
        }
    }

    fun isModelDownloaded(model: LocalLlmModel): Boolean = repository.isModelDownloaded(model)

    fun selectModel(model: LocalLlmModel) {
        if (model.id == _uiState.value.selectedModel.id) return
        if (isModelSwitchBlocked()) return

        stopGenerationAndCloseSession()
        modelPreferences.setSelectedModelId(model.id)
        applySelectedModelState(model)
        viewModelScope.launch {
            try {
                refreshStateAfterModelSwitch(model)
            } catch (e: Exception) {
                LlmLogger.e("UI: selectModel failed", e)
                _uiState.update {
                    it.copy(modelState = ModelUiState.Error(e.message ?: "Failed to switch model"))
                }
            }
        }
    }

    fun selectAndLoadModel(model: LocalLlmModel) {
        if (!repository.isModelDownloaded(model)) {
            selectModel(model)
            return
        }
        if (model.id == _uiState.value.selectedModel.id) {
            if (!isModelSwitchBlocked()) {
                loadModel()
            }
            return
        }
        if (isModelSwitchBlocked()) return

        stopGenerationAndCloseSession()
        modelPreferences.setSelectedModelId(model.id)
        applySelectedModelState(model)
        viewModelScope.launch {
            try {
                refreshStateAfterModelSwitch(model)
                loadModel()
            } catch (e: Exception) {
                LlmLogger.e("UI: selectAndLoadModel failed", e)
                _uiState.update {
                    it.copy(modelState = ModelUiState.Error(e.message ?: "Failed to switch model"))
                }
            }
        }
    }

    private fun isModelSwitchBlocked(): Boolean {
        val state = _uiState.value.modelState
        return state is ModelUiState.Downloading ||
            state is ModelUiState.LoadingModel ||
            state is ModelUiState.Generating
    }

    private fun stopGenerationAndCloseSession() {
        generationJob?.cancel()
        generationJob = null
        llmSession.cancelGeneration()
        llmSession.close()
    }

    private fun applySelectedModelState(model: LocalLlmModel) {
        _uiState.update {
            it.copy(
                modelState = ModelUiState.Idle,
                selectedModel = model,
                availableModels = DeviceMemoryGuard.availableModels(getApplication()),
                isModelOnDevice = repository.isModelDownloaded(model),
                lowStorage = repository.freeStorageBytes() < model.minFreeBytes,
                memoryTierLabel = DeviceMemoryGuard.memoryTierLabel(getApplication()),
                deferEmbeddingDownload = DeviceMemoryGuard.shouldDeferEmbeddingDownload(getApplication()),
            )
        }
    }

    private suspend fun refreshStateAfterModelSwitch(model: LocalLlmModel) {
        val notes = ragRepository.getAllNotes()
        val ragEnabled = refreshRagEnabled()
        val activeConversationId = _uiState.value.activeConversationId ?: ensureActiveConversation()
        val messages = trimMessagesForDevice(chatMessageRepository.loadMessages(activeConversationId))
        syncNextMessageId(messages)
        _uiState.update {
            it.copy(
                messages = messages,
                activeConversationId = activeConversationId,
                systemPromptPreview = SystemPromptLoader.preview(getApplication()),
                ragEnabled = ragEnabled,
                ragNotes = notes,
                isEmbeddingOnDevice = embeddingRepository.isDownloaded(),
                ragChunkCount = ragRepository.chunkCount(),
                userProfile = profileRepository.getProfile(),
            )
        }
    }

    fun primaryAction() {
        when (val state = _uiState.value.modelState) {
            is ModelUiState.Downloading,
            is ModelUiState.LoadingModel,
            is ModelUiState.Generating,
            -> Unit
            is ModelUiState.Ready -> Unit
            is ModelUiState.Error,
            is ModelUiState.Idle,
            -> {
                if (repository.isModelDownloaded()) {
                    loadModel()
                } else if (
                    !embeddingRepository.isDownloaded() &&
                    !DeviceMemoryGuard.shouldDeferEmbeddingDownload(getApplication())
                ) {
                    downloadModelAndEmbedding()
                } else {
                    downloadModel()
                }
            }
        }
    }

    fun downloadModel() {
        if (_uiState.value.modelState is ModelUiState.Downloading) return
        val model = _uiState.value.selectedModel
        repository.deleteTempDownload(model)
        viewModelScope.launch {
            try {
                performModelDownload(model)
            } catch (e: Exception) {
                repository.deleteTempDownload(model)
                _uiState.update {
                    it.copy(
                        modelState = ModelUiState.Error(e.message ?: "Download failed"),
                        isModelOnDevice = repository.isModelDownloaded(model),
                    )
                }
            }
        }
    }

    fun downloadModelAndEmbedding() {
        if (_uiState.value.modelState is ModelUiState.Downloading) return
        if (_uiState.value.embeddingState is EmbeddingUiState.Downloading) return
        val model = _uiState.value.selectedModel
        repository.deleteTempDownload(model)
        viewModelScope.launch {
            try {
                if (!repository.isModelDownloaded(model)) {
                    performModelDownload(model)
                }
                if (!embeddingRepository.isDownloaded()) {
                    performEmbeddingDownload()
                }
            } catch (e: Exception) {
                repository.deleteTempDownload(model)
                embeddingRepository.deleteTempDownloads()
                val modelFailed = !repository.isModelDownloaded(model)
                if (modelFailed) {
                    _uiState.update {
                        it.copy(
                            modelState = ModelUiState.Error(e.message ?: "Download failed"),
                            isModelOnDevice = repository.isModelDownloaded(model),
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            embeddingState = EmbeddingUiState.Error(e.message ?: "Embedding download failed"),
                            isEmbeddingOnDevice = embeddingRepository.isDownloaded(),
                        )
                    }
                }
            }
        }
    }

    private suspend fun performModelDownload(model: LocalLlmModel) {
        _uiState.update {
            it.copy(
                modelState = ModelUiState.Downloading(
                    progress = null,
                    bytesRead = 0,
                    totalBytes = null,
                ),
            )
        }
        downloader.download(model).collect { progress ->
            val fraction = progress.totalBytes?.let { total ->
                if (total > 0) progress.bytesRead.toFloat() / total else null
            }
            _uiState.update {
                it.copy(
                    modelState = ModelUiState.Downloading(
                        progress = fraction,
                        bytesRead = progress.bytesRead,
                        totalBytes = progress.totalBytes,
                    ),
                )
            }
        }
        _uiState.update {
            it.copy(
                modelState = ModelUiState.Idle,
                isModelOnDevice = repository.isModelDownloaded(model),
                lowStorage = repository.freeStorageBytes() < model.minFreeBytes,
            )
        }
    }

    private suspend fun performEmbeddingDownload() {
        _uiState.update { it.copy(embeddingState = EmbeddingUiState.Downloading(null, 0, null)) }
        embeddingDownloader.download().collect { progress ->
            val fraction = progress.totalBytes?.let { total ->
                if (total > 0) progress.bytesRead.toFloat() / total else null
            }
            _uiState.update {
                it.copy(
                    embeddingState = EmbeddingUiState.Downloading(
                        progress = fraction,
                        bytesRead = progress.bytesRead,
                        totalBytes = progress.totalBytes,
                    ),
                )
            }
        }
        _uiState.update {
            it.copy(
                embeddingState = EmbeddingUiState.Idle,
                isEmbeddingOnDevice = embeddingRepository.isDownloaded(),
            )
        }
        pauseLlmForIndexing()
        ragKnowledgeManager.scheduleFullReindex()
    }

    fun startNewChat() {
        if (_uiState.value.modelState is ModelUiState.Downloading) return

        chatSessionEpoch++
        val previousConversationId = _uiState.value.activeConversationId
        val messagesSnapshot = _uiState.value.messages.toList()

        generationJob?.cancel()
        generationJob = null
        llmSession.cancelGeneration()
        idleUnloadJob?.cancel()

        // Clear UI immediately so new chat feels instant (DB work continues async).
        _uiState.update { current ->
            current.copy(
                messages = emptyList(),
                modelState = when {
                    llmSession.isLoaded -> ModelUiState.Ready
                    current.isModelOnDevice -> ModelUiState.Idle
                    else -> ModelUiState.Idle
                },
                modelUnloadedHint = !llmSession.isLoaded && current.isModelOnDevice,
            )
        }

        viewModelScope.launch {
            try {
                persistInProgressAssistantMessages(previousConversationId, messagesSnapshot)
                val conversation = conversationRepository.create()
                chatPreferences.setActiveConversationId(conversation.id)
                if (llmSession.isLoaded) {
                    llmSession.resetConversation()
                }
                syncNextMessageId(emptyList())
                _uiState.update { it.copy(activeConversationId = conversation.id) }
                refreshConversations()
                LlmLogger.i("UI: new chat started (conversation ${conversation.id})")
            } catch (e: Exception) {
                LlmLogger.e("UI: startNewChat failed", e)
            }
        }
    }

    fun loadModel() {
        if (_uiState.value.modelState is ModelUiState.LoadingModel) return
        if (_uiState.value.ragIndexing) {
            LlmLogger.w("UI: model load blocked — note indexing in progress")
            _uiState.update {
                it.copy(modelState = ModelUiState.Error("Wait for note indexing to finish, then load the model."))
            }
            return
        }
        val model = _uiState.value.selectedModel
        val blocked = DeviceMemoryGuard.loadBlockedReason(getApplication(), model)
        if (blocked != null) {
            LlmLogger.w("UI: model load blocked — $blocked")
            _uiState.update { it.copy(modelState = ModelUiState.Error(blocked)) }
            return
        }
        val warning = DeviceMemoryGuard.loadWarning(getApplication(), model)
        if (warning != null) {
            LlmLogger.w("UI: $warning")
        }
        viewModelScope.launch {
            LlmLogger.i("UI: loading model ${model.displayName}")
            _uiState.update { it.copy(modelState = ModelUiState.LoadingModel) }
            try {
                llmSession.load(repository.modelFile(model), model)
                val ragEnabled = refreshRagEnabled()
                LlmLogger.i("UI: model ready for chat (${model.displayName})")
                _uiState.update {
                    it.copy(
                        modelState = ModelUiState.Ready,
                        systemPromptPreview = SystemPromptLoader.preview(getApplication()),
                        ragEnabled = ragEnabled,
                        llmPausedForIndexing = false,
                    )
                }
            } catch (e: Throwable) {
                LlmLogger.e("UI: failed to load model ${model.displayName}", e)
                _uiState.update {
                    it.copy(modelState = ModelUiState.Error(e.message ?: "Failed to load model"))
                }
            }
        }
    }

    fun sendMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            LlmLogger.d("Send skipped: empty message")
            return
        }
        if (_uiState.value.ragIndexing) {
            LlmLogger.w("Send skipped: note indexing in progress")
            return
        }
        if (generationJob?.isActive == true) {
            LlmLogger.w("Send skipped: previous response still in progress")
            return
        }

        generationJob = viewModelScope.launch {
            val epoch = chatSessionEpoch
            fun stale(): Boolean = epoch != chatSessionEpoch
            var assistantIndex = -1

            try {
            val model = _uiState.value.selectedModel
            if (!repository.isModelDownloaded(model)) {
                LlmLogger.w("Send skipped: model not downloaded")
                _uiState.update {
                    it.copy(modelState = ModelUiState.Error("Download the model before chatting."))
                }
                return@launch
            }
            if (!ensureLlmLoaded(model)) {
                LlmLogger.w("Send skipped: model could not be loaded")
                if (_uiState.value.modelState !is ModelUiState.Error) {
                    _uiState.update {
                        it.copy(modelState = ModelUiState.Error("Could not load model. Close other apps and try again."))
                    }
                }
                return@launch
            }
            if (stale()) return@launch

            ragKnowledgeManager.releaseMemoryForInference()
            idleUnloadJob?.cancel()
            val conversationId = ensureActiveConversation()
            syncNextMessageId()

            LlmLogger.i(
                "UI: starting response generation (${_uiState.value.selectedModel.displayName}, " +
                    "userChars=${trimmed.length})",
            )
            val userMessage = newMessage(MessageRole.User, trimmed)
            _uiState.update { state ->
                state.copy(
                    modelState = ModelUiState.Generating,
                    messages = state.messages + userMessage,
                    activeConversationId = conversationId,
                )
            }
            chatMessageRepository.saveMessage(userMessage, conversationId)
            maybeSetConversationTitle(conversationId, trimmed)
            conversationRepository.touch(conversationId)

            assistantIndex = _uiState.value.messages.lastIndex + 1
            val assistantPlaceholder = newMessage(MessageRole.Assistant, "")
            _uiState.update { state ->
                state.copy(messages = state.messages + assistantPlaceholder)
            }
            if (stale()) return@launch

            val snapshot = _uiState.value
            val shouldRetrieve = RagQueryPolicy.shouldRetrieve(
                trimmed,
                snapshot.ragChunkCount,
                noteCount = snapshot.ragNotes.size,
            )
            val useKeywordRag = snapshot.ragEnabled &&
                shouldRetrieve &&
                snapshot.ragNotes.isNotEmpty()
            val app = getApplication<Application>()
            val memoryTier = DeviceMemoryGuard.memoryTier(app)
            if (memoryTier != DeviceMemoryGuard.MemoryTier.EIGHT_GB_PLUS) {
                LlmLogger.w(
                    "UI: memory-save mode (${DeviceMemoryGuard.availableRamMb(app)} MB free, " +
                        "${DeviceMemoryGuard.totalRamMb(app)} MB total, tier=$memoryTier)",
                )
            }
            val promptProfile = DeviceMemoryGuard.effectivePromptProfile(app, snapshot.selectedModel)

            // Bug fix: disable RAG for Qwen 2.5 1.5B on 6GB devices to prevent OOM crash
            val isBugCondition = snapshot.selectedModel.id == "qwen2_5_1_5b_instruct" &&
                memoryTier == DeviceMemoryGuard.MemoryTier.SIX_GB
            val mayUseRag = useKeywordRag && !isBugCondition

            if (isBugCondition && useKeywordRag) {
                LlmLogger.w(
                    "LLM: RAG disabled for Qwen 2.5 1.5B on 6GB device to prevent memory crash. " +
                    "Consider using Gemma 3 1B for RAG features on this device."
                )
            }

            val historyAugmented = if (mayUseRag) {
                trimmed
            } else {
                UserPromptAugmenter.augmentForModel(trimmed)
            }
            val llmPlan = QuestionRouter.planLlm(
                query = trimmed,
                profile = promptProfile,
                ragEnabled = snapshot.ragEnabled,
                mayUseRag = mayUseRag,
            )
            val queryKind = llmPlan.queryKind
            val responseTemperature = llmPlan.temperature

            suspend fun buildModelPrompt(): RagPromptResult {
                if (!mayUseRag) return RagPromptResult.withoutRag(historyAugmented)

                ragKnowledgeManager.releaseMemoryForInference()

                var result = RagRetriever.buildPromptResult(
                    trimmed,
                    snapshot.ragNotes,
                    promptProfile,
                    expandQuery = false,
                )
                if (result.usedRagContext) {
                    LlmLogger.i("RAG: keyword match")
                    return result
                }

                val useSemanticRag = MobilePerformanceConfig.USE_SEMANTIC_RAG_AT_QUERY_TIME &&
                    memoryTier == DeviceMemoryGuard.MemoryTier.EIGHT_GB_PLUS &&
                    embeddingRepository.isDownloaded()
                if (useSemanticRag) {
                    try {
                        result = ragKnowledgeManager.buildPromptResult(trimmed, promptProfile)
                        if (result.usedRagContext) {
                            LlmLogger.i("RAG: semantic match")
                            return result
                        }
                    } catch (e: Exception) {
                        LlmLogger.w("Semantic RAG fallback failed: ${e.message}")
                    }
                } else if (embeddingRepository.isDownloaded() &&
                    memoryTier != DeviceMemoryGuard.MemoryTier.EIGHT_GB_PLUS
                ) {
                    LlmLogger.i("RAG: semantic search skipped (disabled or low memory)")
                }

                val skipExpanded = MobilePerformanceConfig.SKIP_EXPANDED_KEYWORD_RAG_WHILE_LLM_LOADED &&
                    llmSession.isLoaded
                if (!skipExpanded && memoryTier == DeviceMemoryGuard.MemoryTier.EIGHT_GB_PLUS) {
                    result = RagRetriever.buildPromptResult(
                        trimmed,
                        snapshot.ragNotes,
                        promptProfile,
                        expandQuery = true,
                    )
                    if (result.usedRagContext) {
                        LlmLogger.i("RAG: expanded keyword match")
                        return result
                    }
                } else if (skipExpanded) {
                    LlmLogger.i("RAG: expanded keyword skipped (LLM loaded — saving RAM)")
                }

                LlmLogger.i("RAG: no match after keyword retrieval")
                return RagPromptResult.withoutRag(historyAugmented)
            }

            if (mayUseRag) {
                LlmLogger.i(
                    "RAG: keyword=$useKeywordRag, embeddings=${embeddingRepository.isDownloaded()}, " +
                        "chunks=${snapshot.ragChunkCount}, notes=${snapshot.ragNotes.size}",
                )
            }
            LlmLogger.i(
                "Query kind=$queryKind, temperature=$responseTemperature " +
                    "(${snapshot.selectedModel.displayName})",
            )

            val toolAnswer = QuestionRouter.tryToolAnswer(trimmed)
            if (toolAnswer != null) {
                LlmLogger.i("Tool answer (${toolAnswer.kind}): chars=${toolAnswer.text.length}")
                setAssistantMessage(
                    assistantIndex = assistantIndex,
                    message = toolAnswer.text,
                    sourceNotes = toolAnswer.sourceNotes,
                    answerKind = toolAnswer.kind,
                )
                chatMessageRepository.saveMessage(
                    _uiState.value.messages[assistantIndex],
                    conversationId,
                )
                conversationRepository.touch(conversationId)
                finishGenerationSession()
                return@launch
            }

            try {
                if (!llmSession.isLoaded) {
                    fillAssistantIfEmpty(
                        assistantIndex,
                        "Model unloaded unexpectedly. Send again to reload.",
                    )
                    return@launch
                }

                llmSession.resetConversation(responseTemperature)

                var ragResult = buildModelPrompt()
                var modelPrompt = ragResult.prompt
                var usedRag = ragResult.usedRagContext
                var sourceNotes = ragResult.displaySourceTitles()
                val usedGeneralKnowledge = FactualGuardrail.shouldUseGeneralKnowledgeFallback(
                    ragEnabled = snapshot.ragEnabled,
                    mayUseRag = mayUseRag,
                    usedRag = usedRag,
                )
                if (usedGeneralKnowledge) {
                    modelPrompt = FactualGuardrail.augmentForGeneralKnowledge(trimmed, queryKind)
                    LlmLogger.i("RAG: no match; answering from LLM general knowledge")
                }

                var pendingRagSources: List<String> = emptyList()
                if (usedRag) {
                    // Defer source label until we know the model produced text (avoids empty "Based on:").
                    pendingRagSources = sourceNotes
                } else if (usedGeneralKnowledge) {
                    setAssistantSources(
                        assistantIndex,
                        listOf(FactualGuardrail.sourceDisclaimerLabel(trimmed)),
                        QuestionRouter.AnswerKind.GENERAL_KNOWLEDGE,
                    )
                }
                val priorTurns = if (usedRag || queryKind == UserPromptAugmenter.QueryKind.FACTUAL) {
                    emptyList()
                } else {
                    snapshot.messages
                        .dropLast(2)
                        .map { message ->
                            ConversationPromptBuilder.Turn(
                                isUser = message.role == MessageRole.User,
                                text = message.text,
                            )
                        }
                }
                val fullPrompt = ConversationPromptBuilder.build(
                    priorTurns = priorTurns,
                    currentPrompt = modelPrompt,
                    profile = promptProfile,
                    maxInputChars = DeviceMemoryGuard.effectiveMaxInputPromptChars(app),
                )

                ragKnowledgeManager.releaseMemoryForInference()

                if (usedRag) {
                    LlmLogger.i("RAG: promptChars=${modelPrompt.length}, fullPromptChars=${fullPrompt.length}")
                } else if (mayUseRag) {
                    LlmLogger.i("RAG: no relevant note chunks; using general chat prompt")
                }

                var streamResult = runGenerationStream(
                    assistantIndex,
                    fullPrompt,
                    defaultMaxAnswerChars = promptProfile.maxAnswerChars,
                    maxAnswerCharsOverride = if (queryKind == UserPromptAugmenter.QueryKind.MATH) {
                        (promptProfile.maxAnswerChars * 2).coerceAtMost(1800)
                    } else {
                        null
                    },
                    isStale = ::stale,
                    queryKind = queryKind,
                )

                var emptyResponse = streamResult.receivedChunks == 0 || streamResult.answerChars == 0
                if (emptyResponse && usedRag) {
                    LlmLogger.w("RAG: empty response; retrying without note context")
                    clearAssistantSources(assistantIndex)
                    llmSession.resetConversation(responseTemperature)
                    val fallbackPrompt = FactualGuardrail.augmentForGeneralKnowledge(trimmed, queryKind)
                    setAssistantSources(
                        assistantIndex,
                        listOf(FactualGuardrail.sourceDisclaimerLabel(trimmed)),
                        QuestionRouter.AnswerKind.GENERAL_KNOWLEDGE,
                    )
                    streamResult = runGenerationStream(
                        assistantIndex,
                        fallbackPrompt,
                        defaultMaxAnswerChars = promptProfile.maxAnswerChars,
                        isStale = ::stale,
                        queryKind = queryKind,
                    )
                    emptyResponse = streamResult.receivedChunks == 0 || streamResult.answerChars == 0
                }

                if (emptyResponse) {
                    LlmLogger.w("LLM: empty response from model")
                }

                promoteThinkingToAnswerIfNeeded(assistantIndex)

                var currentAssistant = _uiState.value.messages.getOrNull(assistantIndex)
                if (currentAssistant != null &&
                    DeviceMemoryGuard.allowGreetingRetry(app) &&
                    GenericGreetingDetector.isGenericGreetingResponse(trimmed, currentAssistant.text)
                ) {
                    LlmLogger.w("UI: generic greeting instead of answer; retrying with direct prompt")
                    clearAssistantMessage(assistantIndex)
                    llmSession.resetConversation(responseTemperature)
                    val retryPrompt = buildString {
                        appendLine("Answer the student's question directly in 3-6 sentences.")
                        appendLine("No greetings or introductions. Plain text only.")
                        appendLine()
                        append(trimmed)
                    }
                    if (usedRag) {
                        clearAssistantSources(assistantIndex)
                        setAssistantSources(
                            assistantIndex,
                            listOf(FactualGuardrail.sourceDisclaimerLabel(trimmed)),
                            QuestionRouter.AnswerKind.GENERAL_KNOWLEDGE,
                        )
                    }
                    streamResult = runGenerationStream(
                        assistantIndex,
                        retryPrompt,
                        defaultMaxAnswerChars = promptProfile.maxAnswerChars,
                        isStale = ::stale,
                        queryKind = queryKind,
                    )
                    promoteThinkingToAnswerIfNeeded(assistantIndex)
                    currentAssistant = _uiState.value.messages.getOrNull(assistantIndex)
                }

                if (currentAssistant != null &&
                    GenericGreetingDetector.isGenericGreetingResponse(trimmed, currentAssistant.text)
                ) {
                    (BrazilHistoryFactRouter.tryAnswer(trimmed)
                        ?: BrazilCivicsFactRouter.tryAnswer(trimmed))?.let { factAnswer ->
                        LlmLogger.w("UI: replaced generic greeting with curriculum fact answer")
                        setAssistantMessage(
                            assistantIndex = assistantIndex,
                            message = factAnswer,
                            sourceNotes = listOf("Brasil — História e Cívica"),
                            answerKind = QuestionRouter.AnswerKind.HISTORY_FACT,
                        )
                        currentAssistant = _uiState.value.messages.getOrNull(assistantIndex)
                    }
                }

                sanitizeAssistantMessage(assistantIndex, queryKind = queryKind)

                var continuationRounds = 0
                val continuationLimit = DeviceMemoryGuard.continuationRoundLimit(app, snapshot.selectedModel, queryKind)
                while (continuationRounds < continuationLimit && llmSession.isLoaded) {
                    val assistantForContinuation = _uiState.value.messages.getOrNull(assistantIndex)
                        ?: break
                    val activeCap = promptProfile.maxAnswerChars * (continuationRounds + 1)
                    if (!needsContinuation(assistantForContinuation.text, activeCap)) break
                    LlmLogger.w(
                        "UI: incomplete response detected (${assistantForContinuation.text.length} chars, " +
                            "kind=$queryKind, round=${continuationRounds + 1}); requesting continuation",
                    )
                    val continuationCap = promptProfile.maxAnswerChars * (continuationRounds + 2)
                    try {
                        val continuationResult = runGenerationStream(
                            assistantIndex = assistantIndex,
                            useContinuation = true,
                            maxAnswerCharsOverride = continuationCap,
                            defaultMaxAnswerChars = promptProfile.maxAnswerChars,
                            isStale = ::stale,
                            queryKind = queryKind,
                        )
                        streamResult = StreamResult(
                            receivedChunks = streamResult.receivedChunks + continuationResult.receivedChunks,
                            answerChars = streamResult.answerChars + continuationResult.answerChars,
                            thinkingChars = streamResult.thinkingChars + continuationResult.thinkingChars,
                        )
                    } catch (e: TimeoutCancellationException) {
                        throw e
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        LlmLogger.e("UI: continuation round ${continuationRounds + 1} failed", e)
                        break
                    }
                    promoteThinkingToAnswerIfNeeded(assistantIndex)
                    continuationRounds++
                }

                val finalCap = promptProfile.maxAnswerChars * (continuationRounds + 1)
                sanitizeAssistantMessage(assistantIndex, finalCap, queryKind = queryKind)

                val assistantBeforeFill = _uiState.value.messages.getOrNull(assistantIndex)
                if (assistantBeforeFill != null &&
                    assistantBeforeFill.text.isNotBlank() &&
                    pendingRagSources.isNotEmpty()
                ) {
                    setAssistantSources(
                        assistantIndex,
                        pendingRagSources,
                        QuestionRouter.AnswerKind.LLM,
                    )
                }

                LlmLogger.i(
                    "UI: response generation complete (chunks=${streamResult.receivedChunks}, " +
                        "thinkingChars=${streamResult.thinkingChars}, answerChars=${streamResult.answerChars})",
                )

                val assistant = _uiState.value.messages.getOrNull(assistantIndex)
                if (assistant == null || assistant.text.isBlank()) {
                    clearAssistantSources(assistantIndex)
                    fillAssistantIfEmpty(
                        assistantIndex,
                        "No response from the model. Try a shorter question or turn RAG off.",
                    )
                } else {
                    withContext(Dispatchers.IO) {
                        chatMessageRepository.saveMessage(assistant, conversationId)
                        conversationRepository.touch(conversationId)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                LlmLogger.e("UI: response generation timed out", e)
                fillAssistantIfEmpty(
                    assistantIndex,
                    "Response timed out — the model is running slowly on CPU. Close other apps, wait for the spinner to finish, then try again.",
                )
            } catch (e: CancellationException) {
                if (stale()) return@launch
                LlmLogger.w("UI: response generation cancelled")
                val assistant = _uiState.value.messages.getOrNull(assistantIndex)
                if (assistant != null &&
                    assistant.text.isBlank() &&
                    assistant.thinkingText.isBlank()
                ) {
                    removeEmptyAssistantMessage(assistantIndex)
                }
                throw e
            } catch (e: OutOfMemoryError) {
                LlmLogger.e("UI: out of memory during generation", e)
                val retried = runCatching {
                    retryAfterOom(assistantIndex, trimmed, queryKind, responseTemperature, promptProfile)
                }.getOrDefault(false)
                if (!retried) {
                    fillAssistantIfEmpty(assistantIndex, DeviceMemoryGuard.oomRecoveryMessage(getApplication()))
                }
            } catch (e: Exception) {
                LlmLogger.e("UI: response generation failed", e)
                fillAssistantIfEmpty(assistantIndex, "Error: ${e.message ?: "Generation failed"}")
            } finally {
                if (stale()) return@launch
                val assistant = _uiState.value.messages.getOrNull(assistantIndex)
                if (assistant != null &&
                    assistant.role == MessageRole.Assistant &&
                    assistant.text.isBlank() &&
                    assistant.thinkingText.isBlank()
                ) {
                    fillAssistantIfEmpty(
                        assistantIndex,
                        "Could not generate a response. Try again or start a new chat.",
                    )
                }
                persistAssistantMessage(assistantIndex)
                refreshConversations()
                finishGenerationSession()
            }
            } finally {
                generationJob = null
                when (_uiState.value.modelState) {
                    ModelUiState.Generating -> {
                        if (stale()) {
                            if (assistantIndex >= 0) removeEmptyAssistantMessage(assistantIndex)
                            _uiState.update {
                                it.copy(
                                    modelState = if (llmSession.isLoaded) ModelUiState.Ready else ModelUiState.Idle,
                                )
                            }
                        } else {
                            if (assistantIndex >= 0) {
                                val assistant = _uiState.value.messages.getOrNull(assistantIndex)
                                if (assistant != null &&
                                    assistant.role == MessageRole.Assistant &&
                                    assistant.text.isBlank() &&
                                    assistant.thinkingText.isBlank()
                                ) {
                                    fillAssistantIfEmpty(
                                        assistantIndex,
                                        "Could not generate a response. Try again or start a new chat.",
                                    )
                                    persistAssistantMessage(assistantIndex)
                                    refreshConversations()
                                }
                            }
                            finishGenerationSession()
                        }
                    }
                    ModelUiState.LoadingModel -> {
                        _uiState.update {
                            it.copy(
                                modelState = if (llmSession.isLoaded) ModelUiState.Ready else ModelUiState.Idle,
                            )
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private suspend fun retryAfterOom(
        assistantIndex: Int,
        trimmed: String,
        queryKind: UserPromptAugmenter.QueryKind,
        temperature: Double,
        promptProfile: ModelPromptProfile,
    ): Boolean {
        LlmLogger.w("UI: OOM retry without RAG context")
        llmSession.close()
        ragKnowledgeManager.releaseMemoryForInference()
        val model = _uiState.value.selectedModel
        if (!ensureLlmLoaded(model)) return false
        llmSession.resetConversation(temperature)
        clearAssistantMessage(assistantIndex)
        val shortPrompt = FactualGuardrail.augmentForGeneralKnowledge(trimmed, queryKind)
            .take(DeviceMemoryGuard.effectiveMaxInputPromptChars(getApplication()) / 2)
        val result = runGenerationStream(
            assistantIndex,
            shortPrompt,
            defaultMaxAnswerChars = (promptProfile.maxAnswerChars * 2 / 3).coerceAtLeast(400),
            queryKind = queryKind,
        )
        return result.receivedChunks > 0 && result.answerChars > 0
    }

    private suspend fun persistAssistantMessage(assistantIndex: Int) {
        val assistant = _uiState.value.messages.getOrNull(assistantIndex) ?: return
        if (assistant.role != MessageRole.Assistant) return
        if (assistant.text.isBlank() && assistant.thinkingText.isBlank()) return
        val conversationId = _uiState.value.activeConversationId ?: return
        withContext(Dispatchers.IO) {
            chatMessageRepository.saveMessage(assistant, conversationId)
            conversationRepository.touch(conversationId)
        }
    }

    private suspend fun persistInProgressAssistantMessages(
        conversationId: String? = _uiState.value.activeConversationId,
        messages: List<ChatMessage> = _uiState.value.messages,
    ) {
        val id = conversationId ?: return
        val toSave = messages
            .filter { it.role == MessageRole.Assistant && (it.text.isNotBlank() || it.thinkingText.isNotBlank()) }
        withContext(Dispatchers.IO) {
            toSave.forEach { chatMessageRepository.saveMessage(it, id) }
            if (toSave.isNotEmpty()) {
                conversationRepository.touch(id)
            }
        }
    }

    private data class StreamResult(
        val receivedChunks: Int,
        val answerChars: Int,
        val thinkingChars: Int,
    )

    private suspend fun runGenerationStream(
        assistantIndex: Int,
        modelPrompt: String = "",
        useContinuation: Boolean = false,
        maxAnswerCharsOverride: Int? = null,
        defaultMaxAnswerChars: Int = _uiState.value.selectedModel.promptProfile.maxAnswerChars,
        isStale: () -> Boolean = { false },
        queryKind: UserPromptAugmenter.QueryKind = UserPromptAugmenter.QueryKind.GENERAL,
    ): StreamResult {
        val maxAnswerChars = maxAnswerCharsOverride ?: defaultMaxAnswerChars
        var receivedChunks = 0
        var answerChars = 0
        var thinkingChars = 0
        var firstChunkLogged = false
        var pendingAnswer = StringBuilder()
        var pendingThinking = StringBuilder()
        var chunksSinceUiFlush = 0
        var lastUiFlushAtMs = 0L
        var streamedAnswerLen = 0
        var generationCancelled = false
        val answerPrefixStripper = if (useContinuation) null else AssistantResponseSanitizer.Streaming()

        suspend fun flushPendingToUi(forceReplaceAnswer: String? = null) {
            if (isStale()) return
            val rawAnswer = forceReplaceAnswer ?: pendingAnswer.toString()
            val rawThinking = pendingThinking.toString()
            val answerText = if (forceReplaceAnswer != null) {
                StreamTextNormalizer.formatForDisplay(rawAnswer)
            } else {
                StreamTextNormalizer.formatStreamChunk(rawAnswer)
            }
            val thinkingText = StreamTextNormalizer.formatStreamChunk(rawThinking)
            if (answerText.isEmpty() && thinkingText.isEmpty()) return
            withContext(Dispatchers.Main) {
                _uiState.update { state ->
                    val updated = state.messages.toMutableList()
                    if (assistantIndex < updated.size) {
                        val current = updated[assistantIndex]
                        updated[assistantIndex] = current.copy(
                            thinkingText = if (forceReplaceAnswer != null) {
                                current.thinkingText
                            } else {
                                current.thinkingText + thinkingText
                            },
                            text = if (forceReplaceAnswer != null) {
                                answerText
                            } else {
                                current.text + answerText
                            },
                        )
                    }
                    state.copy(messages = updated)
                }
            }
            pendingAnswer.clear()
            pendingThinking.clear()
            chunksSinceUiFlush = 0
            lastUiFlushAtMs = SystemClock.elapsedRealtime()
        }

        fun shouldFlushStreamUi(): Boolean {
            if (chunksSinceUiFlush >= MobilePerformanceConfig.STREAM_UI_FLUSH_CHUNK_BATCH) {
                return true
            }
            if (chunksSinceUiFlush <= 0) return false
            val elapsed = SystemClock.elapsedRealtime() - lastUiFlushAtMs
            return elapsed >= MobilePerformanceConfig.STREAM_UI_FLUSH_INTERVAL_MS
        }

        fun capAnswerChunk(chunk: String): String {
            if (chunk.isEmpty() || streamedAnswerLen >= maxAnswerChars) return ""
            val room = maxAnswerChars - streamedAnswerLen
            val capped = if (chunk.length > room) chunk.take(room) else chunk
            streamedAnswerLen += capped.length
            if (streamedAnswerLen >= maxAnswerChars &&
                streamedAnswerLen >= MIN_ANSWER_CHARS_BEFORE_CANCEL &&
                !generationCancelled
            ) {
                // Soft cap only: stop updating UI but let LiteRT finish cleanly.
                // cancelProcess() mid-stream can crash the native runtime on some devices.
                generationCancelled = true
            }
            return capped
        }

        withTimeout(DeviceMemoryGuard.generationTimeoutMs(getApplication(), queryKind)) {
            val flow = if (useContinuation) {
                llmSession.sendContinuation()
            } else {
                llmSession.sendMessage(modelPrompt)
            }
            flow
                .catch { throw it }
                .collect { chunk ->
                    if (isStale()) return@collect

                    // Memory safety check: cancel if memory pressure detected during inference
                    val app = getApplication<Application>()
                    val availMb = DeviceMemoryGuard.availableRamMb(app)
                    val isCriticalMemory = availMb < 400
                    if (isCriticalMemory && receivedChunks > 0) {
                        LlmLogger.e(
                            "LLM: critical memory ($availMb MB available) during generation; " +
                                "stopping UI updates (native stream left to finish)",
                        )
                        generationCancelled = true
                        return@collect
                    }

                    receivedChunks++
                    if (chunk.replaceAnswer && chunk.answerText.isNotEmpty()) {
                        val tail = answerPrefixStripper?.flush().orEmpty()
                        if (tail.isNotEmpty()) {
                            pendingAnswer.append(tail)
                        }
                        flushPendingToUi()
                        val existing = (_uiState.value.messages.getOrNull(assistantIndex)?.text.orEmpty())
                            .ifBlank { pendingAnswer.toString() }
                        val rendered = AssistantResponseSanitizer.stripLeadingLabel(chunk.answerText)
                        val candidate = if (useContinuation) {
                            mergeContinuationAnswer(existing, rendered, pendingAnswer.toString())
                        } else {
                            pickBestAnswerText(existing, rendered)
                        }
                        val finalized = ResponsePostProcessor.finalize(candidate, maxAnswerChars, queryKind = queryKind)
                        flushPendingToUi(forceReplaceAnswer = finalized)
                        answerChars += candidate.length
                        streamedAnswerLen = finalized.length
                        pendingAnswer.clear()
                        if (!firstChunkLogged) {
                            firstChunkLogged = true
                            LlmLogger.i(
                                "UI: finalized rendered response (${finalized.length} chars)",
                            )
                        }
                        return@collect
                    }

                    if (generationCancelled) return@collect
                    val answerText = capAnswerChunk(
                        answerPrefixStripper?.take(chunk.answerText) ?: chunk.answerText,
                    )
                    val thinkingText = chunk.thinkingText
                    answerChars += answerText.length
                    thinkingChars += thinkingText.length
                    if (!firstChunkLogged && (answerText.isNotEmpty() || thinkingText.isNotEmpty())) {
                        firstChunkLogged = true
                        LlmLogger.i(
                            "UI: first response chunk (thinking=${thinkingText.length}, " +
                                "answer=${answerText.length} chars)",
                        )
                    }
                    if (answerText.isNotEmpty() || thinkingText.isNotEmpty()) {
                        pendingAnswer.append(answerText)
                        pendingThinking.append(thinkingText)
                        chunksSinceUiFlush++
                        if (shouldFlushStreamUi()) {
                            flushPendingToUi()
                        }
                    }
                }
            flushPendingToUi()
            val tailAnswer = answerPrefixStripper?.flush().orEmpty()
            if (tailAnswer.isNotEmpty()) {
                answerChars += tailAnswer.length
                pendingAnswer.append(tailAnswer)
                flushPendingToUi()
            }
        }
        if (generationCancelled) {
            markAssistantLengthCapped(assistantIndex)
        }
        return StreamResult(receivedChunks, answerChars, thinkingChars)
    }

    private fun markAssistantLengthCapped(assistantIndex: Int) {
        _uiState.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex < updated.size) {
                val current = updated[assistantIndex]
                val trimmed = current.text.trimEnd()
                if (trimmed.isNotEmpty() && !trimmed.endsWith("…") && !trimmed.endsWith("...")) {
                    updated[assistantIndex] = current.copy(text = "$trimmed…")
                }
            }
            state.copy(messages = updated)
        }
    }

    private fun clearAssistantMessage(assistantIndex: Int) {
        _uiState.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex < updated.size) {
                updated[assistantIndex] = updated[assistantIndex].copy(text = "", thinkingText = "")
            }
            state.copy(messages = updated)
        }
    }

    private fun promoteThinkingToAnswerIfNeeded(assistantIndex: Int) {
        if (!_uiState.value.selectedModel.disableThinking) return
        _uiState.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex >= updated.size) return@update state
            val current = updated[assistantIndex]
            if (current.text.isBlank() && current.thinkingText.isNotBlank()) {
                LlmLogger.i(
                    "UI: promoting thinking to answer (${current.thinkingText.length} chars)",
                )
                updated[assistantIndex] = current.copy(
                    text = current.thinkingText,
                    thinkingText = "",
                )
            }
            state.copy(messages = updated)
        }
    }

    private fun fillAssistantIfEmpty(assistantIndex: Int, message: String) {
        _uiState.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex < updated.size &&
                updated[assistantIndex].text.isEmpty() &&
                updated[assistantIndex].thinkingText.isEmpty()
            ) {
                updated[assistantIndex] = updated[assistantIndex].copy(text = message)
            }
            state.copy(messages = updated)
        }
    }

    private fun needsContinuation(text: String, maxAnswerChars: Int): Boolean =
        IncompleteResponseDetector.isIncomplete(text, maxAnswerChars)

    private fun pickBestAnswerText(existing: String, rendered: String): String {
        val normalizedRendered = StreamTextNormalizer.normalize(rendered)
        val normalizedExisting = StreamTextNormalizer.normalize(existing)
        if (normalizedExisting.isEmpty()) return normalizedRendered
        if (normalizedRendered.isEmpty()) return normalizedExisting
        val renderedScore = LlmMessageTextExtractor.textQualityScore(normalizedRendered)
        val existingScore = LlmMessageTextExtractor.textQualityScore(normalizedExisting)
        return if (renderedScore >= existingScore) normalizedRendered else normalizedExisting
    }

    private fun mergeContinuationAnswer(existing: String, rendered: String, pending: String): String {
        if (existing.isEmpty()) return rendered.ifBlank { pending }
        if (rendered.startsWith(existing)) return rendered
        val sharedPrefix = existing.commonPrefixWith(rendered)
        if (sharedPrefix.length >= existing.length * 3 / 4 && rendered.length > existing.length) {
            return rendered
        }
        val delta = pending.ifBlank { rendered }
        if (delta.isEmpty()) return existing
        val separator = when {
            existing.endsWith('\n') || delta.startsWith('\n') -> ""
            existing.endsWith(' ') || delta.startsWith(' ') -> ""
            else -> " "
        }
        return existing.trimEnd() + separator + delta.trimStart()
    }

    private fun sanitizeAssistantMessage(
        assistantIndex: Int,
        maxAnswerCharsOverride: Int? = null,
        enforceMaxLength: Boolean = true,
        queryKind: UserPromptAugmenter.QueryKind = UserPromptAugmenter.QueryKind.GENERAL,
    ) {
        val maxAnswerChars = maxAnswerCharsOverride
            ?: _uiState.value.selectedModel.promptProfile.maxAnswerChars
        _uiState.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex < updated.size) {
                val current = updated[assistantIndex]
                val sanitized = ResponsePostProcessor.finalize(
                    current.text,
                    maxAnswerChars,
                    enforceMaxLength,
                    queryKind,
                )
                if (sanitized != current.text) {
                    updated[assistantIndex] = current.copy(text = sanitized)
                }
            }
            state.copy(messages = updated)
        }
    }

    private fun setAssistantMessage(
        assistantIndex: Int,
        message: String,
        sourceNotes: List<String> = emptyList(),
        answerKind: QuestionRouter.AnswerKind? = null,
        queryKind: UserPromptAugmenter.QueryKind = UserPromptAugmenter.QueryKind.GENERAL,
    ) {
        _uiState.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex < updated.size) {
                updated[assistantIndex] = updated[assistantIndex].copy(
                    text = ResponsePostProcessor.finalize(
                        message,
                        _uiState.value.selectedModel.promptProfile.maxAnswerChars,
                        queryKind = queryKind,
                    ),
                    thinkingText = "",
                    sourceNotes = sourceNotes,
                    answerKind = answerKind,
                )
            }
            state.copy(messages = updated)
        }
    }

    private fun clearAssistantSources(assistantIndex: Int) {
        _uiState.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex < updated.size) {
                updated[assistantIndex] = updated[assistantIndex].copy(
                    sourceNotes = emptyList(),
                    answerKind = null,
                )
            }
            state.copy(messages = updated)
        }
    }

    private fun setAssistantSources(
        assistantIndex: Int,
        sourceNotes: List<String>,
        answerKind: QuestionRouter.AnswerKind,
    ) {
        _uiState.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex < updated.size) {
                updated[assistantIndex] = updated[assistantIndex].copy(
                    sourceNotes = sourceNotes,
                    answerKind = answerKind,
                )
            }
            state.copy(messages = updated)
        }
    }

    private fun newMessage(role: MessageRole, text: String): ChatMessage =
        ChatMessage(id = ++nextMessageId, role = role, text = text)

    override fun onCleared() {
        LlmMemoryCoordinator.unregister(memoryListener)
        idleUnloadJob?.cancel()
        generationJob?.cancel()
        llmSession.close()
        ragKnowledgeManager.close()
        super.onCleared()
    }
}
