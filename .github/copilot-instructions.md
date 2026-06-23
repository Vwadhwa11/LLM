# Copilot Instructions for MagicReport Local LLM

## Build & Test Commands

### Building
- **Full build with all checks**: `./gradlew build`
- **Debug APK only**: `./gradlew assembleDebug`
- **Install to device**: `./gradlew installDebug` (requires connected arm64 device/emulator)

### Testing
- **Run all unit tests** (JVM-based, no device needed): `./gradlew testDebugUnitTest`
- **Run specific test class**: `./gradlew testDebugUnitTest --tests com.magic.useLLm.data.RagPromptBuilderTest`
- **Run instrumentation tests** (device required): `./gradlew connectedDebugAndroidTest`
- **Run all checks** (lint, tests): `./gradlew check`

### Gradle Notes
- Android Gradle Plugin 9.2, Kotlin 2.3
- Full JDK required at `/Applications/Android Studio.app/Contents/jbr/Contents/Home` (not the bundled JRE)
- SDK: min 26 (Android 8.0), target 36, ABI arm64-v8a only

## Architecture Overview

**Core Pattern**: MVVM with `ChatViewModel` orchestrating all layers

```
UI (Jetpack Compose)
  ↓ StateFlow
ChatViewModel (orchestration, downloads, RAG retrieval)
  ├─ LlmSession (LiteRT LM inference engine)
  ├─ ModelDownloader & EmbeddingDownloader (Hugging Face downloads)
  ├─ SemanticRagService (hybrid vector + keyword retrieval)
  │   ├─ EmbeddingSession (multilingual-e5-small on TFLite)
  │   ├─ VectorRetriever (cosine similarity search)
  │   ├─ KeywordScorer (BM25-style keyword matching)
  │   └─ RRF (Reciprocal Rank Fusion for hybrid scoring)
  └─ Room Database (rag_knowledge.db)
```

### Chat Generation Pipeline
1. **User sends message** → saved to Room
2. **RagQueryPolicy** decides if retrieval is worth doing (skips for greetings, short messages)
3. **SemanticRagService** retrieves top chunks (vector search + keyword fallback)
4. **RagPromptBuilder** wraps chunks with instructions in Portuguese
5. **ConversationPromptBuilder** adds up to 3 prior turns (~1800 char cap)
6. **LlmSession.resetConversation()** clears RAG wrappers before inference (prevents bloat)
7. **LlmSession.sendMessage()** streams tokens; **ThinkingStreamSplitter** extracts Qwen3 reasoning
8. **ResponsePostProcessor** sanitizes and filters for safety
9. Message persisted when complete

### RAG Indexing Pipeline
1. User adds note or imports `.txt`/`.pdf` → `DocumentTextExtractor` pulls plain text
2. **RagKnowledgeManager.scheduleNoteIndex()** chunks with `TokenChunker` (~512 token windows, overlap)
3. **RagIndexer** embeds chunks via `EmbeddingSession.embedDocument()` → stores vectors in `rag_embeddings`
4. **VectorRetriever** caches index in memory for fast retrieval

## Key Conventions

### Naming & Structure
- **Data layer** (`com.magic.useLLm.data`): 72 Kotlin files handling prompts, RAG, LLM, embeddings, database
- **DAO/Room entities**: Under `data/rag/` (RagDao, RagDocumentEntity, RagChunkEntity, RagEmbeddingEntity, ChatMessageEntity, UserProfileEntity)
- **Repositories**: `ChatMessageRepository`, `RagRepository`, `UserProfileRepository`, `ModelRepository`, `EmbeddingModelRepository`
- **Services**: `SemanticRagService`, `SystemPromptLoader`, `LlmLogger`

### Prompt Building
- Portuguese by default (study context for Brazilian students, multilingual E5 friendly)
- System prompt templated with `{agent_name}` (MagicBook Assistant) and `{maker_name}` (MagicBook Technologies) from `app/src/main/assets/system_prompt.txt`
- **RagPromptBuilder.SNIPPETS_MARKER** = `"REFERENCE NOTES:"` — used to detect if RAG was applied
- Prompt caps answers to ~6 sentences, instructs model to use student's language

### Model Handling
- **LocalLlmModel** enum in `LocalLlmModel.kt`: Gemma 3 1B IT (default) and Qwen3 0.6B
- **ModelPromptProfile** enum: model-specific templates (system prompts, max tokens, thinking split mode)
- **LlmContextLimits**: conversation history capped at ~1800 chars, per-turn token limits
- **Qwen3** models enable "thinking" mode (`enable_thinking` flag) — responses split by `<think>` tags

### RAG Retrieval
- **RagQueryPolicy** filters: skips queries <5 chars, generic greetings (detected by `GenericGreetingDetector`)
- **Hybrid retrieval**: 
  - Vector search via `VectorRetriever` (cosine similarity on multilingual-e5-small embeddings)
  - Keyword fallback via `RagRetriever` (BM25-style) if embeddings not yet downloaded
  - Combined with **Reciprocal Rank Fusion (RRF)** in `HybridRetriever`
- **E5 prefixes**: `passage:` for document chunks, `query:` for user questions (via `E5Tokenizer`)
- **Embedding session closed before LLM** to reduce peak RAM on mid-range phones

### Response Safety & Correctness
- **FactualGuardrail**: ensures non-Portuguese or hallucinated responses are caught
- **BrazilHistoryFactRouter** & **BrazilCivicsFactRouter**: Brazil-specific content routing
- **ScienceFormulaTool** & **MathEquationSolver**: specialized domain handling
- **ResponsePostProcessor**: chains guardrails, fact routing, tool routing
- **PlainTextResponseSanitizer** & **AssistantResponseSanitizer**: strip markdown/LaTeX (plain text only in chat UI)

### Testing Coverage
- **Unit tests** (JVM, in `app/src/test/java/com/magic/useLLm/data/`): 25+ test classes
- Focus areas: `RagPromptBuilder`, `RagRetriever`, `ConversationPromptBuilder`, `RagQueryPolicy`, `TokenChunker`, `VectorRetriever`, `HybridRetriever`, `DocumentTextExtractor`, user prompt augmentation, math solving, response post-processing
- Tests run without device (pure logic)

### Environment & Setup
- **HF_TOKEN** required in `local.properties` (at repo root, not committed) for model downloads
- Models downloaded from Hugging Face, stored in app cache
- BuildConfig injected with `HF_TOKEN` at compile time
- System prompt and preferences persisted across app restarts via Room

### Dependencies
- **LLM inference**: `litertlm-android` 0.13.0 (LiteRT LM with GPU/CPU backends)
- **Embeddings**: `litert` 2.1.0 (TensorFlow Lite)
- **Persistence**: Room 2.7 + KSP for DAO compilation
- **Tokenization**: `sentencepiece4j` (E5 tokenizer)
- **PDF parsing**: `pdfbox-android`
- **HTTP**: OkHttp 4.12
- **Async**: Kotlin Coroutines + Flow

## Performance Optimizations (Mobile RAM & Incomplete Response Fix)

### Critical Fixes Applied
1. **Improved Incomplete Response Detection**
   - Better pattern matching for truncated step-by-step explanations
   - Detects both Portuguese and English truncation patterns
   - Identifies mid-sentence cuts more reliably

2. **Embedding Session Memory Management**
   - Explicit `close()` after RAG retrieval in `RagKnowledgeManager.buildPromptResult()`
   - Prevents peak RAM spike: embedding (70-100 MB) + LLM (560-614 MB) overlapping
   - Ensures embedding session closed BEFORE LLM inference starts

3. **Answer Length Optimization**
   - Increased `DEFAULT_MAX_ANSWER_CHARS` from 900 to 1400 chars
   - Reduced `MAX_INPUT_PROMPT_CHARS` from 4500 to 3500 to reserve more output tokens
   - Reduced embedding threads from 2 to 1 (`EMBEDDING_INTERPRETER_THREADS`)

4. **Aggressive Continuation Logic**
   - Continuation triggered for ALL query types (not just MATH)
   - Lower threshold: 85% of max answer chars vs 75% before
   - Detects and continues on truncation marker: `[Response trimmed due to length]`

5. **Mobile-First RAG Config**
   - `MAX_CHUNKS_PER_DOCUMENT`: 50 → 40
   - `KEYWORD_PREFILTER_THRESHOLD`: 60 → 50
   - `KEYWORD_PREFILTER_K`: 40 → 30
   - `VECTOR_CANDIDATE_K`: 8 → 6
   - `INDEX_CHUNK_DELAY_MS`: 75 → 100 (slower indexing to reduce CPU spikes)

### Key Constants to Tune
- `LlmContextLimits.DEFAULT_MAX_ANSWER_CHARS` - raise if getting truncation, lower if OOM on low-RAM phones
- `MIN_ANSWER_CHARS_BEFORE_CANCEL` - raised from 32 to 96 to allow more content before early termination
- `MobilePerformanceConfig.EMBEDDING_INTERPRETER_THREADS` - reduce to 1 on 2GB phones, increase to 2-4 on high-end

### Debugging Incomplete Responses
1. Check `LlmLogger` output for:
   - `"incomplete response detected"` → continuation triggered
   - `"Response trimmed due to length"` → hit hard char cap
   - `"RAG: embedding session closed"` → memory freed before LLM
2. If still truncated: increase `maxAnswerChars` in `ModelPromptProfile` for specific model
3. If OOM on low-RAM: lower `maxAnswerChars` and reduce `EMBEDDING_INTERPRETER_THREADS` to 1

## Common Patterns

### Adding a New RAG Feature
1. Create entity class in `data/rag/` if needed (KSP auto-generates Room DAO)
2. Add DAO method to `RagDao`
3. Create repository wrapper (e.g., `MyFeatureRepository`) that calls DAO
4. Wire into `ChatViewModel` via `RagKnowledgeManager` or directly
5. Add unit test in `app/src/test/java/com/magic/useLLm/data/`

### Modifying Prompt Behavior
- Edit `system_prompt.txt` for core instructions
- Adjust `RagPromptBuilder.build()` for RAG formatting
- Use `ModelPromptProfile` to customize per-model behavior (thinking split, max tokens)
- Test with `RagPromptBuilderTest` and `ConversationPromptBuilderTest`

### Adding Domain-Specific Routing
- Extend `QuestionRouter` or create new router (e.g., `BrazilHistoryFactRouter`)
- Integrate in `ResponsePostProcessor.process()` chain
- Add unit test for edge cases
