# LLM Crash and Memory Fix - Bugfix Design

## Overview

This bugfix addresses critical OutOfMemoryError crashes in the Android LLM application when using Qwen 2.5 1.5B model with RAG features enabled on 6GB devices. The crash occurs because both the embedding session (for RAG retrieval) and LLM session (for generation) are loaded simultaneously in memory, causing peak RAM to spike to ~6GB and trigger an OutOfMemoryError.

The fix implements a memory-safe generation flow by ensuring the embedding session is **explicitly closed after RAG retrieval completes and before LLM generation begins**. This prevents simultaneous memory peaks and keeps total RAM usage within safe limits (~3-4GB) for 6GB devices.

**Key Insight:** The current code already calls `ragKnowledgeManager.releaseMemoryForInference()` and `embeddingSession.close()` in several places, but the timing is not guaranteed to occur **between RAG retrieval completion and LLM generation start**. The fix will add an explicit close call at the critical boundary point.

## Glossary

- **Bug_Condition (C)**: The condition that triggers the bug - when Qwen 2.5 1.5B is used on a 6GB device with RAG enabled, and both embedding and LLM sessions are loaded simultaneously during generation
- **Property (P)**: The desired behavior when the bug condition holds - the system successfully generates responses without crashing, keeping peak RAM under 4GB
- **Preservation**: Existing functionality that must remain unchanged - RAG retrieval accuracy, other models' behavior, 8GB+ device performance, non-RAG scenarios
- **EmbeddingSession**: The TensorFlow Lite interpreter instance that runs the multilingual-e5-small embedding model for RAG semantic search
- **LlmSession**: The LiteRT LM runtime instance that runs chat models (Gemma 3 1B, Qwen 2.5 1.5B) for response generation
- **buildModelPrompt()**: The suspend function in ChatViewModel.sendMessage that orchestrates RAG retrieval (keyword and semantic) and constructs the final prompt
- **runGenerationStream()**: The suspend function in ChatViewModel that executes LLM inference and streams response tokens to the UI
- **ragKnowledgeManager.buildPromptResult()**: The method that performs semantic RAG retrieval using the embedding session and returns the augmented prompt with retrieved chunks
- **SemanticRagService.retrieveChunks()**: The method that loads the embedding model, embeds the query, performs vector search, and returns relevant chunks
- **Memory Tier**: Device RAM classification (4GB/6GB/8GB+) used by DeviceMemoryGuard to determine resource allocation strategies

## Bug Details

### Bug Condition

The bug manifests when a user sends a message with Qwen 2.5 1.5B model on a 6GB device with RAG features enabled. The system loads the embedding session to perform RAG retrieval, but fails to close it before starting LLM generation. With both sessions loaded simultaneously, peak RAM spikes to ~6GB, exceeding available device memory and triggering an OutOfMemoryError that crashes the app.

**Formal Specification:**
```
FUNCTION isBugCondition(input)
  INPUT: input of type GenerationRequest {
    model: LocalLlmModel,
    deviceRamMb: Integer,
    ragEnabled: Boolean,
    embeddingSessionLoaded: Boolean,
    llmSessionLoaded: Boolean,
    messageText: String
  }
  OUTPUT: boolean
  
  RETURN (
    input.model.id = "qwen2_5_1_5b_instruct" AND
    input.deviceRamMb <= 6144 AND
    input.ragEnabled = true AND
    input.embeddingSessionLoaded = true AND
    input.llmSessionLoaded = true
  )
END FUNCTION
```

### Examples

- **Example 1 (Bug Condition - Qwen on 6GB with RAG):**
  - Input: User sends "Explain photosynthesis" with Qwen 2.5 1.5B on 6GB device, RAG enabled
  - Current Behavior: `buildModelPrompt()` calls `ragKnowledgeManager.buildPromptResult()` → loads embedding session for semantic search → returns prompt → LLM generation starts with embedding session still in memory → peak RAM ~6GB → OutOfMemoryError → app crashes
  - Expected Behavior: RAG retrieval completes → embedding session explicitly closed → LLM generation starts → peak RAM ~3-4GB → response generated successfully

- **Example 2 (Bug Condition - Keyword RAG only, but embedding session cached):**
  - Input: User sends "biology" with Qwen 2.5 1.5B on 6GB device, RAG enabled, embedding model downloaded
  - Current Behavior: Keyword RAG succeeds → embedding session may remain loaded from previous query → LLM generation starts → memory pressure → possible crash
  - Expected Behavior: After prompt construction (whether semantic or keyword RAG), embedding session is guaranteed closed before LLM generation

- **Example 3 (Edge Case - Semantic RAG disabled by memory tier but session cached):**
  - Input: User sends "What is DNA?" on 6GB device with Gemma 3 1B after previously using semantic RAG
  - Current Behavior: `useSemanticRag = false` due to memory tier check → keyword fallback → but embedding session might still be cached → generation proceeds with possible memory pressure
  - Expected Behavior: Embedding session closed regardless of whether semantic RAG was actually used

- **Example 4 (Edge Case - RAG retrieval throws exception):**
  - Input: Semantic RAG fails with exception during `buildModelPrompt()`
  - Current Behavior: Exception caught, fallback to no-RAG prompt, but embedding session may remain loaded
  - Expected Behavior: Embedding session closed even when exceptions occur during RAG retrieval

## Expected Behavior

### Preservation Requirements

**Unchanged Behaviors:**
- Gemma 3 1B model must continue to work without crashes on 6GB devices with RAG enabled
- Any model must continue to work on 8GB+ devices without memory issues
- All models must continue to work with RAG disabled
- RAG retrieval accuracy and relevance scoring must remain unchanged
- Keyword-only RAG fallback must continue to work when embedding model is not downloaded
- RAG query policy (skipping greetings, short messages) must remain unchanged
- Conversation history augmentation must continue to work correctly
- Retry logic (empty response, generic greeting detection, OOM recovery) must remain unchanged
- Streaming UI updates must continue to work smoothly
- Message persistence and conversation management must remain unchanged

**Scope:**
All inputs that do NOT involve the simultaneous presence of Qwen 2.5 1.5B model, 6GB device constraint, and active RAG with embedding session should be completely unaffected by this fix. This includes:
- Different models (Gemma 3 1B, Qwen3 0.6B)
- Higher RAM devices (8GB+ phones, tablets)
- RAG disabled scenarios
- Keyword-only RAG scenarios (embedding model not downloaded)
- Non-retrieval queries (greetings, very short messages blocked by RagQueryPolicy)

## Hypothesized Root Cause

Based on the bug description and code analysis, the root cause is **inadequate embedding session lifecycle management at the critical boundary between RAG retrieval and LLM generation**:

1. **Insufficient Close Call Placement**: The current code calls `ragKnowledgeManager.releaseMemoryForInference()` at the beginning of `sendMessage()` (line ~927) and `embeddingSession.close()` is called within `buildPromptResult()` in a finally block. However, there is **no guaranteed close call immediately after `buildModelPrompt()` completes and before `runGenerationStream()` starts** in the main generation path.

2. **Race Condition Window**: Between the completion of `buildModelPrompt()` (line ~1105) and the start of `runGenerationStream()` (line ~1130), there's a window where:
   - The embedding session may still be loaded (especially if semantic RAG was skipped but session was previously cached)
   - Conversation history is being constructed (line ~1111-1124)
   - Another call to `releaseMemoryForInference()` occurs (line ~1127), but this may not be sufficient if the session is still referenced

3. **Memory Tier Check Timing**: The semantic RAG path includes `embeddingSession.close()` in `SemanticRagService.retrieveChunks()` finally block, but this only executes when semantic RAG is actually attempted. On 6GB devices, the code path checks `memoryTier != EIGHT_GB_PLUS` (line ~973) and may skip semantic RAG entirely, leaving the session unclosed if it was previously loaded.

4. **Exception Path Gaps**: If an exception occurs during `buildModelPrompt()` before reaching the semantic RAG path, the embedding session may not be closed before generation begins.

## Correctness Properties

Property 1: Bug Condition - Memory-Safe Generation with Qwen 2.5 1.5B on 6GB Devices

_For any_ generation request where Qwen 2.5 1.5B model is used on a device with 6GB RAM or less, RAG is enabled, and the user sends a message that triggers RAG retrieval, the fixed sendMessage function SHALL ensure the embedding session is explicitly closed after RAG prompt construction completes and before LLM generation begins, resulting in successful response generation without OutOfMemoryError and peak RAM staying within 3-4GB.

**Validates: Requirements 2.1, 2.2, 2.3, 2.4**

Property 2: Preservation - Non-Buggy Scenario Behavior Unchanged

_For any_ generation request where the bug condition does NOT hold (different models, higher RAM devices, RAG disabled, or scenarios where sessions are not simultaneously loaded), the fixed sendMessage function SHALL produce exactly the same behavior as the original function, preserving existing RAG retrieval accuracy, generation quality, streaming behavior, error handling, and all other functionality.

**Validates: Requirements 3.1, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8**

## Fix Implementation

### Changes Required

Assuming our root cause analysis is correct (inadequate close call placement at the critical boundary):

**File**: `app/src/main/java/com/magic/useLLm/viewmodel/ChatViewModel.kt`

**Function**: `sendMessage(text: String)` (starting at line ~889)

**Specific Changes**:

1. **Add Explicit Close After buildModelPrompt()**: Immediately after `buildModelPrompt()` completes and before any conversation history construction or LLM generation begins, add an explicit call to ensure the embedding session is closed:

   ```kotlin
   // After line ~1105 where buildModelPrompt() is called:
   var ragResult = buildModelPrompt()
   
   // NEW: Guarantee embedding session is closed before LLM generation
   ragKnowledgeManager.releaseMemoryForInference()
   LlmLogger.i("RAG: embedding session closed after prompt construction")
   
   var modelPrompt = ragResult.prompt
   var usedRag = ragResult.usedRagContext
   // ... rest of the code
   ```

2. **Verify Existing Close Calls Are Preserved**: The existing close calls in `SemanticRagService.retrieveChunks()` finally block (line ~102-104 in SemanticRagService.kt) and in `RagKnowledgeManager.buildPromptResult()` finally block (line ~122-125 in RagKnowledgeManager.kt) should be preserved. These provide defense-in-depth but are not sufficient alone.

3. **Add Safety Close Before runGenerationStream()**: Since there's already a `releaseMemoryForInference()` call at line ~1127, we should verify it's functioning correctly. However, the new close call after `buildModelPrompt()` is the primary fix.

4. **No Changes to Other Close Call Sites**: The existing calls to `releaseMemoryForInference()` at the beginning of `sendMessage()` (line ~927) and within `buildModelPrompt()` (line ~999) serve different purposes (pre-clearing before retrieval) and should remain unchanged.

5. **Add Logging for Debugging**: Add clear log messages around the close calls to help diagnose memory issues in the field:

   ```kotlin
   LlmLogger.i("RAG: embedding session closed after prompt construction (before LLM generation)")
   ```

### Implementation Strategy

The fix is **minimal and surgical**:
- Add a single guaranteed close call at the critical boundary point (after RAG, before LLM)
- Preserve all existing close calls as defense-in-depth
- Add logging to verify the fix in production
- No changes to RAG retrieval logic, prompt construction, or generation flow
- No changes to memory tier detection or device capability checks

This ensures the fix addresses the root cause without introducing regressions or altering existing behavior for non-buggy scenarios.

## Testing Strategy

### Validation Approach

The testing strategy follows a two-phase approach: first, surface counterexamples that demonstrate the bug on unfixed code by monitoring memory usage and crash behavior; then verify the fix works correctly and preserves existing behavior.

### Exploratory Bug Condition Checking

**Goal**: Surface counterexamples that demonstrate the bug BEFORE implementing the fix. Confirm or refute the root cause analysis (inadequate close call placement). If we refute, we will need to re-hypothesize.

**Test Plan**: Write instrumentation tests that simulate the bug condition by sending messages with Qwen 2.5 1.5B on a 6GB device with RAG enabled. Monitor memory usage using Android Memory Profiler and Debug.MemoryInfo to observe embedding session lifecycle. Run tests on UNFIXED code to observe OutOfMemoryError and identify exactly when/why the embedding session remains loaded.

**Test Cases**:
1. **Semantic RAG Path Test**: Send "Explain photosynthesis" on 6GB device with Qwen 2.5 1.5B, RAG enabled, embedding model downloaded, notes present (will fail on unfixed code with OOM)
2. **Keyword RAG with Cached Session Test**: Send two messages in sequence - first triggers semantic RAG, second uses keyword fallback - verify second message doesn't crash due to cached embedding session (may fail on unfixed code)
3. **Memory Tier Boundary Test**: Send message on exactly 6GB device vs 6.5GB device to verify memory tier detection and session closure behavior (6GB device will fail on unfixed code)
4. **RAG Exception Path Test**: Simulate embedding model load failure during RAG retrieval and verify generation still works (may fail if session not closed on exception path)

**Expected Counterexamples**:
- OutOfMemoryError occurs during `runGenerationStream()` when both embedding and LLM sessions are loaded
- Memory profiler shows embedding session interpreter remains allocated during LLM generation
- Possible causes: missing close call after buildModelPrompt(), cached session not cleared, exception path doesn't close session

**Instrumentation Approach**:
```kotlin
@Test
fun testQwen25_6GbDevice_RagEnabled_ShouldNotCrash() {
    // Arrange: Mock 6GB device with Qwen 2.5 1.5B
    val deviceMemory = 6144 // MB
    val model = LocalLlmModel.QWEN2_5_1_5B_INSTRUCT
    val ragEnabled = true
    
    // Add test note to enable RAG
    ragRepository.addNote("Biology", "Photosynthesis is...")
    
    // Act: Send message that triggers RAG
    val message = "Explain photosynthesis"
    
    // Assert: Should not throw OutOfMemoryError
    // Should generate response successfully
    // Peak memory should stay under 4GB
}
```

### Fix Checking

**Goal**: Verify that for all inputs where the bug condition holds, the fixed function produces the expected behavior (no crash, peak RAM < 4GB, embedding session closed before generation).

**Pseudocode:**
```
FOR ALL input WHERE isBugCondition(input) DO
  result := sendMessage_fixed(input)
  ASSERT (
    no_crash(result) AND
    response_generated(result) AND
    peak_memory_mb(result) <= 4096 AND
    embedding_session_closed_before_generation(result)
  )
END FOR
```

**Testing Approach**: Since this involves memory management and session lifecycle, manual testing with Android Profiler on real 6GB devices is essential. Automated tests can verify no crashes occur, but memory profiling requires manual inspection.

**Test Plan**:
1. Install fixed build on 6GB device (e.g., Samsung Galaxy A52, OnePlus Nord N200)
2. Enable RAG, download embedding model, add sample notes
3. Load Qwen 2.5 1.5B model
4. Attach Android Memory Profiler
5. Send multiple messages that trigger semantic RAG
6. Verify in profiler:
   - Embedding session interpreter is deallocated before LLM generation starts
   - Peak memory stays under 4GB during generation
   - No OutOfMemoryError occurs
7. Repeat for different message types (factual questions, greetings, math problems)

### Preservation Checking

**Goal**: Verify that for all inputs where the bug condition does NOT hold, the fixed function produces the same result as the original function.

**Pseudocode:**
```
FOR ALL input WHERE NOT isBugCondition(input) DO
  ASSERT sendMessage_original(input) = sendMessage_fixed(input)
END FOR
```

**Testing Approach**: Property-based testing is recommended for preservation checking because it generates many test cases automatically across the input domain and catches edge cases that manual tests might miss.

**Test Plan**: Observe behavior on UNFIXED code first for non-buggy scenarios, then write tests capturing that behavior and verify they pass on FIXED code.

**Test Cases**:

1. **Gemma 3 1B Preservation (6GB Device, RAG Enabled)**:
   - Observe on unfixed code: Send messages with Gemma 3 1B on 6GB device with RAG enabled → works correctly
   - Write test: Verify fixed code produces identical responses and memory profile
   - Expected: No behavior change (Gemma 3 1B has smaller memory footprint)

2. **8GB+ Device Preservation (Qwen 2.5 1.5B, RAG Enabled)**:
   - Observe on unfixed code: Send messages with Qwen 2.5 1.5B on 8GB device with RAG enabled → works correctly
   - Write test: Verify fixed code produces identical responses
   - Expected: No behavior change (8GB devices have sufficient RAM for both sessions)

3. **RAG Disabled Preservation (All Models, All Devices)**:
   - Observe on unfixed code: Send messages with RAG disabled → works correctly
   - Write test: Verify fixed code produces identical responses
   - Expected: No behavior change (embedding session never loaded)

4. **Keyword-Only RAG Preservation (Embedding Model Not Downloaded)**:
   - Observe on unfixed code: Send messages with RAG enabled but embedding model not downloaded → keyword fallback works
   - Write test: Verify fixed code produces identical keyword matches and responses
   - Expected: No behavior change (semantic RAG path never entered)

5. **RAG Retrieval Accuracy Preservation**:
   - Observe on unfixed code: Semantic and keyword RAG return specific chunks with specific similarity scores
   - Write test: Verify fixed code returns same chunks with same scores
   - Expected: No change to retrieval logic, scoring, or ranking

6. **Streaming Behavior Preservation**:
   - Observe on unfixed code: Response tokens stream to UI with specific flush intervals
   - Write test: Verify fixed code streams tokens identically
   - Expected: No change to generation flow or UI updates

7. **Error Handling Preservation**:
   - Observe on unfixed code: Empty response retry, generic greeting detection, OOM recovery all work
   - Write test: Verify fixed code handles errors identically
   - Expected: No change to exception handling or retry logic

### Unit Tests

- Test that `releaseMemoryForInference()` correctly closes embedding session
- Test that close call after `buildModelPrompt()` executes in all code paths (semantic RAG, keyword RAG, no RAG, exception paths)
- Test that embedding session remains closed during `runGenerationStream()`
- Mock EmbeddingSession to verify close() is called at expected points
- Test edge cases: RAG query policy blocks retrieval, embedding model not downloaded, retrieval returns no chunks

### Property-Based Tests

- Generate random user messages (varying lengths, content types, languages) and verify:
  - Qwen 2.5 1.5B on 6GB device with RAG enabled never crashes (fix checking)
  - Response quality and relevance is unchanged compared to baseline (preservation)
  - Memory usage stays within bounds for all message types
- Generate random device configurations (RAM tiers, model choices, RAG settings) and verify:
  - Non-buggy configurations produce identical behavior to unfixed code (preservation)
  - Buggy configurations no longer crash (fix checking)

### Integration Tests

- Full end-to-end test: User adds notes → downloads embedding model → indexes notes → sends multiple questions with Qwen 2.5 1.5B on 6GB device → all responses generated successfully
- Memory pressure test: Send 10 consecutive messages with semantic RAG on 6GB device → verify no cumulative memory leaks or crashes
- Mixed model test: Alternate between Gemma 3 1B and Qwen 2.5 1.5B → verify both work correctly and embedding session is properly managed across model switches
- RAG toggle test: Enable RAG → send message → disable RAG → send message → enable RAG → verify no state corruption or memory issues
