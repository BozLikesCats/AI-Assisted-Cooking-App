# Recipe image preview — 2026-11-03

The interaction described below is historical. The [2026-11-04 update](recipe-interactions-2026-11-04.md) changes image taps to a zoomable image viewer and card text taps to the information preview.

Browse, Ingredients and Saved open a preview when the user taps a recipe image. The rest of the card opens details. Mouse movement alone does not open a preview.

## Implementation

- `PreviewRecipeImage` provides a separate accessible button on the image. Its click is consumed independently of the surrounding card.
- `RecipePreviewHost` uses a native Compose dialog. Close, system Back and tapping outside dismiss it; **View recipe** opens the existing detail route. The close and detail controls stay outside the scrolling content.
- The dialog reuses `RecipeInformationCard` for cooking time, cuisine, flavor, difficulty, main ingredients and nutrition. It adapts to the available screen size and supports touch scrolling with large text.
- Browse resolves complete assessed/cached recipes. Ingredients uses its assessed snapshot; Saved uses the saved original without a catalogue lookup. Previewing does not change detail, review or cooking state.
- Closing cancels the load. A late result cannot replace a newly opened preview. A failed load offers **Try again** and the existing detail route.
- Activity recreation closes the transient preview and preserves the underlying list/data. No dependencies, database schemas or preference settings changed.
- Navigation tests explicitly activate the card's detail action rather than tapping its centre, which can now be an image. `RecipePreviewUiTest` separately checks real touch taps on images and title text.

## Verification

| Check | Result |
| --- | --- |
| Debug app and instrumentation APK builds | Passed |
| `lintDebug` | Passed: 0 errors, 6 existing warnings, 2 hints |
| Phone, 1080×1920 / density 420 | 15 tests passed: 4 preview, 5 favorites, 6 ingredients recommendation |
| Phone, font scale 2.0 | Image preview, touch scrolling, close, Back and detail navigation passed |
| Tablet, 2560×1600 / density 320 | Image preview, close, Back and detail navigation passed |

Coverage includes no hover activation, accessible image buttons, no accidental detail navigation when tapping images, full preview facts, close/reopen for another recipe, cancellation and retry, saved/ingredients snapshot fidelity, Activity recreation and existing favorite actions. Phone, tablet and large-text screenshots were visually checked.

These checks used isolated fixtures on a separate read-only emulator on port 5582. The user's existing emulator was not modified. Logs and screenshots are in `app/app/build/reports/recipe-preview-click-20261103/`. Only the suites listed above were rerun for this interaction change.

Implemented with Codex assistance at the user's request; this does not assign individual student credit or claim physical-device testing.
