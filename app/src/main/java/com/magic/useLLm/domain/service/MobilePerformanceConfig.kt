package com.magic.useLLm.domain.service

/**
 * Mobile tuning constants — keep LLM + embedding from overlapping and reduce thermal load.
 *
 * RAG peak RAM usage: embedding model (~70-100 MB on load) + vector cache + LLM (~560-614 MB).
 * These tunings prioritize reliability on 2GB phones over raw retrieval quality.
 */
object MobilePerformanceConfig {

    /**
     * Semantic RAG runs an embedding model on every question — too slow on mid-range phones.
     * Keyword retrieval over indexed notes is fast and sufficient for bundled curriculum.
     */
    const val USE_SEMANTIC_RAG_AT_QUERY_TIME = false

    /** Skip the second keyword pass while the LLM is already loaded in RAM. */
    const val SKIP_EXPANDED_KEYWORD_RAG_WHILE_LLM_LOADED = true
    
    /** TFLite interpreter threads for multilingual-e5-small (lower = less heat, less memory). */
    const val EMBEDDING_INTERPRETER_THREADS = 1

    /** Pause between chunk embeddings during indexing to avoid sustained CPU spikes. */
    const val INDEX_CHUNK_DELAY_MS = 100L

    /** Cap chunks embedded per note/PDF on device. Reduced to ease indexing memory. */
    const val MAX_CHUNKS_PER_DOCUMENT = 40

    /** When the corpus exceeds this size, keyword overlap narrows the vector search pool. */
    const val KEYWORD_PREFILTER_THRESHOLD = 50


    /** Max chunks considered for vector similarity after keyword prefilter. */
    const val KEYWORD_PREFILTER_K = 30

    /** Top vector hits kept before RRF fusion (lower = faster search, less memory). */
    const val VECTOR_CANDIDATE_K = 6

    /** Batch streamed tokens before pushing to Compose (fewer recompositions). */
    const val STREAM_UI_FLUSH_CHUNK_BATCH = 28

    /** Minimum ms between stream UI updates while generating. */
    const val STREAM_UI_FLUSH_INTERVAL_MS = 120L
}
