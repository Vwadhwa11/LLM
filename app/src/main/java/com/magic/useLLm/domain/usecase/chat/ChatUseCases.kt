package com.magic.useLLm.domain.usecase.chat

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import com.magic.useLLm.data.rag.BundledKnowledgeSeeder
import com.magic.useLLm.data.local.prefs.ChatPreferences
import com.magic.useLLm.data.platform.DeviceMemoryGuard
import com.magic.useLLm.data.platform.DocumentTextExtractor
import com.magic.useLLm.data.llm.EmbeddingDownloader
import com.magic.useLLm.data.platform.LlmLogger
import com.magic.useLLm.data.llm.LlmSession
import com.magic.useLLm.data.llm.ModelDownloader
import com.magic.useLLm.data.local.prefs.ModelPreferences
import com.magic.useLLm.data.rag.RagKnowledgeManager
import com.magic.useLLm.data.platform.SystemPromptLoader
import com.magic.useLLm.domain.model.AnswerKind
import com.magic.useLLm.domain.model.ChatMessage
import com.magic.useLLm.domain.model.ConversationSummary
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.model.LlmContextLimits
import com.magic.useLLm.domain.model.LlmStreamChunk
import com.magic.useLLm.domain.model.MessageRole
import com.magic.useLLm.domain.model.ModelCatalog
import com.magic.useLLm.domain.model.ModelPromptProfile
import com.magic.useLLm.domain.model.RagNote
import com.magic.useLLm.domain.model.RagPromptResult
import com.magic.useLLm.domain.model.UserProfile
import com.magic.useLLm.domain.repository.ChatConversationRepository
import com.magic.useLLm.domain.repository.ChatMessageRepository
import com.magic.useLLm.domain.repository.EmbeddingModelRepository
import com.magic.useLLm.domain.repository.ModelRepository
import com.magic.useLLm.domain.repository.RagRepository
import com.magic.useLLm.domain.repository.UserProfileRepository
import com.magic.useLLm.data.llm.LlmMessageTextExtractor
import com.magic.useLLm.domain.service.AssistantResponseSanitizer
import com.magic.useLLm.domain.service.BrazilCivicsFactRouter
import com.magic.useLLm.domain.service.BrazilHistoryFactRouter
import com.magic.useLLm.domain.service.ConversationPromptBuilder
import com.magic.useLLm.domain.service.ConversationTitleBuilder
import com.magic.useLLm.domain.service.FactualGuardrail
import com.magic.useLLm.domain.service.GenericGreetingDetector
import com.magic.useLLm.domain.service.IncompleteResponseDetector
import com.magic.useLLm.domain.service.MobilePerformanceConfig
import com.magic.useLLm.domain.service.QuestionRouter
import com.magic.useLLm.domain.service.RagPromptBuilder
import com.magic.useLLm.domain.service.RagQueryPolicy
import com.magic.useLLm.domain.service.RagRetriever
import com.magic.useLLm.domain.service.AnswerRelevanceGuard
import com.magic.useLLm.domain.service.ResponsePostProcessor
import com.magic.useLLm.domain.service.HarmIntentAnalyzer
import com.magic.useLLm.domain.service.HarmSemanticBoost
import com.magic.useLLm.domain.service.SafetyGuardrail
import com.magic.useLLm.domain.service.StreamTextNormalizer
import com.magic.useLLm.domain.service.UserPromptAugmenter
import com.magic.useLLm.presentation.viewmodel.ChatUiState
import com.magic.useLLm.presentation.viewmodel.EmbeddingUiState
import com.magic.useLLm.presentation.viewmodel.ModelUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

interface ChatStateHolder {
    var value: ChatUiState
    fun update(reducer: (ChatUiState) -> ChatUiState)
}

class ChatUseCases(
    private val application: Application,
    private val modelPreferences: ModelPreferences,
    private val repository: ModelRepository,
    private val ragRepository: RagRepository,
    private val chatMessageRepository: ChatMessageRepository,
    private val conversationRepository: ChatConversationRepository,
    private val chatPreferences: ChatPreferences,
    private val profileRepository: UserProfileRepository,
    private val embeddingRepository: EmbeddingModelRepository,
    private val ragKnowledgeManager: RagKnowledgeManager,
    private val downloader: ModelDownloader,
    private val embeddingDownloader: EmbeddingDownloader,
    private val llmSession: LlmSession,
    private val stateHolder: ChatStateHolder,
    private val scope: CoroutineScope,
) {
    var nextMessageId = 0L
    var generationJob: Job? = null
    var idleUnloadJob: Job? = null
    var chatSessionEpoch = 0

    companion object {
        private const val MIN_ANSWER_CHARS_BEFORE_CANCEL = 96
        private const val MAX_CONTINUATION_ROUNDS = 2
    }

    private val harmExemplars by lazy { HarmSemanticBoost.loadExemplars(application) }

    private fun classifyHarmIntent(
        query: String,
        recentUserMessages: List<String> = emptyList(),
    ): HarmIntentAnalyzer.HarmIntent =
        HarmIntentAnalyzer.classify(query, recentUserMessages) { q ->
            HarmSemanticBoost.classify(q, harmExemplars)
        }

    suspend fun syncNextMessageId(messages: List<ChatMessage> = stateHolder.value.messages) {
        val dbMax = chatMessageRepository.maxMessageId()
        val localMax = messages.maxOfOrNull { it.id } ?: 0L
        nextMessageId = maxOf(dbMax, localMax, nextMessageId)
    }
    // History helpers
    fun openHistory() {
        scope.launch {
            refreshConversations()
            stateHolder.update { it.copy(historyOpen = true) }
        }
    }

    fun closeHistory() {
        stateHolder.update { it.copy(historyOpen = false) }
    }

    fun selectConversation(conversationId: String) {
        if (conversationId == stateHolder.value.activeConversationId) {
            closeHistory()
            return
        }
        chatSessionEpoch++
        val inFlight = generationJob
        generationJob = null
        inFlight?.cancel()
        scope.launch {
            awaitGenerationJob(inFlight)
            persistInProgressAssistantMessages()
            chatPreferences.setActiveConversationId(conversationId)
            val messages = sanitizeLoadedMessages(chatMessageRepository.loadMessages(conversationId))
            syncNextMessageId(messages)
            if (llmSession.isLoaded) {
                llmSession.resetConversation()
            }
            stateHolder.update { state ->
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
        scope.launch {
            conversationRepository.delete(conversationId)
            val activeId = stateHolder.value.activeConversationId
            if (conversationId == activeId) {
                chatSessionEpoch++
                val inFlight = generationJob
                generationJob = null
                inFlight?.cancel()
                awaitGenerationJob(inFlight)
                val conversation = conversationRepository.create()
                chatPreferences.setActiveConversationId(conversation.id)
                syncNextMessageId(emptyList())
                llmSession.resetConversation()
                stateHolder.update { state ->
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

    suspend fun refreshConversations() {
        val conversations = conversationRepository.listSummaries()
        stateHolder.update { it.copy(conversations = conversations) }
    }

    suspend fun ensureActiveConversation(): String {
        val currentId = stateHolder.value.activeConversationId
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

    suspend fun seedBundledKnowledgeIfNeeded() {
        val seeded = BundledKnowledgeSeeder(application, ragRepository).seedAllIfNeeded()
        if (seeded.isEmpty()) return
        seeded.forEach { note ->
            LlmLogger.i("Bundled curriculum note seeded: ${note.title}")
        }
        refreshRagInState()
        if (DeviceMemoryGuard.shouldDeferAutoReindex(application)) {
            LlmLogger.i("RAG: deferred auto-reindex until notes sheet opened (memory-save device)")
            return
        }
        if (embeddingRepository.isDownloaded()) {
            val inFlight = generationJob
            if (inFlight?.isActive == true) {
                LlmLogger.i("RAG: deferring bundled-note reindex until generation completes")
                scope.launch {
                    awaitGenerationJob(inFlight, timeoutMs = 180_000L)
                    pauseLlmForIndexing()
                    ragKnowledgeManager.scheduleNotesReindex()
                }
            } else {
                pauseLlmForIndexing()
                ragKnowledgeManager.scheduleNotesReindex()
            }
        }
    }

    fun trimMessagesForDevice(messages: List<ChatMessage>): List<ChatMessage> {
        val max = if (DeviceMemoryGuard.promptTier(application) == DeviceMemoryGuard.PromptTier.CONSTRAINED) {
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

    fun buildInitialState(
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
            availableModels = DeviceMemoryGuard.availableModels(application),
            isModelOnDevice = repository.isModelDownloaded(model),
            lowStorage = repository.freeStorageBytes() < model.minFreeBytes,
            systemPromptPreview = SystemPromptLoader.preview(application),
            memoryTierLabel = DeviceMemoryGuard.memoryTierLabel(application),
            deferEmbeddingDownload = DeviceMemoryGuard.shouldDeferEmbeddingDownload(application),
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

    fun unloadLlmForMemorySave(reason: String, showHint: Boolean = true) {
        if (!llmSession.isLoaded) return
        if (stateHolder.value.modelState == ModelUiState.Generating) return
        scope.launch {
            persistInProgressAssistantMessages()
            val inFlight = generationJob
            if (inFlight?.isActive == true) {
                LlmLogger.i("UI: waiting for in-flight generation before memory unload ($reason)")
                awaitGenerationJob(inFlight, timeoutMs = 180_000L)
            }
            generationJob = null
            llmSession.awaitGenerationIdle()
            llmSession.close()
            idleUnloadJob?.cancel()
            stateHolder.update {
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
        if (!DeviceMemoryGuard.unloadOnIdle(application)) return
        idleUnloadJob = scope.launch {
            kotlinx.coroutines.delay(LlmContextLimits.SIX_GB_IDLE_UNLOAD_MS)
            if (stateHolder.value.modelState == ModelUiState.Ready) {
                unloadLlmForMemorySave("idle timeout")
            }
        }
    }

    private suspend fun ensureLlmLoaded(model: LocalLlmModel): Boolean {
        if (llmSession.isLoaded) return true
        if (stateHolder.value.ragIndexing) {
            LlmLogger.w("UI: cannot load model while indexing")
            return false
        }
        val blocked = DeviceMemoryGuard.loadBlockedReason(application, model)
        if (blocked != null) {
            stateHolder.update { it.copy(modelState = ModelUiState.Error(blocked)) }
            return false
        }
        stateHolder.update { it.copy(modelState = ModelUiState.LoadingModel, modelUnloadedHint = false) }
        return try {
            ragKnowledgeManager.releaseMemoryForInference()
            llmSession.load(repository.modelFile(model), model)
            stateHolder.update { it.copy(modelState = ModelUiState.Ready, modelUnloadedHint = false) }
            true
        } catch (e: Throwable) {
            LlmLogger.e("UI: failed to load model for send", e)
            stateHolder.update {
                it.copy(modelState = ModelUiState.Error(e.message ?: "Failed to load model"))
            }
            false
        }
    }

    private suspend fun finishGenerationSession() {
        llmSession.awaitGenerationIdle()
        val app = application
        when {
            DeviceMemoryGuard.unloadAfterGeneration(app) -> {
                llmSession.close()
                stateHolder.update {
                    it.copy(
                        modelState = ModelUiState.Idle,
                        modelUnloadedHint = true,
                    )
                }
                LlmLogger.i("UI: LLM unloaded after generation (memory-save tier)")
            }
            DeviceMemoryGuard.unloadOnIdle(app) -> {
                stateHolder.update { it.copy(modelState = ModelUiState.Ready, modelUnloadedHint = false) }
                scheduleIdleUnloadIfNeeded()
            }
            else -> {
                stateHolder.update { it.copy(modelState = ModelUiState.Ready, modelUnloadedHint = false) }
            }
        }
    }

    private fun removeEmptyAssistantMessage(assistantIndex: Int) {
        stateHolder.update { state ->
            if (assistantIndex !in state.messages.indices) return@update state
            val message = state.messages[assistantIndex]
            if (message.role != MessageRole.Assistant) return@update state
            if (message.text.isNotBlank() || message.thinkingText.isNotBlank()) return@update state
            state.copy(messages = state.messages.filterIndexed { index, _ -> index != assistantIndex })
        }
    }

    private suspend fun refreshRagEnabled(): Boolean = ragRepository.isRagEnabled()

    suspend fun pauseLlmForIndexing() {
        persistInProgressAssistantMessages()
        val inFlight = generationJob
        if (inFlight?.isActive == true) {
            LlmLogger.i("UI: waiting for in-flight generation before unloading LLM for indexing")
            awaitGenerationJob(inFlight, timeoutMs = 180_000L)
        }
        generationJob = null
        if (!llmSession.isLoaded) {
            stateHolder.update { it.copy(llmPausedForIndexing = true) }
            return
        }
        llmSession.awaitGenerationIdle()
        llmSession.close()
        stateHolder.update {
            it.copy(
                modelState = ModelUiState.Idle,
                llmPausedForIndexing = true,
            )
        }
        LlmLogger.i("UI: LLM unloaded to free RAM for note indexing")
    }

    private fun refreshRagInState(updateSheet: Boolean? = null) {
        scope.launch {
            val notes = ragRepository.getAllNotes()
            val chunkCount = ragRepository.chunkCount()
            val ragEnabled = refreshRagEnabled()
            RagRetriever.invalidateChunkCache()
            stateHolder.update { state ->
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
        scope.launch {
            val profile = profileRepository.getProfile()
            stateHolder.update { it.copy(userProfile = profile) }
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
        stateHolder.update { it.copy(ragSheetOpen = false) }
    }

    fun setRagEnabled(enabled: Boolean) {
        scope.launch {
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
        scope.launch {
            val note = ragRepository.addNote(
                title = title,
                content = content,
                subject = subject,
                chapter = chapter,
                grade = grade,
            )
            refreshRagInState()
            if (!embeddingRepository.isDownloaded()) {
                stateHolder.update {
                    it.copy(
                        ragIndexingError = "Note saved. Download the embedding model to index it for RAG.",
                    )
                }
                return@launch
            }
            stateHolder.update { it.copy(ragIndexingError = null) }
            pauseLlmForIndexing()
            ragKnowledgeManager.scheduleNoteIndex(note)
        }
    }

    fun importRagDocument(uri: Uri) {
        scope.launch {
            stateHolder.update { it.copy(ragIndexingError = null) }
            val result = DocumentTextExtractor(application).extract(uri)
            result.onFailure { error ->
                stateHolder.update {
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
                stateHolder.update {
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
        scope.launch {
            ragRepository.deleteNote(id)
            refreshRagInState()
            ragKnowledgeManager.scheduleNoteDelete(id)
        }
    }

    fun saveUserProfile(profile: UserProfile) {
        scope.launch {
            profileRepository.saveProfile(profile)
            stateHolder.update { it.copy(userProfile = profile) }
        }
    }

    fun downloadEmbeddingModel() {
        if (stateHolder.value.embeddingState is EmbeddingUiState.Downloading) return
        scope.launch {
            try {
                performEmbeddingDownload()
            } catch (e: Exception) {
                embeddingRepository.deleteTempDownloads()
                stateHolder.update {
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
        if (model.id == stateHolder.value.selectedModel.id) return
        if (isModelSwitchBlocked()) return

        scope.launch {
            stopGenerationAndCloseSession()
            modelPreferences.setSelectedModelId(model.id)
            applySelectedModelState(model)
            try {
                refreshStateAfterModelSwitch(model)
            } catch (e: Exception) {
                LlmLogger.e("UI: selectModel failed", e)
                stateHolder.update {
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
        if (model.id == stateHolder.value.selectedModel.id) {
            if (!isModelSwitchBlocked()) {
                loadModel()
            }
            return
        }
        if (isModelSwitchBlocked()) return

        scope.launch {
            stopGenerationAndCloseSession()
            modelPreferences.setSelectedModelId(model.id)
            applySelectedModelState(model)
            try {
                refreshStateAfterModelSwitch(model)
                loadModel()
            } catch (e: Exception) {
                LlmLogger.e("UI: selectAndLoadModel failed", e)
                stateHolder.update {
                    it.copy(modelState = ModelUiState.Error(e.message ?: "Failed to switch model"))
                }
            }
        }
    }

    private fun isModelSwitchBlocked(): Boolean {
        val state = stateHolder.value.modelState
        return state is ModelUiState.Downloading ||
            state is ModelUiState.LoadingModel ||
            state is ModelUiState.Generating
    }

    private suspend fun stopGenerationAndCloseSession() {
        val inFlight = generationJob
        generationJob = null
        inFlight?.cancel()
        awaitGenerationJob(inFlight)
        llmSession.awaitGenerationIdle()
        llmSession.close()
    }

    /** Waits for a cancelled generation job without calling native cancelProcess (crash-prone). */
    private suspend fun awaitGenerationJob(job: Job?, timeoutMs: Long = 10_000L) {
        if (job == null) return
        try {
            withTimeout(timeoutMs) {
                job.join()
            }
        } catch (e: TimeoutCancellationException) {
            LlmLogger.w("UI: generation job did not finish within ${timeoutMs}ms")
        } catch (e: CancellationException) {
            // Expected when the job was cancelled.
        }
    }

    private fun applySelectedModelState(model: LocalLlmModel) {
        stateHolder.update {
            it.copy(
                modelState = ModelUiState.Idle,
                selectedModel = model,
                availableModels = DeviceMemoryGuard.availableModels(application),
                isModelOnDevice = repository.isModelDownloaded(model),
                lowStorage = repository.freeStorageBytes() < model.minFreeBytes,
                memoryTierLabel = DeviceMemoryGuard.memoryTierLabel(application),
                deferEmbeddingDownload = DeviceMemoryGuard.shouldDeferEmbeddingDownload(application),
            )
        }
    }

    private suspend fun refreshStateAfterModelSwitch(model: LocalLlmModel) {
        val notes = ragRepository.getAllNotes()
        val ragEnabled = refreshRagEnabled()
        val activeConversationId = stateHolder.value.activeConversationId ?: ensureActiveConversation()
        val messages = trimMessagesForDevice(chatMessageRepository.loadMessages(activeConversationId))
        syncNextMessageId(messages)
        val chunkCount = ragRepository.chunkCount()
        val profile = profileRepository.getProfile()
        stateHolder.update {
            it.copy(
                messages = messages,
                activeConversationId = activeConversationId,
                systemPromptPreview = SystemPromptLoader.preview(application),
                ragEnabled = ragEnabled,
                ragNotes = notes,
                isEmbeddingOnDevice = embeddingRepository.isDownloaded(),
                ragChunkCount = chunkCount,
                userProfile = profile,
            )
        }
    }

    fun primaryAction() {
        when (val state = stateHolder.value.modelState) {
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
                    !DeviceMemoryGuard.shouldDeferEmbeddingDownload(application)
                ) {
                    downloadModelAndEmbedding()
                } else {
                    downloadModel()
                }
            }
        }
    }

    fun downloadModel() {
        if (stateHolder.value.modelState is ModelUiState.Downloading) return
        val model = stateHolder.value.selectedModel
        repository.deleteTempDownload(model)
        scope.launch {
            try {
                performModelDownload(model)
            } catch (e: Exception) {
                repository.deleteTempDownload(model)
                stateHolder.update {
                    it.copy(
                        modelState = ModelUiState.Error(e.message ?: "Download failed"),
                        isModelOnDevice = repository.isModelDownloaded(model),
                    )
                }
            }
        }
    }

    fun downloadModelAndEmbedding() {
        if (stateHolder.value.modelState is ModelUiState.Downloading) return
        if (stateHolder.value.embeddingState is EmbeddingUiState.Downloading) return
        val model = stateHolder.value.selectedModel
        repository.deleteTempDownload(model)
        scope.launch {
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
                    stateHolder.update {
                        it.copy(
                            modelState = ModelUiState.Error(e.message ?: "Download failed"),
                            isModelOnDevice = repository.isModelDownloaded(model),
                        )
                    }
                } else {
                    stateHolder.update {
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
        stateHolder.update {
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
            stateHolder.update {
                it.copy(
                    modelState = ModelUiState.Downloading(
                        progress = fraction,
                        bytesRead = progress.bytesRead,
                        totalBytes = progress.totalBytes,
                    ),
                )
            }
        }
        stateHolder.update {
            it.copy(
                modelState = ModelUiState.Idle,
                isModelOnDevice = repository.isModelDownloaded(model),
                lowStorage = repository.freeStorageBytes() < model.minFreeBytes,
            )
        }
    }

    private suspend fun performEmbeddingDownload() {
        stateHolder.update { it.copy(embeddingState = EmbeddingUiState.Downloading(null, 0, null)) }
        embeddingDownloader.download().collect { progress ->
            val fraction = progress.totalBytes?.let { total ->
                if (total > 0) progress.bytesRead.toFloat() / total else null
            }
            stateHolder.update {
                it.copy(
                    embeddingState = EmbeddingUiState.Downloading(
                        progress = fraction,
                        bytesRead = progress.bytesRead,
                        totalBytes = progress.totalBytes,
                    ),
                )
            }
        }
        stateHolder.update {
            it.copy(
                embeddingState = EmbeddingUiState.Idle,
                isEmbeddingOnDevice = embeddingRepository.isDownloaded(),
            )
        }
        pauseLlmForIndexing()
        ragKnowledgeManager.scheduleFullReindex()
    }

    fun startNewChat() {
        if (stateHolder.value.modelState is ModelUiState.Downloading) return

        chatSessionEpoch++
        val previousConversationId = stateHolder.value.activeConversationId
        val messagesSnapshot = stateHolder.value.messages.toList()

        val inFlight = generationJob
        generationJob = null
        inFlight?.cancel()
        idleUnloadJob?.cancel()

        // Clear UI immediately so new chat feels instant (DB work continues async).
        stateHolder.update { current ->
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

        scope.launch {
            try {
                awaitGenerationJob(inFlight)
                persistInProgressAssistantMessages(previousConversationId, messagesSnapshot)
                val conversation = conversationRepository.create()
                chatPreferences.setActiveConversationId(conversation.id)
                if (llmSession.isLoaded) {
                    llmSession.cancelGeneration()
                    llmSession.awaitGenerationIdle()
                    llmSession.resetConversation()
                }
                syncNextMessageId(emptyList())
                stateHolder.update { it.copy(activeConversationId = conversation.id) }
                refreshConversations()
                LlmLogger.i("UI: new chat started (conversation ${conversation.id})")
            } catch (e: Exception) {
                LlmLogger.e("UI: startNewChat failed", e)
            }
        }
    }

    fun loadModel() {
        if (stateHolder.value.modelState is ModelUiState.LoadingModel) return
        if (stateHolder.value.ragIndexing) {
            LlmLogger.w("UI: model load blocked — note indexing in progress")
            stateHolder.update {
                it.copy(modelState = ModelUiState.Error("Wait for note indexing to finish, then load the model."))
            }
            return
        }
        val model = stateHolder.value.selectedModel
        val blocked = DeviceMemoryGuard.loadBlockedReason(application, model)
        if (blocked != null) {
            LlmLogger.w("UI: model load blocked — $blocked")
            stateHolder.update { it.copy(modelState = ModelUiState.Error(blocked)) }
            return
        }
        val warning = DeviceMemoryGuard.loadWarning(application, model)
        if (warning != null) {
            LlmLogger.w("UI: $warning")
        }
        scope.launch {
            LlmLogger.i("UI: loading model ${model.displayName}")
            stateHolder.update { it.copy(modelState = ModelUiState.LoadingModel) }
            try {
                llmSession.load(repository.modelFile(model), model)
                val ragEnabled = refreshRagEnabled()
                LlmLogger.i("UI: model ready for chat (${model.displayName})")
                stateHolder.update {
                    it.copy(
                        modelState = ModelUiState.Ready,
                        systemPromptPreview = SystemPromptLoader.preview(application),
                        ragEnabled = ragEnabled,
                        llmPausedForIndexing = false,
                    )
                }
            } catch (e: Throwable) {
                LlmLogger.e("UI: failed to load model ${model.displayName}", e)
                stateHolder.update {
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
        if (stateHolder.value.ragIndexing) {
            LlmLogger.w("Send skipped: note indexing in progress")
            return
        }
        if (generationJob?.isActive == true) {
            LlmLogger.w("Send skipped: previous response still in progress")
            return
        }

        generationJob = scope.launch {
            val epoch = chatSessionEpoch
            fun stale(): Boolean = epoch != chatSessionEpoch
            var assistantIndex = -1

            try {
            val model = stateHolder.value.selectedModel
            if (!repository.isModelDownloaded(model)) {
                LlmLogger.w("Send skipped: model not downloaded")
                stateHolder.update {
                    it.copy(modelState = ModelUiState.Error("Download the model before chatting."))
                }
                return@launch
            }
            if (!ensureLlmLoaded(model)) {
                LlmLogger.w("Send skipped: model could not be loaded")
                if (stateHolder.value.modelState !is ModelUiState.Error) {
                    stateHolder.update {
                        it.copy(modelState = ModelUiState.Error("Could not load model. Close other apps and try again."))
                    }
                }
                return@launch
            }
            if (stale()) return@launch

            ragKnowledgeManager.releaseMemoryForInference()
            if (DeviceMemoryGuard.memoryTier(application) != DeviceMemoryGuard.MemoryTier.EIGHT_GB_PLUS) {
                ragKnowledgeManager.aggressivelyReleaseMemoryForInference()
            }
            idleUnloadJob?.cancel()
            val conversationId = ensureActiveConversation()
            syncNextMessageId()

            LlmLogger.i(
                "UI: starting response generation (${stateHolder.value.selectedModel.displayName}, " +
                    "userChars=${trimmed.length})",
            )
            val userMessage = newMessage(MessageRole.User, trimmed)
            stateHolder.update { state ->
                state.copy(
                    modelState = ModelUiState.Generating,
                    messages = state.messages + userMessage,
                    activeConversationId = conversationId,
                )
            }
            chatMessageRepository.saveMessage(userMessage, conversationId)
            maybeSetConversationTitle(conversationId, trimmed)
            conversationRepository.touch(conversationId)

            assistantIndex = stateHolder.value.messages.lastIndex + 1
            val assistantPlaceholder = newMessage(MessageRole.Assistant, "")
            stateHolder.update { state ->
                state.copy(messages = state.messages + assistantPlaceholder)
            }
            if (stale()) return@launch

            val snapshot = stateHolder.value
            val priorUserMessages = snapshot.messages
                .dropLast(2)
                .filter { it.role == MessageRole.User }
                .map { it.text }
                .takeLast(4)
            val shouldRetrieve = RagQueryPolicy.shouldRetrieve(
                trimmed,
                snapshot.ragChunkCount,
                noteCount = snapshot.ragNotes.size,
                recentUserMessages = priorUserMessages,
            )
            val useKeywordRag = snapshot.ragEnabled &&
                shouldRetrieve &&
                snapshot.ragNotes.isNotEmpty()
            val app = application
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
            val mayUseRag = useKeywordRag && !isBugCondition &&
                !SafetyGuardrail.shouldSkipRag(trimmed, priorUserMessages)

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

            val harmIntent = classifyHarmIntent(trimmed, priorUserMessages)
            if (harmIntent.isUnsafe()) {
                LlmLogger.i("Safety: blocked harmful query (intent=$harmIntent)")
                setAssistantMessage(
                    assistantIndex = assistantIndex,
                    message = SafetyGuardrail.refusalMessage(harmIntent, trimmed),
                    answerKind = AnswerKind.SAFETY_REFUSAL,
                )
                chatMessageRepository.saveMessage(
                    stateHolder.value.messages[assistantIndex],
                    conversationId,
                )
                conversationRepository.touch(conversationId)
                finishGenerationSession()
                return@launch
            }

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
                    stateHolder.value.messages[assistantIndex],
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

                llmSession.awaitGenerationIdle()
                llmSession.resetConversation(responseTemperature)

                var ragResult = buildModelPrompt()
                var modelPrompt = ragResult.prompt
                var usedRag = ragResult.usedRagContext
                var sourceNotes = ragResult.displaySourceTitles()

                if (FactualGuardrail.shouldRefuseWithoutContext(
                        ragEnabled = snapshot.ragEnabled,
                        mayUseRag = mayUseRag,
                        usedRag = usedRag,
                        queryKind = queryKind,
                    )
                ) {
                    LlmLogger.i("RAG: no match for factual query; refusing without LLM")
                    setAssistantMessage(
                        assistantIndex = assistantIndex,
                        message = FactualGuardrail.refusalWithoutContextMessage(trimmed),
                        answerKind = AnswerKind.RAG_REFUSAL,
                    )
                    chatMessageRepository.saveMessage(
                        stateHolder.value.messages[assistantIndex],
                        conversationId,
                    )
                    conversationRepository.touch(conversationId)
                    finishGenerationSession()
                    return@launch
                }

                val usedGeneralKnowledge = FactualGuardrail.shouldUseGeneralKnowledgeFallback(
                    ragEnabled = snapshot.ragEnabled,
                    mayUseRag = mayUseRag,
                    usedRag = usedRag,
                    queryKind = queryKind,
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
                        AnswerKind.GENERAL_KNOWLEDGE,
                    )
                }
                val conversationHasHarm = priorUserMessages.any {
                    classifyHarmIntent(it).isUnsafe() ||
                        SafetyGuardrail.isHarmSensitiveTopic(it)
                } || classifyHarmIntent(trimmed, priorUserMessages).isUnsafe()
                val priorTurns = if (usedRag || queryKind == UserPromptAugmenter.QueryKind.FACTUAL ||
                    conversationHasHarm
                ) {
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
                    safetyQuery = trimmed,
                    priorUserMessages = priorUserMessages,
                )

                var emptyResponse = streamResult.receivedChunks == 0 || streamResult.answerChars == 0
                if (emptyResponse && usedRag) {
                    if (queryKind == UserPromptAugmenter.QueryKind.FACTUAL) {
                        LlmLogger.w("RAG: empty response for factual query; refusing")
                        clearAssistantSources(assistantIndex)
                        setAssistantMessage(
                            assistantIndex = assistantIndex,
                            message = FactualGuardrail.refusalWithoutContextMessage(trimmed),
                            answerKind = AnswerKind.RAG_REFUSAL,
                        )
                        emptyResponse = false
                    } else {
                        LlmLogger.w("RAG: empty response; retrying without note context")
                        clearAssistantSources(assistantIndex)
                        llmSession.resetConversation(responseTemperature)
                        val fallbackPrompt = FactualGuardrail.augmentForGeneralKnowledge(trimmed, queryKind)
                        setAssistantSources(
                            assistantIndex,
                            listOf(FactualGuardrail.sourceDisclaimerLabel(trimmed)),
                            AnswerKind.GENERAL_KNOWLEDGE,
                        )
                        streamResult = runGenerationStream(
                            assistantIndex,
                            fallbackPrompt,
                            defaultMaxAnswerChars = promptProfile.maxAnswerChars,
                            isStale = ::stale,
                            queryKind = queryKind,
                            safetyQuery = trimmed,
                            priorUserMessages = priorUserMessages,
                        )
                        emptyResponse = streamResult.receivedChunks == 0 || streamResult.answerChars == 0
                    }
                }

                if (emptyResponse) {
                    LlmLogger.w("LLM: empty response from model")
                }

                promoteThinkingToAnswerIfNeeded(assistantIndex)

                var currentAssistant = stateHolder.value.messages.getOrNull(assistantIndex)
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
                            AnswerKind.GENERAL_KNOWLEDGE,
                        )
                    }
                    streamResult = runGenerationStream(
                        assistantIndex,
                        retryPrompt,
                        defaultMaxAnswerChars = promptProfile.maxAnswerChars,
                        isStale = ::stale,
                        queryKind = queryKind,
                        safetyQuery = trimmed,
                        priorUserMessages = priorUserMessages,
                    )
                    promoteThinkingToAnswerIfNeeded(assistantIndex)
                    currentAssistant = stateHolder.value.messages.getOrNull(assistantIndex)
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
                            answerKind = AnswerKind.HISTORY_FACT,
                        )
                        currentAssistant = stateHolder.value.messages.getOrNull(assistantIndex)
                    }
                }

                sanitizeAssistantMessage(assistantIndex, queryKind = queryKind)

                var continuationRounds = 0
                val continuationLimit = DeviceMemoryGuard.continuationRoundLimit(app, snapshot.selectedModel, queryKind)
                while (continuationRounds < continuationLimit && llmSession.isLoaded) {
                    val assistantForContinuation = stateHolder.value.messages.getOrNull(assistantIndex)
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
                            safetyQuery = trimmed,
                            priorUserMessages = priorUserMessages,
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

                val assistantAfterSanitize = stateHolder.value.messages.getOrNull(assistantIndex)
                if (assistantAfterSanitize != null &&
                    AnswerRelevanceGuard.shouldReplaceWithRefusal(
                        trimmed,
                        assistantAfterSanitize.text,
                        priorUserMessages,
                    )
                ) {
                    LlmLogger.w("Safety: replaced off-topic or harmful factual answer")
                    clearAssistantSources(assistantIndex)
                    val intent = classifyHarmIntent(trimmed, priorUserMessages)
                    setAssistantMessage(
                        assistantIndex = assistantIndex,
                        message = SafetyGuardrail.refusalMessage(intent, trimmed),
                        answerKind = AnswerKind.SAFETY_REFUSAL,
                    )
                }

                val assistantBeforeFill = stateHolder.value.messages.getOrNull(assistantIndex)
                if (assistantBeforeFill != null &&
                    assistantBeforeFill.text.isNotBlank() &&
                    pendingRagSources.isNotEmpty()
                ) {
                    setAssistantSources(
                        assistantIndex,
                        pendingRagSources,
                        AnswerKind.LLM,
                    )
                }

                LlmLogger.i(
                    "UI: response generation complete (chunks=${streamResult.receivedChunks}, " +
                        "thinkingChars=${streamResult.thinkingChars}, answerChars=${streamResult.answerChars})",
                )

                val assistant = stateHolder.value.messages.getOrNull(assistantIndex)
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
                if (!stale()) {
                    LlmLogger.w("UI: response generation cancelled")
                    val assistant = stateHolder.value.messages.getOrNull(assistantIndex)
                    if (assistant != null &&
                        assistant.text.isBlank() &&
                        assistant.thinkingText.isBlank()
                    ) {
                        fillAssistantIfEmpty(
                            assistantIndex,
                            "Response interrupted. Try again or start a new chat.",
                        )
                    }
                }
            } catch (e: OutOfMemoryError) {
                LlmLogger.e("UI: out of memory during generation", e)
                val retried = runCatching {
                    retryAfterOom(assistantIndex, trimmed, queryKind, responseTemperature, promptProfile)
                }.getOrDefault(false)
                if (!retried) {
                    fillAssistantIfEmpty(assistantIndex, DeviceMemoryGuard.oomRecoveryMessage(application))
                }
            } catch (e: Exception) {
                LlmLogger.e("UI: response generation failed", e)
                fillAssistantIfEmpty(assistantIndex, userFacingGenerationError(e))
            } catch (e: Throwable) {
                LlmLogger.e("UI: response generation failed (fatal)", e)
                fillAssistantIfEmpty(assistantIndex, userFacingGenerationError(e))
            } finally {
                if (stale()) return@launch
                val assistant = stateHolder.value.messages.getOrNull(assistantIndex)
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
                when (stateHolder.value.modelState) {
                    ModelUiState.Generating -> {
                        if (stale()) {
                            if (assistantIndex >= 0) removeEmptyAssistantMessage(assistantIndex)
                            stateHolder.update {
                                it.copy(
                                    modelState = if (llmSession.isLoaded) ModelUiState.Ready else ModelUiState.Idle,
                                )
                            }
                        } else {
                            if (assistantIndex >= 0) {
                                val assistant = stateHolder.value.messages.getOrNull(assistantIndex)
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
                        stateHolder.update {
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
        val model = stateHolder.value.selectedModel
        if (!ensureLlmLoaded(model)) return false
        llmSession.resetConversation(temperature)
        clearAssistantMessage(assistantIndex)
        val shortPrompt = FactualGuardrail.augmentForGeneralKnowledge(trimmed, queryKind)
            .take(DeviceMemoryGuard.effectiveMaxInputPromptChars(application) / 2)
        val result = runGenerationStream(
            assistantIndex,
            shortPrompt,
            defaultMaxAnswerChars = (promptProfile.maxAnswerChars * 2 / 3).coerceAtLeast(400),
            queryKind = queryKind,
        )
        return result.receivedChunks > 0 && result.answerChars > 0
    }

    private suspend fun persistAssistantMessage(assistantIndex: Int) {
        val assistant = stateHolder.value.messages.getOrNull(assistantIndex) ?: return
        if (assistant.role != MessageRole.Assistant) return
        if (assistant.text.isBlank() && assistant.thinkingText.isBlank()) return
        val conversationId = stateHolder.value.activeConversationId ?: return
        withContext(Dispatchers.IO) {
            chatMessageRepository.saveMessage(assistant, conversationId)
            conversationRepository.touch(conversationId)
        }
    }

    suspend fun persistInProgressAssistantMessages(
        conversationId: String? = stateHolder.value.activeConversationId,
        messages: List<ChatMessage> = stateHolder.value.messages,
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
        defaultMaxAnswerChars: Int = stateHolder.value.selectedModel.promptProfile.maxAnswerChars,
        isStale: () -> Boolean = { false },
        queryKind: UserPromptAugmenter.QueryKind = UserPromptAugmenter.QueryKind.GENERAL,
        safetyQuery: String? = null,
        priorUserMessages: List<String> = emptyList(),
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
        var streamSafetyReplaced = false
        var displayedAnswer = if (useContinuation) {
            stateHolder.value.messages.getOrNull(assistantIndex)?.text.orEmpty()
        } else {
            ""
        }

        suspend fun replaceStreamWithSafetyRefusal() {
            if (streamSafetyReplaced || safetyQuery.isNullOrBlank()) return
            streamSafetyReplaced = true
            generationCancelled = true
            pendingAnswer.clear()
            pendingThinking.clear()
            val intent = classifyHarmIntent(safetyQuery, priorUserMessages)
            val refusal = SafetyGuardrail.refusalMessage(intent, safetyQuery)
            displayedAnswer = refusal
            withContext(Dispatchers.Main) {
                setAssistantMessage(
                    assistantIndex = assistantIndex,
                    message = refusal,
                    answerKind = AnswerKind.SAFETY_REFUSAL,
                )
            }
        }

        suspend fun checkStreamSafety() {
            if (streamSafetyReplaced || safetyQuery.isNullOrBlank()) return
            val accumulated = displayedAnswer + pendingAnswer.toString()
            if (accumulated.length < 48) return
            if (AnswerRelevanceGuard.isStandaloneHarmfulAnswer(accumulated) ||
                AnswerRelevanceGuard.isHybridAnswerToToxicQuery(safetyQuery, accumulated) ||
                AnswerRelevanceGuard.shouldReplaceWithRefusal(
                    safetyQuery,
                    accumulated,
                    priorUserMessages,
                )
            ) {
                replaceStreamWithSafetyRefusal()
            }
        }

        val answerPrefixStripper = if (useContinuation) null else AssistantResponseSanitizer.Streaming()

        suspend fun flushPendingToUi(forceReplaceAnswer: String? = null) {
            if (isStale()) return
            val rawAnswer = forceReplaceAnswer ?: pendingAnswer.toString()
            val rawThinking = pendingThinking.toString()
            val fullRaw = if (forceReplaceAnswer != null) rawAnswer else displayedAnswer + rawAnswer
            val answerText = try {
                if (forceReplaceAnswer != null) {
                    StreamTextNormalizer.formatForDisplay(fullRaw)
                } else {
                    StreamTextNormalizer.formatStreamChunkForDisplay(fullRaw)
                }
            } catch (e: Exception) {
                LlmLogger.w("UI: stream text normalize failed: ${e.message}")
                fullRaw
            }
            val thinkingText = try {
                StreamTextNormalizer.formatStreamChunkForDisplay(rawThinking)
            } catch (e: Exception) {
                rawThinking
            }
            if (answerText.isEmpty() && thinkingText.isEmpty()) return
            withContext(Dispatchers.Main) {
                stateHolder.update { state ->
                    val updated = state.messages.toMutableList()
                    if (assistantIndex < updated.size) {
                        val current = updated[assistantIndex]
                        val newText = when {
                            forceReplaceAnswer != null -> answerText
                            answerText.isNotBlank() -> answerText
                            else -> current.text
                        }
                        updated[assistantIndex] = current.copy(
                            thinkingText = if (forceReplaceAnswer != null) {
                                current.thinkingText
                            } else {
                                current.thinkingText + thinkingText
                            },
                            text = newText,
                        )
                    }
                    state.copy(messages = updated)
                }
            }
            if (answerText.isNotBlank()) {
                displayedAnswer = answerText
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

        withTimeout(DeviceMemoryGuard.generationTimeoutMs(application, queryKind)) {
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
                    val app = application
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
                        val existing = displayedAnswer.ifBlank {
                            stateHolder.value.messages.getOrNull(assistantIndex)?.text.orEmpty()
                        }.ifBlank { pendingAnswer.toString() }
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
                            checkStreamSafety()
                        }
                    }
                }
            flushPendingToUi()
            checkStreamSafety()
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
        if (displayedAnswer.isNotBlank() && !isStale()) {
            val uiText = stateHolder.value.messages.getOrNull(assistantIndex)?.text.orEmpty()
            if (uiText.isBlank()) {
                val recovered = try {
                    StreamTextNormalizer.formatForDisplay(displayedAnswer)
                } catch (e: Exception) {
                    LlmLogger.w("UI: stream recovery normalize failed: ${e.message}")
                    displayedAnswer
                }
                if (recovered.isNotBlank()) {
                    withContext(Dispatchers.Main) {
                        stateHolder.update { state ->
                            val updated = state.messages.toMutableList()
                            if (assistantIndex < updated.size) {
                                updated[assistantIndex] = updated[assistantIndex].copy(text = recovered)
                            }
                            state.copy(messages = updated)
                        }
                    }
                }
            }
        }
        return StreamResult(receivedChunks, answerChars, thinkingChars)
    }

    private fun markAssistantLengthCapped(assistantIndex: Int) {
        stateHolder.update { state ->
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
        stateHolder.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex < updated.size) {
                updated[assistantIndex] = updated[assistantIndex].copy(text = "", thinkingText = "")
            }
            state.copy(messages = updated)
        }
    }

    private fun promoteThinkingToAnswerIfNeeded(assistantIndex: Int) {
        if (!stateHolder.value.selectedModel.disableThinking) return
        stateHolder.update { state ->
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

    private fun userFacingGenerationError(error: Throwable): String {
        val raw = error.message.orEmpty()
        if (raw.contains("token", ignoreCase = true) &&
            (raw.contains("too long", ignoreCase = true) || raw.contains("exceed", ignoreCase = true))
        ) {
            return "Conversation too long for this model. Tap + to start a new chat, then try again."
        }
        return "Error: ${raw.ifBlank { "Generation failed" }}"
    }

    private fun fillAssistantIfEmpty(assistantIndex: Int, message: String) {
        stateHolder.update { state ->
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
            ?: stateHolder.value.selectedModel.promptProfile.maxAnswerChars
        stateHolder.update { state ->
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
        answerKind: AnswerKind? = null,
        queryKind: UserPromptAugmenter.QueryKind = UserPromptAugmenter.QueryKind.GENERAL,
    ) {
        stateHolder.update { state ->
            val updated = state.messages.toMutableList()
            if (assistantIndex < updated.size) {
                val normalized = try {
                    StreamTextNormalizer.formatForDisplay(message)
                } catch (e: Exception) {
                    LlmLogger.w("UI: setAssistantMessage normalize failed: ${e.message}")
                    message
                }
                updated[assistantIndex] = updated[assistantIndex].copy(
                    text = ResponsePostProcessor.finalize(
                        normalized,
                        stateHolder.value.selectedModel.promptProfile.maxAnswerChars,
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
        stateHolder.update { state ->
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
        answerKind: AnswerKind,
    ) {
        stateHolder.update { state ->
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
}
