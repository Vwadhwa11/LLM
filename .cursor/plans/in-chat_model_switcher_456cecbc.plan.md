---
name: In-Chat Model Switcher
overview: Add a model-picker chip to the chat input bar (like Cursor) so users can switch models and trigger Load from inside the chat without going back to the setup card.
todos:
  - id: chatscreen-props
    content: Add selectedModel, availableModels, isModelOnDevice, onSelectModel, onLoadModel props to ChatScreen
    status: completed
  - id: model-chip
    content: Add model chip row above the text input in ChatScreen; show spinner when LoadingModel
    status: completed
  - id: bottom-sheet
    content: Add ModalBottomSheet with model list inside ChatScreen; each row shows name + status badge; tap triggers selectModel+loadModel
    status: completed
  - id: chatapp-wire
    content: Wire new props from ChatApp.kt to ChatScreen
    status: completed
isProject: false
---

# In-Chat Model Switcher

## What changes

```
ChatScreen input bar (bottom of chat)
  ┌────────────────────────────────────────────┐
  │ [Qwen2.5 1.5B ▾]                           │   ← new model chip
  │ ┌──────────────────────────────┐  [Send]   │
  │ │ Ask a question…              │           │
  │ └──────────────────────────────┘           │
  └────────────────────────────────────────────┘
```

Tapping the chip opens a `ModalBottomSheet`:

```
  ┌────────────────────────────────────────────┐
  │  Switch model                              │
  │  ● Qwen2.5 1.5B Instruct  [loaded]         │  ← selected
  │  ○ Gemma 3 1B IT           [on device]     │
  │  ○ Gemma 3 270M IT         [on device]     │
  │  ○ Gemma 4 E2B IT          [not downloaded]│
  └────────────────────────────────────────────┘
```

- Tapping an **on-device** model calls `selectModel()` + `loadModel()`.
- Tapping **not downloaded** closes the sheet and navigates back to `ModelSetupCard` by calling `selectModel()` (which sets it as selected so the setup card shows the right model).
- The chip also shows a loading spinner when `modelState == LoadingModel`.

## Files to change

- [`ChatApp.kt`](app/src/main/java/com/magic/useLLm/ChatApp.kt) — pass `selectedModel`, `availableModels`, `isModelOnDevice`, `modelState`, `onSelectModel`, `onLoadModel` down to `ChatScreen`.
- [`ChatScreen.kt`](app/src/main/java/com/magic/useLLm/ui/ChatScreen.kt) — add model chip row above input, `ModalBottomSheet` with model list. No new file needed.

## Key existing functions (no signature changes needed)

- `viewModel::selectModel(model)` — switches model, unloads current.
- `viewModel::loadModel()` — loads the currently selected model.
- `viewModel::primaryAction()` — used by setup card; we call `loadModel()` directly instead.

## What stays the same

- `ModelSetupCard` is still shown when `!chatActive` (handles download flow).
- The `chatActive` condition in `ChatApp.kt` is unchanged; the chip is additive.
