package com.magic.useLLm.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.magic.useLLm.LocalLlmModel
import com.magic.useLLm.data.QueryLanguage
import com.magic.useLLm.data.QuestionRouter
import com.magic.useLLm.viewmodel.ChatMessage
import com.magic.useLLm.viewmodel.MessageRole
import com.magic.useLLm.viewmodel.ModelUiState

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    modelState: ModelUiState,
    selectedModel: LocalLlmModel,
    availableModels: List<LocalLlmModel>,
    isModelOnDevice: Boolean = false,
    modelUnloadedHint: Boolean = false,
    supportsThinkingSplit: Boolean,
    ragEnabled: Boolean = false,
    ragChunkCount: Int = 0,
    ragIndexing: Boolean = false,
    ragIndexingError: String? = null,
    onSend: (String) -> Unit,
    onSelectModel: (LocalLlmModel) -> Unit,
    onSelectAndLoadModel: (LocalLlmModel) -> Unit,
    isModelDownloaded: (LocalLlmModel) -> Boolean,
    modifier: Modifier = Modifier,
) {
    var input by remember { mutableStateOf("") }
    var showModelSheet by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val chatEnabled = (
        modelState == ModelUiState.Ready ||
            modelState == ModelUiState.Generating ||
            modelState == ModelUiState.LoadingModel ||
            (modelState == ModelUiState.Idle && isModelOnDevice) ||
            (modelState is ModelUiState.Error && isModelOnDevice)
        ) && !ragIndexing
    val sending = modelState == ModelUiState.Generating || modelState == ModelUiState.LoadingModel

    val visibleMessages = messages.filter { message ->
        message.role == MessageRole.User ||
            message.text.isNotBlank() ||
            message.thinkingText.isNotBlank()
    }

    LaunchedEffect(visibleMessages.size, sending, visibleMessages.lastOrNull()?.text?.length) {
        if (visibleMessages.isNotEmpty()) {
            var lastIndex = visibleMessages.lastIndex
            if (chatEnabled && ragEnabled && (ragChunkCount > 0 || ragIndexing || ragIndexingError != null)) {
                lastIndex += 1
            }
            if (sending) {
                lastIndex += 1
            }
            if (sending) {
                listState.scrollToItem(lastIndex)
            } else {
                listState.animateScrollToItem(lastIndex)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (chatEnabled && ragEnabled && (ragChunkCount > 0 || ragIndexing || ragIndexingError != null)) {
                item(key = "rag_banner") {
                    val bannerText = when {
                        ragIndexingError != null -> "RAG indexing failed: $ragIndexingError"
                        ragIndexing ->
                            "Indexing notes — chat paused and model unloaded to save memory…"
                        else ->
                            "RAG on · $ragChunkCount note chunk(s)"
                    }
                    Surface(
                        color = if (ragIndexingError != null) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }

            items(visibleMessages, key = { it.id }) { message ->
                MessageBubble(
                    message = message,
                    showThinking = supportsThinkingSplit && message.role == MessageRole.Assistant,
                )
            }

            if (sending) {
                item(key = "typing") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(8.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Model chip row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                horizontalArrangement = Arrangement.Start,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .combinedClickable(onClick = { showModelSheet = true })
                        .padding(end = 8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (modelState == ModelUiState.LoadingModel) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Text(
                                text = selectedModel.displayName,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Icon(
                                imageVector = Icons.Filled.ExpandMore,
                                contentDescription = "Switch model",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Input row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    enabled = chatEnabled && !sending,
                    placeholder = { Text("Ask a question…") },
                    maxLines = 4,
                )
                TextButton(
                    onClick = {
                        val text = input.trim()
                        if (text.isNotEmpty()) {
                            onSend(text)
                            input = ""
                        }
                    },
                    enabled = chatEnabled && !sending && input.isNotBlank(),
                ) {
                    Text("Send")
                }
            }
        }

        if (showModelSheet) {
            ModalBottomSheet(
                onDismissRequest = { showModelSheet = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Text(
                        text = "Switch model",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )

                    availableModels.forEach { model ->
                        val isSelected = model.id == selectedModel.id
                        val modelOnDevice = isModelDownloaded(model)
                        val statusText = when {
                            isSelected && modelState == ModelUiState.Ready -> "loaded"
                            modelOnDevice -> "on device"
                            else -> "not downloaded"
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (modelOnDevice) {
                                            onSelectAndLoadModel(model)
                                        } else {
                                            onSelectModel(model)
                                        }
                                        showModelSheet = false
                                    },
                                )
                                .padding(vertical = 12.dp, horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // Radio button
                            Surface(
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                },
                                shape = androidx.compose.foundation.shape.CircleShape,
                                modifier = Modifier.size(20.dp),
                            ) {}

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = model.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }

                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    showThinking: Boolean,
) {
    val isUser = message.role == MessageRole.User
    val containerColor = if (isUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val context = LocalContext.current
    var showCopyButton by remember { mutableStateOf(false) }
    val copyText = buildString {
        if (showThinking && message.thinkingText.isNotEmpty()) append(message.thinkingText).append("\n\n")
        append(message.text)
    }.trim()

    Column(modifier = Modifier.fillMaxWidth()) {
        // User messages: right-aligned, narrower bubble (≤75% width)
        // Assistant messages: left-aligned, wider bubble (≤92% width)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom,
        ) {
            // Copy icon on the left of assistant bubbles
            if (!isUser && showCopyButton) {
                IconButton(
                    onClick = {
                        copyToClipboard(context, copyText)
                        showCopyButton = false
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(
                    when {
                        isUser -> 0.75f          // user: compact, right-aligned
                        showCopyButton -> 0.85f  // assistant with copy icon visible
                        else -> 0.92f            // assistant: wide for readability
                    },
                ),
            ) {
                Surface(
                    color = containerColor,
                    shape = if (isUser) {
                        MaterialTheme.shapes.large
                    } else {
                        MaterialTheme.shapes.medium
                    },
                    modifier = Modifier
                        .align(if (isUser) Alignment.CenterEnd else Alignment.CenterStart)
                        .combinedClickable(
                            onClick = { showCopyButton = false },
                            onLongClick = { if (copyText.isNotEmpty()) showCopyButton = !showCopyButton },
                        ),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        if (showThinking && message.thinkingText.isNotEmpty()) {
                            Text(
                                text = message.thinkingText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                        if (message.text.isNotEmpty()) {
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        if (!isUser && message.text.isNotEmpty()) {
                            val sourceLabel = formatSourceLabel(message)
                            if (sourceLabel.isNotEmpty()) {
                                Text(
                                    text = sourceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Copy icon on the right of user bubbles
            if (isUser && showCopyButton) {
                IconButton(
                    onClick = {
                        copyToClipboard(context, copyText)
                        showCopyButton = false
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("message", text))
}

private fun formatSourceLabel(message: ChatMessage): String {
    val sources = message.sourceNotes.joinToString(", ")
    val portuguese = message.text.isNotEmpty() && QueryLanguage.isPortuguese(message.text)
    return when (message.answerKind) {
        QuestionRouter.AnswerKind.MATH_TOOL ->
            if (portuguese) "Calculado com ferramenta de matemática" else "Calculated with math tool"
        QuestionRouter.AnswerKind.SCIENCE_TOOL ->
            if (portuguese) "Calculado com fórmulas de física/química" else "Calculated with science formulas"
        QuestionRouter.AnswerKind.HISTORY_FACT,
        QuestionRouter.AnswerKind.CIVICS_FACT,
        ->
            if (portuguese) "Resposta das notas de história/cívica" else "Answer from history/civics notes"
        QuestionRouter.AnswerKind.WORLD_LEADERS_FACT ->
            if (portuguese) "Resposta de referência sobre líderes mundiais" else "Answer from world leaders reference"
        QuestionRouter.AnswerKind.GENERAL_KNOWLEDGE ->
            sources
        QuestionRouter.AnswerKind.RAG_REFUSAL ->
            if (portuguese) "Sem notas de estudo relevantes" else "No relevant study notes"
        QuestionRouter.AnswerKind.LLM, null ->
            if (sources.isBlank()) "" else if (portuguese) "Baseado em: $sources" else "Based on: $sources"
    }
}
