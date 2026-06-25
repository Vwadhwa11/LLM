package com.magic.useLLm.data.platform

import com.magic.useLLm.domain.service.MobilePerformanceConfig
import com.magic.useLLm.domain.service.UserPromptAugmenter
import android.app.ActivityManager
import android.content.Context
import com.magic.useLLm.domain.model.ChatDefaults
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.model.LlmContextLimits
import com.magic.useLLm.domain.model.ModelCatalog
import com.magic.useLLm.domain.model.ModelPromptProfile

/**
 * RAM tier detection and per-tier tuning for LLM + RAG workloads.
 */
object DeviceMemoryGuard {

    enum class MemoryTier {
        FOUR_GB,
        SIX_GB,
        EIGHT_GB_PLUS,
        ;

        val usesCompactArtifact: Boolean
            get() = this != EIGHT_GB_PLUS

        val maxNumTokens: Int
            get() = when (this) {
                FOUR_GB -> LlmContextLimits.FOUR_GB_MAX_TOKENS
                SIX_GB -> LlmContextLimits.SIX_GB_MAX_TOKENS
                EIGHT_GB_PLUS -> LlmContextLimits.EIGHT_GB_MAX_TOKENS
            }

        val maxInputPromptChars: Int
            get() = when (this) {
                FOUR_GB -> LlmContextLimits.FOUR_GB_MAX_INPUT_PROMPT_CHARS
                SIX_GB -> LlmContextLimits.SIX_GB_MAX_INPUT_PROMPT_CHARS
                EIGHT_GB_PLUS -> LlmContextLimits.EIGHT_GB_MAX_INPUT_PROMPT_CHARS
            }

        val reservedOutputTokens: Int
            get() = when (this) {
                FOUR_GB -> LlmContextLimits.FOUR_GB_RESERVED_OUTPUT_TOKENS
                SIX_GB -> LlmContextLimits.SIX_GB_RESERVED_OUTPUT_TOKENS
                EIGHT_GB_PLUS -> LlmContextLimits.EIGHT_GB_RESERVED_OUTPUT_TOKENS
            }
    }

    enum class PromptTier {
        CONSTRAINED,
        STANDARD,
    }

    private const val LARGE_MODEL_MIN_FREE_BYTES = 2L * 1024 * 1024 * 1024
    private const val CRITICAL_AVAILABLE_MB = 350
    private const val FOUR_GB_LOAD_MIN_AVAILABLE_MB = 1500
    private const val SIX_GB_LOAD_MIN_AVAILABLE_MB = 1200
    private const val PROMPT_TIER_THRESHOLD_MB = 5120

    fun memoryTier(context: Context): MemoryTier = when {
        totalRamMb(context) <= 4096 -> MemoryTier.FOUR_GB
        totalRamMb(context) <= 6144 -> MemoryTier.SIX_GB
        else -> MemoryTier.EIGHT_GB_PLUS
    }

    fun promptTier(context: Context): PromptTier =
        if (totalRamMb(context) <= PROMPT_TIER_THRESHOLD_MB) PromptTier.CONSTRAINED else PromptTier.STANDARD

    fun totalRamMb(context: Context): Long = memoryInfo(context).totalMem / (1024 * 1024)

    fun availableRamMb(context: Context): Long =
        memoryInfo(context).availMem.coerceAtLeast(0L) / (1024 * 1024)

    fun isConstrainedDevice(context: Context): Boolean {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        if (activityManager.isLowRamDevice) return true
        return totalRamMb(context) <= 6144
    }

    fun isLowMemory(context: Context): Boolean {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = memoryInfo(context)
        if (info.lowMemory) return true
        if (activityManager.isLowRamDevice) return true

        val availMb = info.availMem / (1024 * 1024)
        val totalMb = info.totalMem / (1024 * 1024)
        return when {
            totalMb <= 4096 -> availMb < 1200
            totalMb <= 6144 -> availMb < 1400
            else -> availMb < 800
        }
    }

    fun isLargeModel(model: LocalLlmModel): Boolean =
        model.minFreeBytes >= LARGE_MODEL_MIN_FREE_BYTES

    fun shouldDeferEmbeddingDownload(context: Context): Boolean =
        memoryTier(context) != MemoryTier.EIGHT_GB_PLUS

    fun shouldDeferAutoReindex(context: Context): Boolean =
        memoryTier(context) != MemoryTier.EIGHT_GB_PLUS

    fun maxChunksPerDocument(context: Context): Int =
        if (memoryTier(context) == MemoryTier.FOUR_GB) 25 else MobilePerformanceConfig.MAX_CHUNKS_PER_DOCUMENT

    fun availableModels(context: Context): List<LocalLlmModel> {
        val tier = memoryTier(context)
        return if (tier == MemoryTier.EIGHT_GB_PLUS) {
            ModelCatalog.all
        } else {
            ModelCatalog.all.filter { it.id != ModelCatalog.GEMMA_4_E2B.id }
        }
    }

    fun memoryTierLabel(context: Context): String? = when (memoryTier(context)) {
        MemoryTier.FOUR_GB -> "4 GB mode — shorter answers, max accuracy"
        MemoryTier.SIX_GB -> "Memory-save mode — model unloads when idle"
        MemoryTier.EIGHT_GB_PLUS -> null
    }

    fun canLoadModel(context: Context, model: LocalLlmModel): Boolean {
        val info = memoryInfo(context)
        if (info.lowMemory && availableRamMb(context) < CRITICAL_AVAILABLE_MB) {
            return false
        }
        val availMb = availableRamMb(context)
        val minRequiredMb = when {
            isLargeModel(model) && memoryTier(context) == MemoryTier.FOUR_GB -> FOUR_GB_LOAD_MIN_AVAILABLE_MB
            isLargeModel(model) && memoryTier(context) == MemoryTier.SIX_GB -> SIX_GB_LOAD_MIN_AVAILABLE_MB
            else -> CRITICAL_AVAILABLE_MB
        }
        return availMb >= minRequiredMb
    }

    fun loadBlockedReason(context: Context, model: LocalLlmModel): String? {
        if (!canLoadModel(context, model)) {
            val avail = availableRamMb(context)
            return when (memoryTier(context)) {
                MemoryTier.FOUR_GB -> if (isLargeModel(model)) {
                    "Very low memory ($avail MB free). Close other apps — Qwen 1.5B needs ~2 GB free while chatting."
                } else {
                    "Very low memory ($avail MB free). Close other apps and try again."
                }
                MemoryTier.SIX_GB -> if (isLargeModel(model)) {
                    "Low memory ($avail MB free). Close other apps before loading ${model.displayName}."
                } else {
                    "Very low memory ($avail MB free). Close other apps and try again."
                }
                MemoryTier.EIGHT_GB_PLUS ->
                    "Very low memory ($avail MB free). Close other apps and try again."
            }
        }
        return null
    }

    fun loadWarning(context: Context, model: LocalLlmModel): String? {
        if (!isLargeModel(model)) return null
        if (isConstrainedDevice(context) || isLowMemory(context)) {
            return "${model.displayName} on this device runs in memory-save mode " +
                "(RAG lite, shorter context). Close other apps for best results."
        }
        return null
    }

    fun shouldPreferCpu(context: Context, model: LocalLlmModel): Boolean {
        if (memoryTier(context) != MemoryTier.EIGHT_GB_PLUS) return true
        return isLowMemory(context) || isLargeModel(model)
    }

    fun shouldAllowGpu(context: Context, model: LocalLlmModel): Boolean {
        // Allow GPU on 6 GB+ devices with models that explicitly opt in.
        // Still prefer CPU for 4GB devices to avoid hangs on low-memory Snapdragon devices.
        val tier = memoryTier(context)
        if (tier == MemoryTier.FOUR_GB) return false
        
        // For 6GB devices, only allow GPU if not low on memory and model supports it
        if (tier == MemoryTier.SIX_GB) {
            return model.preferGpuFirst && !isLowMemory(context)
        }
        
        // 8GB+ devices can use GPU more freely
        return model.preferGpuFirst && !shouldPreferCpu(context, model)
    }

    fun effectiveMaxNumTokens(context: Context, model: LocalLlmModel): Int {
        val tierCap = memoryTier(context).maxNumTokens
        return minOf(model.maxNumTokens, tierCap)
    }

    fun effectiveMaxInputPromptChars(context: Context): Int =
        memoryTier(context).maxInputPromptChars

    fun effectiveSystemPromptAsset(context: Context, model: LocalLlmModel): String =
        if (memoryTier(context) == MemoryTier.FOUR_GB && model.id == ModelCatalog.QWEN_2_5_1_5B.id) {
            ChatDefaults.SYSTEM_PROMPT_COMPACT_ASSET
        } else {
            model.systemPromptAsset
        }

    fun effectivePromptProfile(context: Context, model: LocalLlmModel): ModelPromptProfile {
        val base = model.promptProfile
        if (model.id != ModelCatalog.QWEN_2_5_1_5B.id) {
            if (promptTier(context) == PromptTier.CONSTRAINED) {
                return base.copy(
                    maxRagContextChars = (base.maxRagContextChars * 2 / 3).coerceAtMost(1200),
                    ragTopK = 1,
                    maxAnswerChars = (base.maxAnswerChars * 2 / 3).coerceAtLeast(400),
                )
            }
            return base
        }
        return when (promptTier(context)) {
            PromptTier.CONSTRAINED -> ModelPromptProfile.QWEN_2_5_1_5B_CONSTRAINED
            PromptTier.STANDARD -> ModelPromptProfile.QWEN_2_5_1_5B_STANDARD
        }
    }

    fun unloadAfterGeneration(context: Context): Boolean =
        memoryTier(context) == MemoryTier.FOUR_GB

    fun unloadOnIdle(context: Context): Boolean =
        memoryTier(context) == MemoryTier.SIX_GB

    fun unloadOnBackground(context: Context): Boolean =
        memoryTier(context) != MemoryTier.EIGHT_GB_PLUS

    fun continuationRoundLimit(
        context: Context,
        model: LocalLlmModel,
        queryKind: UserPromptAugmenter.QueryKind = UserPromptAugmenter.QueryKind.GENERAL,
    ): Int {
        val tierLimit = when (memoryTier(context)) {
            MemoryTier.FOUR_GB -> 0
            MemoryTier.SIX_GB -> if (isLargeModel(model)) 1 else MAX_CONTINUATION_ROUNDS
            MemoryTier.EIGHT_GB_PLUS -> if (isLargeModel(model)) 1 else MAX_CONTINUATION_ROUNDS
        }
        if (queryKind == UserPromptAugmenter.QueryKind.MATH && tierLimit in 0..1) return 2
        return tierLimit
    }

    fun allowGreetingRetry(context: Context): Boolean =
        memoryTier(context) != MemoryTier.FOUR_GB

    fun oomRecoveryMessage(context: Context): String = when (memoryTier(context)) {
        MemoryTier.FOUR_GB ->
            "Not enough memory. Close other apps, then try again. Gemma 3 1B is a lighter fallback."
        MemoryTier.SIX_GB ->
            "Not enough memory. Close other apps or wait for the model to reload."
        MemoryTier.EIGHT_GB_PLUS ->
            "Not enough memory. Close other apps or switch to a smaller model (Gemma 3 1B)."
    }

    /**
     * Generation timeout adjusted for query complexity and device capabilities.
     * Math queries get longer timeout since they need more processing time.
     */
    fun generationTimeoutMs(context: Context, queryKind: UserPromptAugmenter.QueryKind): Long {
        val baseTier = when (memoryTier(context)) {
            MemoryTier.FOUR_GB -> 120_000L
            MemoryTier.SIX_GB -> 150_000L
            MemoryTier.EIGHT_GB_PLUS -> 90_000L
        }
        
        // Give extra time for math problems since they require more careful reasoning
        return when (queryKind) {
            UserPromptAugmenter.QueryKind.MATH -> (baseTier * 1.5).toLong()
            UserPromptAugmenter.QueryKind.FACTUAL -> (baseTier * 0.8).toLong() // Factual can be faster
            UserPromptAugmenter.QueryKind.GENERAL -> baseTier
        }
    }

    private const val MAX_CONTINUATION_ROUNDS = 2

    private fun memoryInfo(context: Context): ActivityManager.MemoryInfo {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
    }
}
