package com.magic.useLLm.domain.model

object ChatDefaults {
    const val SYSTEM_PROMPT_ASSET = "system_prompt.txt"
    const val SYSTEM_PROMPT_COMPACT_ASSET = "system_prompt_compact.txt"

    const val AGENT_NAME = "MagicBook Assistant"
    const val MAKER_NAME = "MagicBook Technologies"

    fun huggingFaceRepoUrl(repoId: String): String =
        "https://huggingface.co/$repoId"
}
