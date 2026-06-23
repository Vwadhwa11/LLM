# Bugfix Requirements Document

## Introduction

This bugfix addresses critical stability issues in the Android LLM application when using the Qwen 2.5 1.5B model. The app consistently crashes at the moment of LLM response generation, preventing users from receiving any output. Investigation reveals this is closely related to excessive RAM usage (~6GB spike during generation) when RAG features (embeddings and retrieval) are enabled. The crash manifests as an OutOfMemoryError that forces the app to exit to the home screen.

**Target Environment:**
- Model: Qwen 2.5 1.5B Instruct (1.5 GB download)
- Device RAM: 6GB total
- Android version: Android 12 (target compatibility: Android 8+)
- RAG features: Enabled (embeddings + note retrieval active)

**Impact:**
- App is unusable with Qwen 2.5 1.5B when RAG is enabled
- Users cannot generate responses, rendering the teaching assistant functionality non-operational
- Memory pressure affects overall device stability

## Bug Analysis

### Current Behavior (Defect)

1.1 WHEN the user sends a message with Qwen 2.5 1.5B model loaded AND RAG features are enabled (embeddings + retrieval) THEN the system crashes with OutOfMemoryError at the moment generation starts

1.2 WHEN Qwen 2.5 1.5B model is generating a response with RAG features enabled THEN the system consumes up to 6GB of RAM during the generation phase

1.3 WHEN the OutOfMemoryError occurs during generation THEN the system exits the app and returns to the device home screen without generating any response

1.4 WHEN both LLM session and embedding session are loaded simultaneously with Qwen 2.5 1.5B THEN the system experiences peak memory pressure exceeding available device RAM

### Expected Behavior (Correct)

2.1 WHEN the user sends a message with Qwen 2.5 1.5B model loaded AND RAG features are enabled THEN the system SHALL successfully generate a response without crashing or running out of memory

2.2 WHEN Qwen 2.5 1.5B model is generating a response with RAG features enabled THEN the system SHALL keep peak RAM usage within safe limits for 6GB devices (targeting ~3-4GB maximum usage during generation)

2.3 WHEN memory pressure is detected during generation with Qwen 2.5 1.5B THEN the system SHALL gracefully manage memory by closing unused sessions (e.g., embedding session) before starting LLM generation

2.4 WHEN both RAG retrieval and LLM generation are needed THEN the system SHALL perform RAG retrieval first, close the embedding session, then start LLM generation to avoid simultaneous memory peaks

### Unchanged Behavior (Regression Prevention)

3.1 WHEN using Gemma 3 1B model with RAG features enabled THEN the system SHALL CONTINUE TO generate responses successfully without crashes or memory issues

3.2 WHEN using any model with RAG features disabled THEN the system SHALL CONTINUE TO function normally without memory-related crashes

3.3 WHEN Qwen 2.5 1.5B model is used on devices with 8GB+ RAM THEN the system SHALL CONTINUE TO generate responses successfully

3.4 WHEN RAG retrieval completes and returns context chunks THEN the system SHALL CONTINUE TO inject them correctly into the LLM prompt

3.5 WHEN the user sends a message that triggers RAG retrieval (non-greeting, sufficient length) THEN the system SHALL CONTINUE TO retrieve relevant knowledge chunks from the semantic index

3.6 WHEN LLM generation completes successfully THEN the system SHALL CONTINUE TO stream tokens correctly and display the response in the UI

3.7 WHEN the conversation history is maintained across multiple turns THEN the system SHALL CONTINUE TO preserve context correctly

3.8 WHEN memory tier detection determines device capabilities (4GB/6GB/8GB+) THEN the system SHALL CONTINUE TO apply appropriate resource limits and configurations

## Bug Condition Derivation

### Bug Condition Function

```pascal
FUNCTION isBugCondition(X)
  INPUT: X of type GenerationRequest {
    model: LocalLlmModel,
    deviceRamMb: Integer,
    ragEnabled: Boolean,
    embeddingSessionLoaded: Boolean,
    llmSessionLoaded: Boolean,
    messageText: String
  }
  OUTPUT: boolean
  
  // Bug occurs when Qwen 2.5 1.5B is used on 6GB device with RAG enabled
  // and both embedding + LLM sessions are loaded simultaneously
  RETURN (
    X.model.id = "qwen2_5_1_5b_instruct" AND
    X.deviceRamMb <= 6144 AND
    X.ragEnabled = true AND
    X.embeddingSessionLoaded = true AND
    X.llmSessionLoaded = true
  )
END FUNCTION
```

### Property Specification: Fix Checking

```pascal
// Property: Fix Checking - Memory-Safe Generation with Qwen 2.5 1.5B
FOR ALL X WHERE isBugCondition(X) DO
  result ← generateResponse'(X)
  ASSERT (
    no_crash(result) AND
    response_generated(result) AND
    peak_memory_mb(result) <= 4096 AND
    embedding_session_closed_before_generation(result)
  )
END FOR
```

**Key Definitions:**
- **F**: The original generation flow that loads both embedding session (for RAG) and LLM session simultaneously, causing memory overflow
- **F'**: The fixed generation flow that performs RAG retrieval, closes the embedding session, then starts LLM generation

### Property Specification: Preservation Checking

```pascal
// Property: Preservation Checking - Non-Buggy Scenarios Unaffected
FOR ALL X WHERE NOT isBugCondition(X) DO
  ASSERT F(X) = F'(X)
END FOR
```

**Explanation:** For all non-buggy inputs (different models, higher RAM devices, RAG disabled, or scenarios where sessions aren't loaded simultaneously), the fixed code must behave identically to the original code. This ensures we don't break existing functionality for Gemma models, 8GB+ devices, or non-RAG scenarios.

### Concrete Counterexamples

**Example 1: Qwen 2.5 1.5B on 6GB device with RAG enabled**
```
Input:
  model = Qwen 2.5 1.5B Instruct
  deviceRamMb = 6144
  ragEnabled = true
  embeddingSessionLoaded = true (for retrieval)
  llmSessionLoaded = true (for generation)
  messageText = "Explain photosynthesis"

Current Behavior (F):
  1. RAG retrieval runs with embedding session loaded
  2. LLM session starts generation while embedding session still in memory
  3. Peak RAM spikes to ~6GB
  4. OutOfMemoryError thrown
  5. App crashes to home screen

Expected Behavior (F'):
  1. RAG retrieval runs with embedding session loaded
  2. Embedding session closed before LLM generation
  3. LLM generation starts with freed memory
  4. Peak RAM stays ~3-4GB
  5. Response generated successfully
```

**Example 2: Gemma 3 1B on 6GB device with RAG enabled (preservation case)**
```
Input:
  model = Gemma 3 1B IT
  deviceRamMb = 6144
  ragEnabled = true
  embeddingSessionLoaded = true
  llmSessionLoaded = true
  messageText = "What is DNA?"

Current Behavior (F):
  Response generated successfully (Gemma 3 1B has smaller memory footprint)

Expected Behavior (F'):
  Response generated successfully (must remain unchanged)
```
