# Recipe card interactions — 2026-11-04

This replaces the image-tap information preview introduced on 2026-11-03.

## Behaviour

- Tapping a recipe image opens a full-screen image viewer. The complete image is initially fitted to the available space without cropping.
- Pinch to zoom, drag a zoomed image, or use the accessible zoom buttons. Zoom is limited to 1–5 times the fitted size; Fit restores the initial size and position. Double-tap toggles between fitted size and 2× zoom.
- Image panning is bounded by the fitted image dimensions, including portrait and landscape images. Close and system Back dismiss the viewer without navigating to a recipe or requesting its details.
- Tapping a card's title, information or surrounding area opens the existing information preview. View recipe explicitly confirms navigation to the full recipe. Closing or backing out keeps the user in the list.
- Browse, Ingredients and Saved use the same interactions. Browse and Saved hearts act independently; previews retain the existing snapshot and loading/error/retry behaviour.
- Both dialogs are transient and close on Activity recreation. Reopening an image starts at fitted size.

## Implementation

`ExpandableRecipeImage` supplies an independent image action and uses native Compose dialogs and gestures. `RecipeImage` retains its existing loader, cache and fallback, with a fitted rendering mode for the viewer. `recipePreviewAction` routes card actions through `RecipePreviewHost`; the existing information card and explicit detail callback are reused. No new dependency or database migration is required.

The navigation test helper now follows the information preview and confirmation. `RecipePreviewUiTest` exercises physical taps, pinch/drag/double-tap gestures, zoom limits and controls, image fitting, missing images, independent favorite actions, loading/retry, saved snapshot fidelity and Activity recreation. Non-square local image fixtures have four coloured corners to detect cropping and a gradient to detect panning without network image dependencies.

## Verification

| Check | Result |
| --- | --- |
| `assembleDebug` / `assembleDebugAndroidTest` | Passed |
| `lintDebug` | Passed: 0 errors, 6 existing warnings, 2 hints |
| Phone, 1080×1920 / density 420 | 17 tests passed: 6 image/preview, 5 favorites, 6 ingredients recommendation |
| Phone, font scale 2.0 | 2 image/preview tests passed, including touch scrolling and fixed controls |
| Tablet landscape, 2560×1600 / density 320 | 2 image/preview tests passed |

Verified wide and tall images without cropping, zoom in/out by gesture and controls, panning, limits, Fit, double-tap, close/system Back, reopening at the initial scale, and explicit preview confirmation. Reviewed final phone, large-text and tablet screenshots. The image fixtures load locally; these checks do not require remote image availability. Existing JVM tests were not rerun for this UI-only change.

Tests used a separate read-only API 36 emulator on port 5582, which was stopped after verification. An initial System UI ANR overlay intercepted system Back and obscured screenshots. The system dialog was dismissed and all 17 phone tests were rerun successfully; affected screenshots were replaced. This was an emulator issue and did not require changing application back handling. Back tests now use the system accessibility Back action and wait for the dialog to close.

Final logs (`phone-tests.txt`, `font2-tests.txt`, `tablet-tests.txt`, `build-lint.txt`) and screenshots are under `app/app/build/reports/recipe-interactions-20261104/`, excluded from version control.

Implemented with Codex assistance at the user's request. This does not assign individual student credit or claim physical-device testing.

## Quick favorites update — 2026-11-04

Browse recipe cards now replace the trailing arrow with the existing favorite toggle: an outlined heart is not saved, a filled heart is saved. The startup recommendation has the same toggle beside its close button. Both share the Activity-owned favorites state with Saved, recipe details and cooking completion. Tapping a heart does not open an image, preview or detail page.

Saving a summary loads a complete original snapshot and source metadata before writing. Loading and writing share the per-recipe busy guard; duplicate taps are ignored, failures preserve the previous state and offer Retry. A missing preference-assessment detail can be fetched again for a manual save; valid assessed snapshots and complete displayed recommendations retain their own version. Removing a favorite needs no catalogue request, and Undo restores the original timestamp and content. The recommendation dialog hosts its own visible save/undo/retry messages while the background page's snackbar host is suppressed. Storage format and dependencies are unchanged.

Additional verification:

- `assembleDebug`, `assembleDebugAndroidTest` and `lintDebug` passed; lint still reports 0 errors, 6 existing warnings and 2 hints.
- 30 JVM tests passed: FavoritesTest (8), StartupRecommendationTest (10), PreferenceFilteringStateTest (12), including duplicate taps during loading, retry, wrong-ID rejection, snapshot fidelity and recovery from a previously missing assessed detail.
- Phone UI regression: 20 tests passed across FavoritesUiTest, StartupRecommendationUiTest and RecipePreviewUiTest. The runner reports 21 tests including the process-probe test skipped because its explicit phase argument was not supplied; process restart was not revalidated in this update.
- The three new quick-favorite UI scenarios also passed at font scale 2.0 and on a 2560×1600 landscape tablet. Verified saved state across Activity recreation, independent heart taps, synchronization between Browse/Saved/details, removal/Undo, complete snapshot loading and retry within the recommendation dialog. Phone, large-text and tablet screenshots were inspected.
- The final snapshot-loading adjustment was covered by the 30-test JVM run and the tablet UI run; the earlier phone and large-text runs covered the same UI without that missing-assessment fallback.

Logs and screenshots are in `app/app/build/reports/quick-favorites-20261104/` (ignored build output). Verification used the separate read-only emulator on port 5582, stopped afterward.
