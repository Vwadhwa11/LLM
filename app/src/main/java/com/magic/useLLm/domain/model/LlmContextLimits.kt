package com.magic.useLLm.domain.model

/**
 * LiteRT on-device context limits.
 *
 * Gemma 3 1B advertises 32K tokens in its model card, but the mobile `.litertlm`
 * int4 bundle ships with a 4096-token KV cache (`ekv4096`). Values above the compiled
 * cache can crash or OOM on phone hardware.
 */
object LlmContextLimits {
    const val MOBILE_DEFAULT_MAX_TOKENS = 4096

    /** @deprecated Use tier-specific caps via [DeviceMemoryGuard.effectiveMaxNumTokens]. */
    const val CONSTRAINED_MAX_TOKENS = 1536

    /** @deprecated Use [EIGHT_GB_MAX_TOKENS]. */
    const val LARGE_MODEL_MAX_TOKENS = 2048

    /** Per-tier runtime KV caps for Qwen2.5 1.5B (must be ≤ compiled ekv in model file). */
    const val FOUR_GB_MAX_TOKENS = 1024
    const val SIX_GB_MAX_TOKENS = 1280
    const val EIGHT_GB_MAX_TOKENS = 1664

    /** Reserved output token budget per memory tier. */
    const val FOUR_GB_RESERVED_OUTPUT_TOKENS = 400
    const val SIX_GB_RESERVED_OUTPUT_TOKENS = 550
    const val EIGHT_GB_RESERVED_OUTPUT_TOKENS = 700

    /** @deprecated Use tier-specific reserved output tokens. */
    const val RESERVED_OUTPUT_TOKENS = 900

    const val ESTIMATED_CHARS_PER_TOKEN = 4

    val RESERVED_OUTPUT_CHARS: Int
        get() = RESERVED_OUTPUT_TOKENS * ESTIMATED_CHARS_PER_TOKEN

    const val MAX_INPUT_PROMPT_CHARS = 3_500
    const val CONSTRAINED_MAX_INPUT_PROMPT_CHARS = 2_400

    const val FOUR_GB_MAX_INPUT_PROMPT_CHARS = 1_800
    const val SIX_GB_MAX_INPUT_PROMPT_CHARS = 2_200
    const val EIGHT_GB_MAX_INPUT_PROMPT_CHARS = 3_000

    const val DEFAULT_MAX_ANSWER_CHARS = 1400

    /** Max chat messages loaded into UI on constrained devices at startup. */
    const val CONSTRAINED_MAX_UI_MESSAGES = 20

    /** Unload LLM after this idle period on 6 GB tier (ms). */
    const val SIX_GB_IDLE_UNLOAD_MS = 90_000L
}
