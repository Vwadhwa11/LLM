package com.magic.useLLm.data.platform

import android.content.Context
import com.magic.useLLm.domain.model.ChatDefaults

object SystemPromptLoader {

    private val cache = mutableMapOf<String, String>()

    fun load(
        context: Context,
        assetPath: String = ChatDefaults.SYSTEM_PROMPT_ASSET,
    ): String {
        cache[assetPath]?.let { return it }
        val raw = context.assets.open(assetPath)
            .bufferedReader()
            .use { it.readText() }
            .lines()
            .filterNot { it.trimStart().startsWith("#") }
            .joinToString("\n")
            .trim()

        if (raw.isEmpty()) return "You are a helpful assistant."

        return raw
            .replace("{agent_name}", ChatDefaults.AGENT_NAME)
            .replace("{maker_name}", ChatDefaults.MAKER_NAME)
            .also { cache[assetPath] = it }
    }

    fun preview(context: Context, maxLength: Int = 120): String {
        val text = load(context).replace("\n", " ").trim()
        return if (text.length >= maxLength) "${text.take(maxLength)}…" else text
    }
}
