package com.magic.useLLm.data.llm

import com.magic.useLLm.data.platform.DeviceMemoryGuard

import com.magic.useLLm.data.platform.LlmLogger
import com.magic.useLLm.data.platform.SystemPromptLoader
import com.magic.useLLm.domain.service.RagRetriever
import com.magic.useLLm.domain.model.LlmStreamChunk
import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.magic.useLLm.domain.model.ChatDefaults
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.model.LlmContextLimits
import com.magic.useLLm.domain.model.ModelPromptProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import android.os.SystemClock
import java.io.File
import java.io.IOException

class LlmSession(private val context: Context) {

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var messageExtraContext: Map<String, Any> = emptyMap()
    private var splitThinkingOutput: Boolean = false
    private var promptProfile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B
    private var maxNumTokens: Int = LlmContextLimits.MOBILE_DEFAULT_MAX_TOKENS
    private var systemPromptAsset: String = ChatDefaults.SYSTEM_PROMPT_ASSET
    private var preferGpuFirst: Boolean = false
    private var temperatureOverride: Double? = null
    @Volatile
    var generationActive: Boolean = false
        private set

    companion object {
        private const val CONTINUATION_PROMPT =
            "Continue your previous answer from where you stopped. " +
                "Use plain text only. No LaTeX. Keep it brief. End with: [END OF ANSWER]"
    }

    val isLoaded: Boolean
        get() = conversation != null

    suspend fun load(modelFile: File, model: LocalLlmModel) = withContext(Dispatchers.Default) {
        close()

        if (!modelFile.exists()) {
            throw IOException("Model file not found: ${modelFile.absolutePath}")
        }
        RagRetriever.invalidateChunkCache()
        LlmLogger.i("RAG: chunk cache invalidated before LLM load")
        val fileSize = modelFile.length()
        LlmLogger.i("Loading model ${model.displayName} from ${modelFile.name} (size=$fileSize bytes)")

        messageExtraContext = if (model.disableThinking) {
            mapOf("enable_thinking" to true)
        } else {
            emptyMap()
        }
        splitThinkingOutput = model.disableThinking
        promptProfile = model.promptProfile
        maxNumTokens = DeviceMemoryGuard.effectiveMaxNumTokens(context, model)
        systemPromptAsset = DeviceMemoryGuard.effectiveSystemPromptAsset(context, model)
        preferGpuFirst = DeviceMemoryGuard.shouldAllowGpu(context, model)

        // CPU-only on constrained devices. GPU backend hangs during initialize() on many
        // Snapdragon mid-range phones with non-GPU-first models.
        val backends = if (preferGpuFirst) {
            listOf(Backend.GPU(), Backend.CPU())
        } else {
            listOf(Backend.CPU())
        }
        var lastError: Throwable? = null

        for (backend in backends) {
            try {
                LlmLogger.i("Attempting to load model with backend: ${backend::class.simpleName}")
                val config = EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = backend,
                    maxNumTokens = maxNumTokens,
                    cacheDir = context.cacheDir.path,
                )
                // 90-second hard timeout on native initialization — prevents device freeze if
                // GPU driver or file mapping hangs.
                withTimeout(90_000L) {
                    val newEngine = Engine(config)
                    newEngine.initialize()
                    val newConversation = newEngine.createConversation(conversationConfig())
                    engine = newEngine
                    conversation = newConversation
                }
                LlmLogger.i(
                    "Model loaded successfully: ${model.displayName}, backend=${backend::class.simpleName}, " +
                        "maxNumTokens=$maxNumTokens, splitThinking=$splitThinkingOutput",
                )
                return@withContext
            } catch (e: Throwable) {
                LlmLogger.e("Failed to load model with backend ${backend::class.simpleName}: ${e.message}", e)
                lastError = e
                engine?.close()
                engine = null
                conversation = null
            }
        }
        LlmLogger.e("All backends failed for model ${model.displayName}")
        throw lastError ?: IllegalStateException("Failed to load model")
    }

    fun sendContinuation(): Flow<LlmStreamChunk> = sendMessage(CONTINUATION_PROMPT)

    /** Waits until native generation finishes (or [timeoutMs] elapses). */
    suspend fun awaitGenerationIdle(timeoutMs: Long = 15_000L): Boolean = withContext(Dispatchers.Default) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (generationActive && SystemClock.elapsedRealtime() < deadline) {
            delay(25)
        }
        if (generationActive) {
            LlmLogger.w("LLM: generation still active after ${timeoutMs}ms wait")
        }
        !generationActive
    }

    /** Stops an in-flight generation. Native cancel can crash on some devices — catch all errors. */
    fun cancelGeneration() {
        if (!generationActive) return
        try {
            conversation?.cancelProcess()
            LlmLogger.i("Response generation cancelled (native)")
        } catch (t: Throwable) {
            LlmLogger.e("Response generation cancel failed (ignored)", t)
        }
    }

    fun sendMessage(prompt: String): Flow<LlmStreamChunk> {
        val conv = conversation
        if (conv == null) {
            LlmLogger.e("Response generation not started: model is not loaded")
            throw IllegalStateException("Model is not loaded")
        }

        LlmLogger.i(
            "Response generation started (promptChars=${prompt.length}, " +
                "splitThinking=$splitThinkingOutput, extraContext=$messageExtraContext)",
        )

        if (!splitThinkingOutput) {
            return flow {
                val assembler = LlmMessageTextExtractor.StreamAssembler()
                var rawChunks = 0
                var totalChars = 0
                generationActive = true
                try {
                    conv.sendMessageAsync(prompt, extraContext = messageExtraContext).collect { message ->
                        rawChunks++
                        val text = assembler.consume(message).answerText
                        totalChars += text.length
                        if (text.isNotEmpty()) {
                            emit(LlmStreamChunk(answerText = text))
                        }
                    }
                    assembler.finalizeRendered(conv, messageExtraContext)?.let { finalText ->
                        LlmLogger.i("Response finalize: renderedChars=${finalText.length}")
                        emit(LlmStreamChunk(answerText = finalText, replaceAnswer = true))
                    }
                    LlmLogger.i(
                        "Response generation finished: rawChunks=$rawChunks, answerChars=$totalChars",
                    )
                    if (rawChunks == 0) {
                        LlmLogger.w("Response generation finished with no output chunks")
                    }
                } catch (e: CancellationException) {
                    LlmLogger.i("Response generation cancelled (coroutine)")
                    throw e
                } catch (e: Exception) {
                    LlmLogger.e("Response generation failed", e)
                    throw e
                } finally {
                    generationActive = false
                }
            }.flowOn(Dispatchers.Default)
        }

        return flow {
            val assembler = LlmMessageTextExtractor.StreamAssembler()
            val splitter = ThinkingStreamSplitter()
            var rawChunks = 0
            var emittedChunks = 0
            var thinkingChars = 0
            var answerChars = 0
            generationActive = true
            try {
                conv.sendMessageAsync(prompt, extraContext = messageExtraContext).collect { message ->
                    rawChunks++
                    val chunk = assembler.consume(message)
                    val split = if (chunk.thinkingText.isNotEmpty()) {
                        LlmStreamChunk(
                            thinkingText = chunk.thinkingText,
                            answerText = chunk.answerText,
                        )
                    } else {
                        splitter.consume(chunk.answerText)
                    }
                    if (!split.isEmpty) {
                        emittedChunks++
                        thinkingChars += split.thinkingText.length
                        answerChars += split.answerText.length
                        emit(split)
                    }
                }
                val tail = splitter.flush()
                if (!tail.isEmpty) {
                    emittedChunks++
                    thinkingChars += tail.thinkingText.length
                    answerChars += tail.answerText.length
                    emit(tail)
                }
                assembler.finalizeRendered(conv, messageExtraContext)?.let { finalText ->
                    LlmLogger.i("Response finalize: renderedChars=${finalText.length}")
                    emit(LlmStreamChunk(answerText = finalText, replaceAnswer = true))
                }
                LlmLogger.i(
                    "Response generation finished: rawChunks=$rawChunks, emittedChunks=$emittedChunks, " +
                        "thinkingChars=$thinkingChars, answerChars=$answerChars",
                )
                if (emittedChunks == 0) {
                    LlmLogger.w("Response generation finished with no output")
                }
            } catch (e: CancellationException) {
                LlmLogger.i("Response generation cancelled (coroutine)")
                throw e
            } catch (e: Exception) {
                LlmLogger.e("Response generation failed", e)
                throw e
            } finally {
                generationActive = false
            }
        }.flowOn(Dispatchers.Default)
    }

    /** Drops in-memory chat history while keeping the loaded model/engine. */
    suspend fun resetConversation(temperature: Double? = null) = withContext(Dispatchers.Default) {
        if (generationActive) {
            cancelGeneration()
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            while (generationActive && SystemClock.elapsedRealtime() < deadline) {
                delay(25)
            }
            if (generationActive) {
                LlmLogger.w("Conversation reset: generation still active after cancel wait")
            }
        }
        val eng = engine
        if (eng == null) {
            LlmLogger.w("Conversation reset skipped: model not loaded")
            return@withContext
        }
        temperatureOverride = temperature
        try {
            conversation?.close()
        } catch (_: Exception) {
        }
        conversation = eng.createConversation(conversationConfig())
        LlmLogger.i(
            "Conversation context reset" +
                (temperature?.let { " (temperature=$it)" } ?: ""),
        )
    }

    private fun conversationConfig(): ConversationConfig {
        val systemPrompt = SystemPromptLoader.load(context, systemPromptAsset)
        return ConversationConfig(
            systemInstruction = Contents.of(systemPrompt),
            samplerConfig = SamplerConfig(
                topK = 64,
                topP = promptProfile.topP,
                temperature = temperatureOverride ?: promptProfile.temperature,
            ),
            extraContext = messageExtraContext,
        )
    }

    fun close() {
        if (generationActive) {
            LlmLogger.w("LLM: close while generation still active (native cancel skipped)")
        }
        try {
            conversation?.close()
        } catch (_: Exception) {
        }
        conversation = null
        try {
            engine?.close()
        } catch (_: Exception) {
        }
        engine = null
        messageExtraContext = emptyMap()
        splitThinkingOutput = false
        promptProfile = ModelPromptProfile.GEMMA_3_1B
        maxNumTokens = LlmContextLimits.MOBILE_DEFAULT_MAX_TOKENS
        systemPromptAsset = ChatDefaults.SYSTEM_PROMPT_ASSET
        preferGpuFirst = false
        temperatureOverride = null
    }
}
