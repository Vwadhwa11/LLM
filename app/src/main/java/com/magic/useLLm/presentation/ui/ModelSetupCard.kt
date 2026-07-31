package com.magic.useLLm.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.model.EmbeddingModelCatalog
import com.magic.useLLm.presentation.viewmodel.EmbeddingUiState
import com.magic.useLLm.presentation.viewmodel.ModelUiState
import kotlin.math.roundToInt

/**
 * A UI component that allows users to select, download, and load LLM and embedding models.
 *
 * This card handles the display of available models, their status (downloading, loading, ready, etc.),
 * and provides primary actions for managing these models.
 *
 * @param modelState The current state of the LLM model (e.g., [ModelUiState.Downloading], [ModelUiState.Ready]).
 * @param selectedModel The currently selected [LocalLlmModel].
 * @param availableModels A list of all available [LocalLlmModel] options.
 * @param isModelOnDevice Whether the selected LLM model is already downloaded to the device.
 * @param lowStorage Whether the device is running low on storage space.
 * @param systemPromptPreview A short preview of the current system prompt.
 * @param isEmbeddingOnDevice Whether the embedding model is already downloaded to the device.
 * @param embeddingState The current state of the embedding model.
 * @param onSelectModel Callback invoked when a new model is selected from the list.
 * @param onPrimaryAction Callback invoked for the main action (Download or Load model).
 * @param onDownloadEmbedding Callback invoked to start downloading the embedding model.
 * @param modifier The [Modifier] to be applied to this composable.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModelSetupCard(
    modelState: ModelUiState,
    selectedModel: LocalLlmModel,
    availableModels: List<LocalLlmModel>,
    isModelOnDevice: Boolean,
    lowStorage: Boolean,
    systemPromptPreview: String,
    isEmbeddingOnDevice: Boolean = false,
    embeddingState: EmbeddingUiState = EmbeddingUiState.Idle,
    onSelectModel: (LocalLlmModel) -> Unit,
    onPrimaryAction: () -> Unit,
    onDownloadEmbedding: () -> Unit = {},
    llmPausedForIndexing: Boolean = false,
    ragIndexing: Boolean = false,
    memoryTierLabel: String? = null,
    modelUnloadedHint: Boolean = false,
    deferEmbeddingDownload: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val embeddingModel = EmbeddingModelCatalog.default
    val needsBothDownloads = !isModelOnDevice && !isEmbeddingOnDevice && !deferEmbeddingDownload
    val combinedModelStep = modelState is ModelUiState.Downloading && !isModelOnDevice && !isEmbeddingOnDevice
    val combinedEmbeddingStep = embeddingState is EmbeddingUiState.Downloading && isModelOnDevice && !isEmbeddingOnDevice
    val selectionEnabled = modelState !is ModelUiState.Downloading &&
        modelState !is ModelUiState.LoadingModel &&
        modelState !is ModelUiState.Generating

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Choose a model",
                style = MaterialTheme.typography.titleMedium,
            )

            memoryTierLabel?.let { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }

            if (modelUnloadedHint && isModelOnDevice) {
                Text(
                    text = "Model unloaded to save memory — your next message will reload it (~5 s).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                availableModels.forEach { model ->
                    FilterChip(
                        selected = model.id == selectedModel.id,
                        onClick = { onSelectModel(model) },
                        enabled = selectionEnabled,
                        label = { Text(model.displayName) },
                    )
                }
            }

            Text(
                text = "${selectedModel.displayName} — ${selectedModel.subtitle}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Hugging Face: ${selectedModel.hfRepoId}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (selectedModel.usesSeparateWeightsRepo) {
                Text(
                    text = "On-device file: ${selectedModel.modelFilename} (LiteRT build of ${selectedModel.hfRepoId})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (systemPromptPreview.isNotEmpty()) {
                Text(
                    text = "System prompt: $systemPromptPreview",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (lowStorage) {
                Text(
                    text = "Low storage: ensure at least ${selectedModel.downloadSizeLabel} free before downloading.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (ragIndexing) {
                Text(
                    text = "Indexing notes — chat model unloaded to reduce heat and memory use.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            } else if (llmPausedForIndexing && isModelOnDevice) {
                Text(
                    text = "Indexing finished. Tap Load model to resume chat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            when (modelState) {
                is ModelUiState.Downloading -> {
                    val progress = modelState.progress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val stepPrefix = if (combinedModelStep) "(1/2) " else ""
                        Text(
                            text = "${stepPrefix}Downloading ${selectedModel.displayName}… ${(progress * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        val mb = modelState.bytesRead / (1024 * 1024)
                        val stepPrefix = if (combinedModelStep) "(1/2) " else ""
                        Text(
                            text = "${stepPrefix}Downloading ${selectedModel.displayName}… $mb MB",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                is ModelUiState.LoadingModel -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = "Loading ${selectedModel.displayName}… this may take up to 15 seconds.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                is ModelUiState.Error -> {
                    Text(
                        text = modelState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                else -> {
                    val status = when {
                        modelState is ModelUiState.Ready ->
                            "${selectedModel.displayName} loaded — start chatting below."
                        isModelOnDevice ->
                            "${selectedModel.displayName} downloaded. Tap Load model to start."
                        needsBothDownloads ->
                            "Download chat model (${selectedModel.downloadSizeLabel}), then load offline. " +
                                "Embedding model downloads separately when you open Notes."
                        else ->
                            "Download ${selectedModel.displayName} once (${selectedModel.downloadSizeLabel}), then load offline."
                    }
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            val buttonEnabled = modelState !is ModelUiState.Downloading &&
                modelState !is ModelUiState.LoadingModel &&
                modelState !is ModelUiState.Ready &&
                embeddingState !is EmbeddingUiState.Downloading &&
                !ragIndexing

            val buttonLabel = when {
                modelState is ModelUiState.Error && isModelOnDevice -> "Retry load"
                modelState is ModelUiState.Error -> if (needsBothDownloads) "Retry download all" else "Retry download"
                isModelOnDevice -> "Load model"
                needsBothDownloads -> "Download all models"
                else -> "Download model"
            }

            Button(
                onClick = onPrimaryAction,
                enabled = buttonEnabled,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(buttonLabel)
            }

            Text(
                text = "Semantic RAG (multilingual-e5-small)",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                text = "${embeddingModel.displayName} — ${embeddingModel.downloadSizeLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (embeddingState) {
                is EmbeddingUiState.Downloading -> {
                    val progress = embeddingState.progress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    val stepPrefix = if (combinedEmbeddingStep) "(2/2) " else ""
                    Text(
                        text = "${stepPrefix}Downloading embedding model…",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                is EmbeddingUiState.Error -> {
                    Text(
                        text = embeddingState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                else -> {
                    Text(
                        text = when {
                            isEmbeddingOnDevice ->
                                "Embedding model ready for on-device RAG."
                            needsBothDownloads ->
                                "Included in the download above for semantic search over your notes."
                            else ->
                                "Required for semantic search over your notes."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!needsBothDownloads) {
                Button(
                    onClick = onDownloadEmbedding,
                    enabled = !isEmbeddingOnDevice && embeddingState !is EmbeddingUiState.Downloading,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (isEmbeddingOnDevice) "Embedding model downloaded" else "Download embedding model")
                }
            }
        }
    }
}
