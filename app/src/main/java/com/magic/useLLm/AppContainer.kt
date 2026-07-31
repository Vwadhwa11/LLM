package com.magic.useLLm

import android.app.Application
import com.magic.useLLm.data.local.prefs.ChatPreferences
import com.magic.useLLm.data.llm.EmbeddingDownloader
import com.magic.useLLm.data.llm.LlmSession
import com.magic.useLLm.data.llm.ModelDownloader
import com.magic.useLLm.data.local.prefs.ModelPreferences
import com.magic.useLLm.data.rag.RagKnowledgeManager
import com.magic.useLLm.data.repository.ChatConversationRepositoryImpl
import com.magic.useLLm.data.repository.ChatMessageRepositoryImpl
import com.magic.useLLm.data.repository.EmbeddingModelRepositoryImpl
import com.magic.useLLm.data.repository.ModelRepositoryImpl
import com.magic.useLLm.data.repository.RagRepositoryImpl
import com.magic.useLLm.data.repository.UserProfileRepositoryImpl
import com.magic.useLLm.domain.repository.ChatConversationRepository
import com.magic.useLLm.domain.repository.ChatMessageRepository
import com.magic.useLLm.domain.repository.EmbeddingModelRepository
import com.magic.useLLm.domain.repository.ModelRepository
import com.magic.useLLm.domain.repository.RagRepository
import com.magic.useLLm.domain.repository.UserProfileRepository
import com.magic.useLLm.domain.usecase.chat.ChatStateHolder
import com.magic.useLLm.domain.usecase.chat.ChatUseCases
import com.magic.useLLm.domain.usecase.chat.ConversationUseCase
import com.magic.useLLm.domain.usecase.chat.EmbeddingSetupUseCase
import com.magic.useLLm.domain.usecase.chat.InitializeChatUseCase
import com.magic.useLLm.domain.usecase.chat.ModelSetupUseCase
import com.magic.useLLm.domain.usecase.chat.RagNotesUseCase
import com.magic.useLLm.domain.usecase.chat.SendChatMessageUseCase
import com.magic.useLLm.domain.usecase.chat.UserProfileUseCase
import kotlinx.coroutines.CoroutineScope

/**
 * Manual composition root for layered architecture wiring.
 */
class AppContainer(app: Application) {
    private val application = app

    val modelPreferences: ModelPreferences by lazy { ModelPreferences(application) }
    val chatPreferences: ChatPreferences by lazy { ChatPreferences(application) }

    val modelRepository: ModelRepository by lazy {
        ModelRepositoryImpl(application, modelPreferences)
    }
    val ragRepository: RagRepository by lazy { RagRepositoryImpl(application) }
    val chatMessageRepository: ChatMessageRepository by lazy {
        ChatMessageRepositoryImpl(application)
    }
    val conversationRepository: ChatConversationRepository by lazy {
        ChatConversationRepositoryImpl(application)
    }
    val profileRepository: UserProfileRepository by lazy {
        UserProfileRepositoryImpl(application)
    }
    val embeddingRepository: EmbeddingModelRepository by lazy {
        EmbeddingModelRepositoryImpl(application)
    }
    val ragKnowledgeManager: RagKnowledgeManager by lazy {
        RagKnowledgeManager(application)
    }

    private val llmSession: LlmSession by lazy { LlmSession(application) }
    private val modelDownloader: ModelDownloader by lazy { ModelDownloader(modelRepository) }
    private val embeddingDownloader: EmbeddingDownloader by lazy { EmbeddingDownloader(embeddingRepository) }

    fun createChatUseCases(stateHolder: ChatStateHolder, scope: CoroutineScope): ChatUseCases =
        ChatUseCases(
            application = application,
            modelPreferences = modelPreferences,
            repository = modelRepository,
            ragRepository = ragRepository,
            chatMessageRepository = chatMessageRepository,
            conversationRepository = conversationRepository,
            chatPreferences = chatPreferences,
            profileRepository = profileRepository,
            embeddingRepository = embeddingRepository,
            ragKnowledgeManager = ragKnowledgeManager,
            downloader = modelDownloader,
            embeddingDownloader = embeddingDownloader,
            llmSession = llmSession,
            stateHolder = stateHolder,
            scope = scope,
        )

    fun initializeChatUseCase(chat: ChatUseCases) = InitializeChatUseCase(chat)
    fun conversationUseCase(chat: ChatUseCases) = ConversationUseCase(chat)
    fun sendChatMessageUseCase(chat: ChatUseCases) = SendChatMessageUseCase(chat)
    fun ragNotesUseCase(chat: ChatUseCases) = RagNotesUseCase(chat)
    fun modelSetupUseCase(chat: ChatUseCases) = ModelSetupUseCase(chat)
    fun embeddingSetupUseCase(chat: ChatUseCases) = EmbeddingSetupUseCase(chat)
    fun userProfileUseCase(chat: ChatUseCases) = UserProfileUseCase(chat)
}
