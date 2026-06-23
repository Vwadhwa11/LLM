# Implementation Plan

## Overview

This implementation plan follows the bugfix exploratory workflow using the bug condition methodology. We will first write tests to understand the bug (exploration), then preserve existing behavior (preservation), and finally implement the fix with verification.

**Bug Summary**: Qwen 2.5 1.5B model crashes with OutOfMemoryError on 6GB devices when RAG is enabled because embedding session remains loaded during LLM generation, causing peak RAM to spike to ~6GB.

**Fix Summary**: Add explicit embedding session close call after `buildModelPrompt()` completes and before LLM generation begins to guarantee memory is freed between RAG retrieval and generation phases.

---

## Tasks

- [-] 1. Write bug condition exploration test
  - **Property 1: Bug Condition** - Qwen 2.5 1.5B on 6GB Device with RAG Enabled Crashes During Generation
  - **CRITICAL**: This test MUST FAIL on unfixed code - failure confirms the bug exists
  - **DO NOT attempt to fix the test or the code when it fails**
  - **NOTE**: This test encodes the expected behavior - it will validate the fix when it passes after implementation
  - **GOAL**: Surface counterexamples that demonstrate OutOfMemoryError occurs when both embedding and LLM sessions are loaded simultaneously
  - **Scoped PBT Approach**: Scope the property to the concrete failing case - Qwen 2.5 1.5B model with RAG enabled on 6GB device with message "Explain photosynthesis"
  - Create instrumentation test in `app/src/androidTest/java/com/magic/useLLm/bugfix/` named `LlmCrashAndMemoryFixTest.kt`
  - Test implementation details from Bug Condition in design:
    - Mock device RAM at 6144 MB (6GB device)
    - Load Qwen 2.5 1.5B model (`LocalLlmModel.QWEN2_5_1_5B_INSTRUCT`)
    - Enable RAG features (embeddings + retrieval)
    - Add sample biology note to enable RAG retrieval: "Photosynthesis is the process by which plants convert sunlight into chemical energy..."
    - Send message "Explain photosynthesis" that triggers semantic RAG
    - Monitor memory usage using `Debug.MemoryInfo` to capture peak RAM
    - Use Android Memory Profiler or heap dumps to verify embedding session interpreter remains loaded during generation
  - The test assertions should match the Expected Behavior Properties from design:
    - Assert no OutOfMemoryError is thrown (will fail on unfixed code)
    - Assert response is generated successfully (will fail on unfixed code)
    - Assert peak memory stays under 4096 MB (will fail on unfixed code)
    - Assert embedding session is closed before LLM generation starts (will fail on unfixed code)
  - Run test on UNFIXED code
  - **EXPECTED OUTCOME**: Test FAILS with OutOfMemoryError (this is correct - it proves the bug exists)
  - Document counterexamples found to understand root cause:
    - Expected: "OutOfMemoryError occurs during runGenerationStream() when both embedding session (~2GB) and LLM session (~4GB) are loaded simultaneously"
    - Expected: "Memory profiler shows embedding session interpreter remains allocated after buildModelPrompt() completes"
  - Mark task complete when test is written, run, and failure is documented
  - _Requirements: 1.1, 1.2, 1.3, 1.4_

- [x] 2. Write preservation property tests (BEFORE implementing fix)
  - **Property 2: Preservation** - Non-Buggy Scenarios Continue to Work Correctly
  - **IMPORTANT**: Follow observation-first methodology
  - Observe behavior on UNFIXED code for non-buggy inputs (where isBugCondition returns false)
  - Write property-based tests capturing observed behavior patterns from Preservation Requirements
  - Property-based testing generates many test cases for stronger guarantees
  - Create test cases in `LlmCrashAndMemoryFixTest.kt`:
    - **Test 2.1**: Gemma 3 1B on 6GB device with RAG enabled
      - Observe: Gemma 3 1B generates responses successfully without crashes
      - Property: For all messages with Gemma 3 1B model on 6GB devices with RAG enabled, response is generated without OutOfMemoryError
      - _Requirements: 3.1_
    - **Test 2.2**: Qwen 2.5 1.5B on 8GB+ device with RAG enabled
      - Observe: Qwen 2.5 1.5B generates responses successfully on higher RAM devices
      - Property: For all messages with Qwen 2.5 1.5B on devices with RAM > 6144 MB, response is generated without memory issues
      - _Requirements: 3.3_
    - **Test 2.3**: Any model with RAG disabled
      - Observe: All models work correctly when RAG features are disabled
      - Property: For all models with ragEnabled = false, response is generated without memory-related crashes
      - _Requirements: 3.2_
    - **Test 2.4**: RAG retrieval accuracy preserved
      - Observe: Semantic RAG returns specific chunks with specific similarity scores on unfixed code
      - Property: For all RAG queries, the retrieved chunks and similarity scores remain unchanged
      - _Requirements: 3.4, 3.5_
    - **Test 2.5**: Streaming behavior preserved
      - Observe: Response tokens stream to UI with correct flush intervals on unfixed code
      - Property: For all generation requests, token streaming behavior is identical to baseline
      - _Requirements: 3.6_
    - **Test 2.6**: Conversation history preserved
      - Observe: Multi-turn conversations maintain context correctly on unfixed code
      - Property: For all multi-turn conversations, context is preserved identically
      - _Requirements: 3.7_
    - **Test 2.7**: Memory tier detection preserved
      - Observe: Device RAM classification (4GB/6GB/8GB+) works correctly on unfixed code
      - Property: For all device configurations, memory tier detection produces identical results
      - _Requirements: 3.8_
  - Run tests on UNFIXED code
  - **EXPECTED OUTCOME**: Tests PASS (this confirms baseline behavior to preserve)
  - Mark task complete when tests are written, run, and passing on unfixed code
  - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8_

- [ ] 3. Fix for Qwen 2.5 1.5B OutOfMemoryError on 6GB devices with RAG enabled

  - [ ] 3.1 Implement the fix in ChatViewModel.sendMessage()
    - Open file: `app/src/main/java/com/magic/useLLm/viewmodel/ChatViewModel.kt`
    - Locate the `sendMessage(text: String)` function (starting around line ~889)
    - Find the call to `buildModelPrompt()` (around line ~1105)
    - Add explicit embedding session close call immediately after `buildModelPrompt()` completes and before conversation history construction:
      ```kotlin
      // After line ~1105 where buildModelPrompt() is called:
      var ragResult = buildModelPrompt()
      
      // NEW: Guarantee embedding session is closed before LLM generation
      ragKnowledgeManager.releaseMemoryForInference()
      LlmLogger.i("RAG: embedding session closed after prompt construction (before LLM generation)")
      
      var modelPrompt = ragResult.prompt
      var usedRag = ragResult.usedRagContext
      // ... rest of the code continues unchanged
      ```
    - Verify existing close calls are preserved:
      - Close call in `SemanticRagService.retrieveChunks()` finally block (defense-in-depth)
      - Close call in `RagKnowledgeManager.buildPromptResult()` finally block (defense-in-depth)
      - Pre-clearing call at beginning of `sendMessage()` (line ~927)
    - Add logging for debugging: Include clear log message "RAG: embedding session closed after prompt construction (before LLM generation)"
    - No changes to RAG retrieval logic, prompt construction, generation flow, or memory tier detection
    - _Bug_Condition: isBugCondition(input) where input.model.id = "qwen2_5_1_5b_instruct" AND input.deviceRamMb <= 6144 AND input.ragEnabled = true AND input.embeddingSessionLoaded = true AND input.llmSessionLoaded = true_
    - _Expected_Behavior: For all inputs satisfying Bug_Condition, no_crash(result) AND response_generated(result) AND peak_memory_mb(result) <= 4096 AND embedding_session_closed_before_generation(result)_
    - _Preservation: For all inputs where NOT isBugCondition(input), behavior must remain identical to unfixed code (Gemma 3 1B works, 8GB+ devices work, RAG disabled works, RAG accuracy preserved, streaming preserved, conversation history preserved, memory tier detection preserved)_
    - _Requirements: 1.1, 1.2, 1.3, 1.4, 2.1, 2.2, 2.3, 2.4, 3.1, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8_

  - [~] 3.2 Verify bug condition exploration test now passes
    - **Property 1: Expected Behavior** - Qwen 2.5 1.5B Generates Responses Successfully on 6GB Devices with RAG
    - **IMPORTANT**: Re-run the SAME test from task 1 - do NOT write a new test
    - The test from task 1 encodes the expected behavior
    - When this test passes, it confirms the expected behavior is satisfied
    - Run bug condition exploration test from step 1: `LlmCrashAndMemoryFixTest.testQwen25_6GbDevice_RagEnabled_ShouldNotCrash()`
    - **EXPECTED OUTCOME**: Test PASSES (confirms bug is fixed)
    - Verify with Android Memory Profiler:
      - Embedding session interpreter is deallocated after `buildModelPrompt()` completes
      - Peak memory stays under 4GB during LLM generation
      - No OutOfMemoryError occurs
    - Manual testing on real 6GB device (Samsung Galaxy A52, OnePlus Nord N200, etc.):
      - Install fixed build
      - Enable RAG, download embedding model, add sample notes
      - Load Qwen 2.5 1.5B model
      - Attach Android Memory Profiler
      - Send multiple messages that trigger semantic RAG (e.g., "Explain photosynthesis", "What is DNA?", "Describe the solar system")
      - Verify no crashes occur and responses are generated successfully
    - _Requirements: 2.1, 2.2, 2.3, 2.4_

  - [~] 3.3 Verify preservation tests still pass
    - **Property 2: Preservation** - All Non-Buggy Scenarios Remain Unchanged
    - **IMPORTANT**: Re-run the SAME tests from task 2 - do NOT write new tests
    - Run preservation property tests from step 2:
      - Test 2.1: Gemma 3 1B on 6GB device with RAG enabled
      - Test 2.2: Qwen 2.5 1.5B on 8GB+ device with RAG enabled
      - Test 2.3: Any model with RAG disabled
      - Test 2.4: RAG retrieval accuracy preserved
      - Test 2.5: Streaming behavior preserved
      - Test 2.6: Conversation history preserved
      - Test 2.7: Memory tier detection preserved
    - **EXPECTED OUTCOME**: All tests PASS (confirms no regressions)
    - Verify behavior is identical to baseline:
      - RAG returns same chunks with same similarity scores
      - Streaming flushes tokens at same intervals
      - Conversation history maintains context identically
      - Memory tier detection produces same classifications
    - Manual testing for preservation:
      - Test Gemma 3 1B on 6GB device with RAG enabled → should work identically to before
      - Test Qwen 2.5 1.5B on 8GB tablet → should work identically to before
      - Test with RAG disabled → should work identically to before
      - Test keyword-only RAG (embedding model not downloaded) → should work identically to before
    - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8_

- [~] 4. Checkpoint - Ensure all tests pass
  - Run full instrumentation test suite: `./gradlew connectedAndroidTest`
  - Verify all tests in `LlmCrashAndMemoryFixTest.kt` pass:
    - Bug condition exploration test (Property 1) passes
    - All preservation tests (Property 2) pass
  - Run existing unit tests to ensure no regressions: `./gradlew test`
  - Manual end-to-end verification on 6GB device:
    - Load Qwen 2.5 1.5B model
    - Enable RAG, add notes, download embedding model
    - Send 10 consecutive messages with semantic RAG
    - Verify all responses generated successfully without crashes
    - Monitor memory with Android Profiler to confirm peak stays under 4GB
  - Ask the user if questions arise or if further testing is needed
  - Document any edge cases discovered during testing
  - _Requirements: All requirements (1.1-1.4, 2.1-2.4, 3.1-3.8)_
