package com.magic.useLLm

import com.magic.useLLm.data.DeviceMemoryGuard

data class LocalLlmModel(
    val id: String,
    val displayName: String,
    val subtitle: String,
    /**
     * Hugging Face model card, e.g. [google/gemma-3-1b-it](https://huggingface.co/google/gemma-3-1b-it).
     */
    val hfRepoId: String,
    /**
     * Repo that hosts the on-device `.litertlm` file when it differs from [hfRepoId].
     * Google’s repo ships safetensors; the LiteRT mobile bundle is published under litert-community.
     */
    val weightsRepoId: String = hfRepoId,
    val modelFilename: String,
    /**
     * Smaller KV-cache `.litertlm` for ≤6 GB devices (e.g. `ekv1280`).
     * When absent on Hugging Face, download falls back to [modelFilename].
     */
    val compactModelFilename: String? = null,
    /** Repos where the user must accept the license (same account as HF_TOKEN). */
    val licenseRepoIds: List<String>,
    val minFreeBytes: Long,
    val downloadSizeLabel: String,
    val disableThinking: Boolean = false,
    val systemPromptAsset: String = ChatDefaults.SYSTEM_PROMPT_ASSET,
    val preferGpuFirst: Boolean = false,
    val promptProfile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B,
    val maxNumTokens: Int = LlmContextLimits.MOBILE_DEFAULT_MAX_TOKENS,
) {
    fun downloadUrl(filename: String = modelFilename): String =
        "https://huggingface.co/$weightsRepoId/resolve/main/$filename"

    fun downloadUrl(): String = downloadUrl(modelFilename)

    val usesSeparateWeightsRepo: Boolean
        get() = weightsRepoId != hfRepoId

    val hasCompactVariant: Boolean
        get() = !compactModelFilename.isNullOrBlank()
}

object ModelCatalog {
    val GEMMA_4_E2B = LocalLlmModel(
        id = "gemma4_e2b_it",
        displayName = "Gemma 4 E2B IT",
        subtitle = "Best quality · needs more storage · ~2.5 GB",
        hfRepoId = "google/gemma-4-E2B-it",
        weightsRepoId = "litert-community/gemma-4-E2B-it-litert-lm",
        modelFilename = "gemma-4-E2B-it.litertlm",
        licenseRepoIds = listOf(
            "google/gemma-4-E2B-it",
            "litert-community/gemma-4-E2B-it-litert-lm",
        ),
        minFreeBytes = 3L * 1024 * 1024 * 1024,
        downloadSizeLabel = "~2.5 GB",
        preferGpuFirst = true,
        promptProfile = ModelPromptProfile.GEMMA_4_E2B,
        maxNumTokens = 4096,
    )

    val QWEN_2_5_1_5B = LocalLlmModel(
        id = "qwen2_5_1_5b_instruct",
        displayName = "Qwen2.5 1.5B Instruct",
        subtitle = "Recommended · balanced quality · ~1.5 GB",
        hfRepoId = "Qwen/Qwen2.5-1.5B-Instruct",
        weightsRepoId = "litert-community/Qwen2.5-1.5B-Instruct",
        modelFilename = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        compactModelFilename = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv1280.litertlm",
        licenseRepoIds = listOf(
            "Qwen/Qwen2.5-1.5B-Instruct",
            "litert-community/Qwen2.5-1.5B-Instruct",
        ),
        minFreeBytes = 2L * 1024 * 1024 * 1024,
        downloadSizeLabel = "~1.5 GB",
        preferGpuFirst = false,
        promptProfile = ModelPromptProfile.QWEN_2_5_1_5B_STANDARD,
        maxNumTokens = LlmContextLimits.EIGHT_GB_MAX_TOKENS,
    )

    /** https://huggingface.co/google/gemma-3-1b-it */
    val GEMMA_3_1B = LocalLlmModel(
        id = "gemma3_1b_it",
        displayName = "Gemma 3 1B IT",
        subtitle = "Fast · lightweight · ~560 MB",
        hfRepoId = "google/gemma-3-1b-it",
        weightsRepoId = "litert-community/Gemma3-1B-IT",
        modelFilename = "gemma3-1b-it-int4.litertlm",
        licenseRepoIds = listOf(
            "google/gemma-3-1b-it",
            "litert-community/Gemma3-1B-IT",
        ),
        minFreeBytes = 700L * 1024 * 1024,
        downloadSizeLabel = "~560 MB",
        promptProfile = ModelPromptProfile.GEMMA_3_1B,
    )

    val QWEN_3_0_6B = LocalLlmModel(
        id = "qwen3_0_6b",
        displayName = "Qwen3 0.6B",
        subtitle = "Qwen/Qwen3-0.6B · ~614 MB",
        hfRepoId = "Qwen/Qwen3-0.6B",
        weightsRepoId = "litert-community/Qwen3-0.6B",
        modelFilename = "Qwen3-0.6B.litertlm",
        licenseRepoIds = listOf(
            "Qwen/Qwen3-0.6B",
            "litert-community/Qwen3-0.6B",
        ),
        minFreeBytes = 650L * 1024 * 1024,
        downloadSizeLabel = "~614 MB",
        disableThinking = true,
        promptProfile = ModelPromptProfile.QWEN_3_0_6B,
    )

    val GEMMA_3_270M = LocalLlmModel(
        id = "gemma3_270m_it",
        displayName = "Gemma 3 270M IT",
        subtitle = "google/gemma-3-270m-it · ~290 MB · low-RAM",
        hfRepoId = "google/gemma-3-270m-it",
        weightsRepoId = "litert-community/gemma-3-270m-it",
        modelFilename = "gemma3-270m-it-q8.litertlm",
        licenseRepoIds = listOf(
            "google/gemma-3-270m-it",
            "litert-community/gemma-3-270m-it",
        ),
        minFreeBytes = 400L * 1024 * 1024,
        downloadSizeLabel = "~290 MB",
        systemPromptAsset = ChatDefaults.SYSTEM_PROMPT_COMPACT_ASSET,
        promptProfile = ModelPromptProfile.GEMMA_3_270M,
        maxNumTokens = 2048,
    )

    val all: List<LocalLlmModel> = listOf(
        GEMMA_4_E2B,
        QWEN_2_5_1_5B,
        GEMMA_3_1B,
        QWEN_3_0_6B,
        GEMMA_3_270M,
    )

    val default: LocalLlmModel = QWEN_2_5_1_5B

    fun byId(id: String): LocalLlmModel =
        all.find { it.id == id } ?: default

    fun availableForDevice(context: android.content.Context): List<LocalLlmModel> =
        DeviceMemoryGuard.availableModels(context)
}
