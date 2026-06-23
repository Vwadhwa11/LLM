# Local LLM Chat — Project Overview

An Android app that runs **small language models entirely on-device** and acts as a **friendly teaching assistant** for students. Chat, model downloads, semantic RAG over personal notes, and document import all work offline after the initial model download.

**Package:** `com.magic.useLLm`  
**Agent persona:** MagicBook Assistant (MagicBook Technologies)

---

## What We Built

### 1. On-device chat with local LLMs

- Download and run quantized models from Hugging Face — no cloud API for inference.
- **Streaming responses** token-by-token in the UI.
- **Two supported chat models:**
  - **Gemma 3 1B IT** (~560 MB) — default
  - **Qwen3 0.6B** (~614 MB) — with separate “thinking” vs answer UI
- GPU-first inference with CPU fallback via LiteRT LM.
- Configurable **system prompt** loaded from `app/src/main/assets/system_prompt.txt` (multilingual, student-friendly tone).

### 2. Model setup & download flow

- Model picker and download UI (`ModelSetupCard`).
- Downloads `.litertlm` weights from Hugging Face using an **HF_TOKEN** in `local.properties`.
- Progress tracking, storage checks, and temp-file handling for safe downloads.
- Persists selected model preference across app restarts.

### 3. Semantic RAG (Retrieval-Augmented Generation)

- Students can add **notes** or **import documents** (.txt, .md, .pdf) as a personal knowledge base.
- Notes are **chunked**, **embedded**, and stored in a local **Room** database.
- At question time, the app retrieves relevant chunks and injects them into the prompt so answers can cite study material.
- **Hybrid retrieval:** vector similarity (semantic) + keyword scoring, fused with **Reciprocal Rank Fusion (RRF)**.
- **Smart query policy:** skips RAG for greetings and very short messages to save RAM and latency.
- **Keyword-only fallback** when the embedding model is not downloaded yet.
- Metadata filters for **subject**, **chapter**, and **grade** on notes.

### 4. Embedding model for RAG

- **multilingual-e5-small** (384-dim, Portuguese-friendly) runs via LiteRT/TFLite on-device.
- Separate download from the chat LLM; embedding session is closed before generation to reduce peak memory.
- E5-style prefixes: `passage:` for documents, `query:` for search queries.
- Tokenization via **SentencePiece** (`sentencepiece4j`).

### 5. Chat UX

- **Jetpack Compose** UI with Material 3.
- Message list with auto-scroll, input field, generation state.
- **New chat** clears conversation history and LLM context (RAG corpus is kept).
- **RAG notes sheet** — add/edit/delete notes, import files, toggle RAG, manage user profile, download embedding model.
- **Qwen3 thinking split** — reasoning inside `` tags shown separately from the student-facing answer.

### 6. Persistence

- **Room database** (`rag_knowledge.db`) stores:
  - RAG documents, chunks, and embedding vectors
  - Chat message history
  - User profile
- Schema migrations (v1 → v3) for metadata columns and embedding model changes.

### 7. Unit tests

Tests cover prompt building, chunking, retrieval, query policy, document text normalization, and vector utilities — runnable without a device.

---

## Tech Stack & Frameworks

| Layer | Technology |
|-------|------------|
| **Language** | Kotlin |
| **UI** | Jetpack Compose, Material 3, Material Icons Extended |
| **Architecture** | MVVM — `ChatViewModel` + `StateFlow` |
| **Async** | Kotlin Coroutines, `Flow` |
| **On-device LLM** | [LiteRT LM](https://github.com/google-ai-edge/LiteRT-LM) (`litertlm-android` 0.13.0) |
| **Embeddings** | LiteRT / TensorFlow Lite (`litert` 2.1.0) |
| **Local DB** | Room 2.7 + KSP |
| **HTTP downloads** | OkHttp 4.12 |
| **PDF parsing** | pdfbox-android |
| **Tokenization** | sentencepiece4j (E5 tokenizer) |
| **Build** | Android Gradle Plugin 9.2, Kotlin 2.3, Compose BOM 2026.02 |
| **Min SDK** | 26 (Android 8.0) |
| **Target SDK** | 36 |
| **ABI** | `arm64-v8a` only |

### External model sources (Hugging Face)

| Purpose | Model | Repo / weights |
|---------|-------|----------------|
| Chat (default) | Gemma 3 1B IT | `google/gemma-3-1b-it` → `litert-community/Gemma3-1B-IT` |
| Chat (alt) | Qwen3 0.6B | `Qwen/Qwen3-0.6B` → `litert-community/Qwen3-0.6B` |
| Embeddings | multilingual-e5-small | `Bombek1/multilingual-e5-small-litert` + tokenizer from `intfloat/multilingual-e5-small` |

---

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│  UI (Compose)                                                │
│  ChatApp · ChatScreen · ModelSetupCard · RagNotesSheet     │
└──────────────────────────┬──────────────────────────────────┘
                           │ StateFlow
┌──────────────────────────▼──────────────────────────────────┐
│  ChatViewModel                                               │
│  Orchestrates download, load, send, RAG, persistence         │
└──┬────────────┬──────────────┬──────────────┬───────────────┘
   │            │              │              │
   ▼            ▼              ▼              ▼
LlmSession  ModelDownloader  RagKnowledge   Room DB
(LiteRT LM)  EmbeddingDL     Manager        (RagDao)
   │            │              │
   │            │              ├── SemanticRagService
   │            │              │     ├── EmbeddingSession (E5)
   │            │              │     ├── VectorRetriever
   │            │              │     └── KeywordScorer + RRF
   │            │              └── RagIndexer + TokenChunker
   │            │
   ▼            ▼
 .litertlm    .tflite + SentencePiece
 on disk      on disk
```

---

## How It Works

### Chat generation pipeline

1. User sends a message → saved to Room and appended to the UI.
2. **`RagQueryPolicy`** decides whether retrieval is worth doing.
3. If RAG is on and embeddings exist → **`SemanticRagService`** finds top chunks; otherwise keyword fallback via **`RagRetriever`**.
4. **`RagPromptBuilder`** wraps the user question with reference snippets (Portuguese instructions for the model).
5. **`ConversationPromptBuilder`** adds up to 3 prior turns of history (capped at ~1800 chars).
6. **`LlmSession.resetConversation()`** runs each turn so RAG wrappers are not replayed in LiteRT context.
7. **`LlmSession.sendMessage()`** streams tokens; **`ThinkingStreamSplitter`** splits Qwen3 thinking from the answer.
8. Assistant message is updated live and persisted when complete.

### RAG indexing pipeline

1. User adds a note or imports a `.txt` / `.pdf` file.
2. **`DocumentTextExtractor`** pulls plain text (PDF via PDFBox).
3. Note stored in Room via **`RagRepository`**.
4. **`RagKnowledgeManager.scheduleNoteIndex()`** chunks text with **`TokenChunker`** (~512 token windows with overlap).
5. **`RagIndexer`** embeds each chunk with **`EmbeddingSession.embedDocument()`** and writes vectors to **`rag_embeddings`**.
6. **`VectorRetriever`** caches the index in memory for fast cosine similarity search.

### System prompt

Loaded from assets and personalized with placeholders:

- `{agent_name}` → MagicBook Assistant  
- `{maker_name}` → MagicBook Technologies  

The prompt instructs the model to reply in the **student’s language**, use **plain text** (no markdown in chat), and teach step-by-step.

---

## Project Structure

```
app/src/main/
├── assets/
│   └── system_prompt.txt          # Teaching assistant persona
├── java/com/magic/useLLm/
│   ├── MainActivity.kt            # Entry point
│   ├── ChatApp.kt                 # Scaffold + navigation actions
│   ├── ChatDefaults.kt            # Agent name, asset paths
│   ├── LocalLlmModel.kt           # Model catalog (Gemma, Qwen)
│   ├── viewmodel/
│   │   └── ChatViewModel.kt       # App state & orchestration
│   ├── ui/
│   │   ├── ChatScreen.kt
│   │   ├── ModelSetupCard.kt
│   │   ├── RagNotesSheet.kt
│   │   └── theme/
│   └── data/
│       ├── LlmSession.kt          # LiteRT LM engine
│       ├── ModelDownloader.kt
│       ├── EmbeddingSession.kt
│       ├── SemanticRagService.kt
│       ├── RagKnowledgeManager.kt
│       ├── TokenChunker.kt
│       ├── DocumentTextExtractor.kt
│       ├── ConversationPromptBuilder.kt
│       ├── RagPromptBuilder.kt
│       └── rag/                   # Room entities & DAO
└── res/

app/src/test/                      # JVM unit tests for RAG & prompts
```

---

## Setup & Configuration

### Prerequisites

- Android Studio with SDK 36
- Physical device or emulator with **arm64-v8a** (required for LiteRT native libs)
- Hugging Face account with accepted licenses for chosen models

### HF token

Add to `local.properties` at the project root (not committed):

```properties
HF_TOKEN=hf_your_token_here
```

Rebuild so `BuildConfig.HF_TOKEN` is injected for authenticated downloads.

### Run

1. Open the project in Android Studio.
2. Sync Gradle.
3. Run the `app` configuration on an arm64 device.
4. Download a chat model from the setup screen.
5. (Optional) Open the notes sheet → download the embedding model → add notes or import PDFs for RAG.

---

## Key Design Decisions

| Decision | Why |
|----------|-----|
| **LiteRT LM instead of cloud APIs** | Privacy, offline use, no per-token cost on device |
| **Reset conversation each turn** | Prevents RAG prompt bloat and duplicate context in LiteRT |
| **Separate embedding download** | Keeps initial app footprint smaller; chat works without RAG |
| **Close embedding session before LLM** | Reduces peak RAM on mid-range phones |
| **Hybrid vector + keyword retrieval** | Better recall when semantic similarity alone misses exact terms |
| **Note-only RAG corpus** | Chat history is stored for UI but not embedded or retrieved |
| **Portuguese RAG prompt wrapper** | Aligns with multilingual E5 and Brazilian student use case |
| **GPU then CPU backend** | Faster when GPU delegate works; graceful fallback |

---

## Testing

Run unit tests from Android Studio or:

```bash
./gradlew :app:testDebugUnitTest
```

Coverage includes: `RagPromptBuilder`, `RagRetriever`, `ConversationPromptBuilder`, `RagQueryPolicy`, `TokenChunker`, `VectorRetriever`, `HybridRetriever`, `DocumentTextExtractor`, `UserPromptAugmenter`.

---

## Summary

This project is a **fully local Android teaching assistant**: Jetpack Compose UI, LiteRT LM for chat, LiteRT/TFLite for multilingual embeddings, Room for persistence, and a **semantic + keyword RAG** layer over student notes and imported documents. Everything runs on the phone after models are downloaded — built for clear explanations, multilingual replies, and study material grounded answers.
