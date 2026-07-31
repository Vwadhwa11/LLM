package com.magic.useLLm.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.magic.useLLm.presentation.ui.ChatHistorySheet
import com.magic.useLLm.presentation.ui.ChatScreen
import com.magic.useLLm.presentation.ui.ModelSetupCard
import com.magic.useLLm.presentation.ui.RagNotesSheet
import com.magic.useLLm.presentation.viewmodel.ChatViewModel
import com.magic.useLLm.presentation.viewmodel.ModelUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatApp(
    viewModel: ChatViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val chatActive = uiState.modelState == ModelUiState.Ready ||
        uiState.modelState == ModelUiState.Generating ||
        uiState.modelState == ModelUiState.LoadingModel ||
        (uiState.modelState == ModelUiState.Idle && uiState.isModelOnDevice)
    val showChatToolbar = chatActive || uiState.messages.isNotEmpty()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (chatActive) {
                            uiState.selectedModel.displayName
                        } else {
                            "Local LLM Chat"
                        },
                    )
                },
                actions = {
                    if (showChatToolbar) {
                        IconButton(onClick = viewModel::startNewChat) {
                            Icon(
                                imageVector = Icons.Filled.AddComment,
                                contentDescription = "New chat",
                            )
                        }
                        IconButton(onClick = viewModel::openRagSheet) {
                            BadgedBox(
                                badge = {
                                    if (uiState.ragEnabled && uiState.ragChunkCount > 0) {
                                        Badge()
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = "Notes (RAG)",
                                )
                            }
                        }

                        IconButton(onClick = viewModel::openHistory) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = "Chat history",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!chatActive) {
                ModelSetupCard(
                    modelState = uiState.modelState,
                    selectedModel = uiState.selectedModel,
                    availableModels = uiState.availableModels,
                    isModelOnDevice = uiState.isModelOnDevice,
                    lowStorage = uiState.lowStorage,
                    systemPromptPreview = uiState.systemPromptPreview,
                    isEmbeddingOnDevice = uiState.isEmbeddingOnDevice,
                    embeddingState = uiState.embeddingState,
                    onSelectModel = viewModel::selectModel,
                    onPrimaryAction = viewModel::primaryAction,
                    onDownloadEmbedding = viewModel::downloadEmbeddingModel,
                    llmPausedForIndexing = uiState.llmPausedForIndexing,
                    ragIndexing = uiState.ragIndexing,
                    memoryTierLabel = uiState.memoryTierLabel,
                    modelUnloadedHint = uiState.modelUnloadedHint,
                    deferEmbeddingDownload = uiState.deferEmbeddingDownload,
                    modifier = Modifier.padding(12.dp),
                )
            }

            ChatScreen(
                messages = uiState.messages,
                modelState = uiState.modelState,
                selectedModel = uiState.selectedModel,
                availableModels = uiState.availableModels,
                isModelOnDevice = uiState.isModelOnDevice,
                modelUnloadedHint = uiState.modelUnloadedHint,
                supportsThinkingSplit = uiState.selectedModel.disableThinking,
                ragEnabled = uiState.ragEnabled,
                ragChunkCount = uiState.ragChunkCount,
                ragIndexing = uiState.ragIndexing,
                ragIndexingError = uiState.ragIndexingError,
                onSend = viewModel::sendMessage,
                onSelectModel = viewModel::selectModel,
                onSelectAndLoadModel = viewModel::selectAndLoadModel,
                isModelDownloaded = viewModel::isModelDownloaded,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
            )
        }

        RagNotesSheet(
            visible = uiState.ragSheetOpen,
            ragEnabled = uiState.ragEnabled,
            notes = uiState.ragNotes,
            ragChunkCount = uiState.ragChunkCount,
            ragIndexing = uiState.ragIndexing,
            ragIndexingError = uiState.ragIndexingError,
            isEmbeddingOnDevice = uiState.isEmbeddingOnDevice,
            userProfile = uiState.userProfile,
            onDismiss = viewModel::closeRagSheet,
            onRagEnabledChange = viewModel::setRagEnabled,
            onAddNote = viewModel::addRagNote,
            onImportDocument = viewModel::importRagDocument,
            onDeleteNote = viewModel::deleteRagNote,
            onSaveProfile = viewModel::saveUserProfile,
            onDownloadEmbedding = viewModel::downloadEmbeddingModel,
        )

        ChatHistorySheet(
            visible = uiState.historyOpen,
            conversations = uiState.conversations,
            activeConversationId = uiState.activeConversationId,
            onDismiss = viewModel::closeHistory,
            onSelectConversation = viewModel::selectConversation,
            onDeleteConversation = viewModel::deleteConversation,
        )
    }
}
