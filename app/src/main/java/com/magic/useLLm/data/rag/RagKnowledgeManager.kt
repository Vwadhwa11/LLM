package com.magic.useLLm.data.rag

import com.magic.useLLm.data.llm.EmbeddingLoadException
import com.magic.useLLm.data.llm.EmbeddingSession
import com.magic.useLLm.data.platform.DeviceMemoryGuard
import com.magic.useLLm.data.platform.LlmLogger
import com.magic.useLLm.domain.model.RagNote
import com.magic.useLLm.domain.model.RagPromptResult
import android.content.Context
import com.magic.useLLm.data.repository.EmbeddingModelRepositoryImpl
import com.magic.useLLm.data.repository.RagRepositoryImpl
import com.magic.useLLm.domain.repository.EmbeddingModelRepository
import com.magic.useLLm.domain.repository.RagRepository
import android.util.Log
import com.magic.useLLm.domain.model.ModelPromptProfile
import com.magic.useLLm.data.local.rag.RagDatabase
import com.magic.useLLm.data.local.rag.RagSourceType
import android.database.sqlite.SQLiteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Coordinates note-only RAG indexing. Chat history and profile are kept for the UI
 * but are never embedded or retrieved.
 */
class RagKnowledgeManager(context: Context) {

    private val appContext = context.applicationContext
    private val dao = RagDatabase.get(appContext).ragDao()
    private val ragRepository: RagRepository = RagRepositoryImpl(appContext)
    private val embeddingRepository: EmbeddingModelRepository = EmbeddingModelRepositoryImpl(appContext)
    private val embeddingSession = EmbeddingSession(embeddingRepository)
    private val embeddingModel = embeddingRepository.model
    private val ragIndexer = RagIndexer(
        dao = dao,
        embeddingSession = embeddingSession,
        embeddingModelId = embeddingModel.id,
        embeddingDim = embeddingModel.embeddingDim,
        maxChunksPerDocument = DeviceMemoryGuard.maxChunksPerDocument(appContext),
    )
    private val vectorRetriever = VectorRetriever(
        dao = dao,
        embeddingModelId = embeddingModel.id,
    )
    private val semanticRag = SemanticRagService(
        dao = dao,
        embeddingSession = embeddingSession,
        vectorRetriever = vectorRetriever,
        embeddingRepository = embeddingRepository,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val indexMutex = Mutex()
    private var indexJob: Job? = null

    private val _indexing = MutableStateFlow(false)
    val indexing: StateFlow<Boolean> = _indexing.asStateFlow()

    private val _indexingError = MutableStateFlow<String?>(null)
    val indexingError: StateFlow<String?> = _indexingError.asStateFlow()

    val semanticRagService: SemanticRagService get() = semanticRag

    init {
        scope.launch {
            runCatching {
                ragIndexer.purgeStaleEmbeddings()
                ragIndexer.purgeNonNoteDocuments()
                semanticRag.invalidateIndexCache()
            }
        }
    }

    fun scheduleNotesReindex() {
        indexJob?.cancel()
        indexJob = scope.launch {
            runIndexing {
                ragIndexer.reindexAllNotes(ragRepository.getAllNotes())
            }
        }
    }

    fun scheduleFullReindex() {
        scheduleNotesReindex()
    }

    fun scheduleNoteIndex(note: RagNote) {
        indexJob?.cancel()
        indexJob = scope.launch {
            runIndexing {
                ragIndexer.indexNote(note)
            }
        }
    }

    fun scheduleNoteIndex(noteId: String, title: String, content: String) {
        scheduleNoteIndex(
            RagNote(
                id = noteId,
                title = title,
                content = content,
                updatedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    fun scheduleNoteDelete(noteId: String) {
        indexJob?.cancel()
        indexJob = scope.launch {
            runIndexing {
                ragIndexer.deleteDocument(noteId)
            }
        }
    }

    suspend fun buildPrompt(
        userMessage: String,
        profile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B,
    ): String {
        embeddingSession.close()
        return semanticRag.buildPrompt(userMessage, profile)
    }

    suspend fun buildPromptResult(
        userMessage: String,
        profile: ModelPromptProfile = ModelPromptProfile.GEMMA_3_1B,
    ): RagPromptResult {
        return try {
            semanticRag.buildPromptResult(userMessage, profile)
        } finally {
            embeddingSession.close()
            LlmLogger.i("RAG: embedding session closed to free memory for LLM inference")
        }
    }

    suspend fun noteChunkCount(): Int = semanticRag.noteChunkCount()

    fun close() {
        indexJob?.cancel()
        embeddingSession.close()
    }

    fun isEmbeddingReady(): Boolean = embeddingRepository.isDownloaded()

    /** Aggressively closes embedding session and clears caches for memory-constrained generation. */
    fun aggressivelyReleaseMemoryForInference() {
        embeddingSession.close()
        semanticRag.invalidateIndexCache()
        System.gc()
        LlmLogger.i("RAG: aggressively released embedding session, cache, and triggered GC")
    }

    /** Drops embedding interpreter and vector index cache before LLM inference. */
    fun releaseMemoryForInference() {
        embeddingSession.close()
        semanticRag.invalidateIndexCache()
        LlmLogger.i("RAG: released embedding session and vector cache for LLM inference")
    }

    private suspend fun runIndexing(block: suspend () -> Unit) {
        if (!embeddingRepository.isDownloaded()) {
            _indexingError.value = "Download the embedding model before indexing."
            return
        }
        indexMutex.withLock {
            _indexing.value = true
            try {
                _indexingError.value = null
                withContext(Dispatchers.IO) {
                    block()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: EmbeddingLoadException) {
                _indexingError.value = e.message
                Log.e(TAG, "RAG indexing failed", e)
            } catch (e: SQLiteException) {
                _indexingError.value = "Could not save embeddings. Try removing and re-adding the note."
                Log.e(TAG, "RAG indexing failed", e)
            } catch (e: OutOfMemoryError) {
                _indexingError.value =
                    "Not enough memory for embeddings. Close other apps, then try again."
                Log.e(TAG, "RAG indexing OOM", e)
            } catch (e: Exception) {
                _indexingError.value = e.message ?: "Indexing failed"
                Log.e(TAG, "RAG indexing failed", e)
            } catch (e: Throwable) {
                _indexingError.value = e.message ?: "Indexing failed unexpectedly"
                Log.e(TAG, "RAG indexing failed", e)
            } finally {
                embeddingSession.close()
                semanticRag.invalidateIndexCache()
                _indexing.value = false
            }
        }
    }

    companion object {
        private const val TAG = "RagKnowledgeManager"
    }
}
