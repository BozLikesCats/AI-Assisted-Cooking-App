# AI-Assisted Cooking — Android app

Account cooking AI supports photo questions: capture a frame, type or dictate the question, then press Send.
The current step's two most recent submitted photos are included automatically. The attachment can be
removed or replaced; requests keep the original photos on retry. Photos stay in the current cooking
session's memory and are cleared on completion, restart, sign-out or process death. The server must support
`cooking-session-v4-vision-v1`; an old server fails explicitly rather than silently discarding images.
See the [photo protocol and verification guide](../contracts/ai/cooking-vision-v1.md).

Open **`Group_26/app`** in Android Studio. This is the Gradle project root; its `app/` child is the application module.

## Build and run

1. Install **JDK 17** and Android SDK platform 36. Gradle uses the checked-in JVM criteria in `gradle/gradle-daemon-jvm.properties` to select Java 17 in both Android Studio and command-line builds. The minimum device API is 26.
2. Let Android Studio create ignored `local.properties` with your SDK path.
3. Sync Gradle and run the **app** configuration on an emulator or device.

From this directory:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

On macOS/Linux use `sh ./gradlew`. Add `--offline` when Gradle dependencies are already cached. Dependencies are pinned in `gradle/libs.versions.toml`. The APK is at `app/build/outputs/apk/debug/app-debug.apk`; reports are under `app/build/reports/`. Build outputs, IDE settings and machine-specific paths are ignored. See [dependency and licence notes](THIRD_PARTY.md).

Room runtime, KTX, compiler, Gradle plugin and test support share the single `room` version in the version catalogue. Add dependencies through those existing aliases so their versions stay aligned.

Kotlin compiles in the Gradle process with incremental compilation disabled in `gradle.properties`. This avoids the recurring Kotlin 2.1.20 `lookups.tab` corruption and daemon failures that produced unresolved references to existing project declarations. Changes to Kotlin sources require a full Kotlin compilation, so editing builds take longer. These settings apply to normal Android Studio builds as well as the wrapper.

If Android Studio's Run button is disabled, open `Group_26/app`, choose JDK 17 under **Settings → Build, Execution, Deployment → Build Tools → Gradle**, then **File → Sync Project with Gradle Files**. Select the **app** configuration and a device.

If Gradle builds successfully but the editor cannot resolve classes already defined in the same module, sync first, then use **Find Action → Repair IDE → Rescan Project Indexes**. Continue with **Reopen Project** to verify the result, then finish recovery with **Everything Works Now**. The 2026-11-18 incident was caused by 14 unindexed main-source files and one unindexed Android-test file: rescanning removed 31 false errors in `PreparationChecklistContract.kt`, leaving four unused-item warnings. Reopening retained the fix, Project Errors reported no errors, and the debug build passed. JDK/SDK paths were valid and did not need changing. See [JetBrains' project cache recovery instructions](https://www.jetbrains.com/help/idea/repair-ide.html).

Persistence was checked with a full Android Studio restart on 2026-11-18, without running cache repair again. The IDE loaded the saved project model, its native file watcher was operational, and the original source file plus another source file and a JVM test file resolved correctly; Project Errors remained empty. This verifies the repaired state survives project reopening and IDE restart, but does not guarantee against future IDE/cache defects. Open `Group_26/app` as the Android project and let initial indexing finish before evaluating editor errors.

## Current behaviour

Use **App language** on the signed-out screen or in Settings to select English or Simplified Chinese. The selection is device-wide for this app and survives sign-out and restart. The bundled catalogue can be viewed and searched in either language, including when offline. User-authored text is displayed as entered. Use **View original** to check recipe wording, quantities or temperatures against the source. Catalogue translations were generated offline and spot-checked. Steps with automatically detected discrepancies show a source-check notice.

The bilingual account AI version requires the compatible account backend described below. Responses carry both display languages in the same request. Switching languages renders the stored response again. Microphone recognition uses Mandarin Chinese (`zh-CN`) in the Chinese app and English (`en-US`) in the English app, and discards results from a previous language round. Empty or wrong-language recognition candidates are skipped. Speech recognition failures and AI error replies remain visible in the ingredient conversation during playback and subsequent messages.

Recording requests a three-second silence window so brief pauses between ingredients or sentences do not finish a question. On Android 13 and later, supporting engines return finalized segments within one recording session; the app joins them and submits once when the session ends or the user selects Finish recording. Cancel discards all collected segments. Engines without segmented support retain their normal final-result path and may ignore the requested silence window. A recording still has the existing 45-second limit. `SegmentedRecognitionTest` exercises framework/Binder callbacks through services packaged only in the test APK, without microphone or network input; real-device acoustic accuracy remains a separate check.

`NativeMicrophoneSmokeTest` is an opt-in check of the installed recognizer and actual microphone startup: select that class and pass `-Pandroid.testInstrumentationRunnerArguments.realMicrophone=true`. It records briefly without saving audio and is skipped in ordinary offline runs.

- Production entry requires an email account. Registration verifies an email code; login, password reset, logout and switching accounts are available. A previously logged-in device can work offline until its session expires. The [account backend](../backend/README.md) must be deployed/configured before real registration and login work; local synthetic tests do not establish live availability.
- Settings → Account & sync shows the current email, pending operations, last successful sync and retry controls. Preferences, original favorite snapshots and Shopping are isolated by account and synchronized. Offline writes stay queued under their original owner after logout; the last new operation received by the server wins per record. Old local data is imported only after explicit confirmation and an initial account sync, once for one account.
- Sign out / switch account is one action that returns to the login page. Foreground synchronization still runs every 30 seconds; concurrent requests are coalesced, and background jobs with no pending writes or revocations make no HTTP requests.
- Browse and Ingredients use the bundled TheMealDB catalogue: 793 recipes captured on 2026-10-30. Searches work locally; images and optional AI features use their configured services. Recheck catalogue reevaluates the saved snapshot. [Collection and update instructions](../docs/technical-decisions.md#recipe-catalogue-and-matching) describe how to replace it.
- Initial entry can offer one local startup suggestion selected randomly using time and category/tags. Users can open or dismiss it. This selection does not apply saved preferences or AI; exact time rules are in [Technical Decisions](../docs/technical-decisions.md#startup-recipe-selection).
- Saved preferences filter time, cuisine, flavour, diet and estimated difficulty. Missing nutrition or ambiguous ingredients are not treated as compliant. Estimated time and difficulty remain labelled. The light yellow theme leaves the four difficulty badge colours distinct.
- Ingredients combines entered food with saved preferences, reports available and missing ingredients, and supports reshuffling results. Matching is by ingredient name, not quantity.
- Signed-in users can choose **Find with AI or voice** in Ingredients. Type a description in English or use English voice input, review the extracted ingredients and optional time limit or cuisine, then select **Confirm and find recipes**. The local catalogue applies these conditions together with saved preferences. Results with an estimated time range that crosses the limit appear under **Missing information**. Manual ingredient entry and search remain available when the model service is unavailable.
- Preferences load from Room before searches start. Failed reads and writes offer retry; failed saves retain the draft. Leaving with unsaved changes offers save, discard or continued editing.
- Recipe images open a fitted, zoomable viewer. The remaining card area opens an information preview; View recipe opens details. Original recipe text and provenance remain accessible through Recipe source.
- Favorites are connected to recipe details, Browse cards, startup recommendations, Saved and cooking completion. They store original recipe snapshots, support removal/undo, and remain visible when preferences change.
- The main flow is **Recipe details → Preparation checklist → Cooking**. Choose **Continue to preparation** to use the original steps, or organize steps with AI in Recipe details and use that draft directly in preparation. Original sources are retained; use **Create my version** to edit recipe steps. Invalid or missing steps stay on Recipe details and offer the personal recipe editor.
- Signed-in users can select **Organize steps with AI** for original catalogue recipes. The draft puts relevant ingredient amounts in the instructions and labels optional techniques and cues as **AI tip**. Tap **View original** to check the source for a step. **Use organized draft** carries the steps, tips and prefilled timers into preparation and cooking. For a time range, the timer uses the lower bound as a check-in. Users confirm when to start each timer.
- Preparation lists the reviewed ingredients immediately. Optional AI suggests preparation tasks and equipment; users can edit, add, delete and check tasks. Starting with unfinished items requires confirmation. Entering preparation does not replace an existing cooking session or cancel its timer.
- Preparation can add selected missing ingredients to Shopping. Shopping also supports recipe ingredients and manual entries, editing, purchased state and deletion. Room retains the list; repeated recipe entries are deduplicated while original amounts and source identities are preserved.
- Cooking provides manual step controls, timers and localized voice commands. Ordinary changes to the current step take effect immediately. Actions that would cancel a running or paused timer, and actions that finish or end the session, require confirmation for buttons, voice commands and validated AI actions. Starting a recipe timer from the timer button also requires confirmation of its starting condition.
- Signed-in users send cooking questions and preparation requests through the account service. Prep shows ingredients immediately and sends a request when the user taps **Generate suggestions**. The server manages the model key and shared limits. Manual prep and cooking remain available when AI is unavailable. See [account AI and offline smoke steps](../backend/README.md#account-ai).
- Settings → Developer tools → Prototype states provides isolated demonstrations using fixed dependencies.

Room database v4 adds account records, a durable outbox, sync cursors and a legacy-import claim, including migrations from v1/v2/v3. Original tables are retained for explicit import. Cooking sessions, preparation drafts and temporary API credentials are held in memory; they are cleared on account changes and are not synchronized. Activity recreation is not proof of process-death recovery. Login tokens are encrypted with Android Keystore, and Android backup remains disabled.

The reviewed recipe facts cover 20 recipes, including 17 verified total times and eight complete per-serving nutrition records. Facts apply only when source content fingerprints match. [Catalogue and matching boundaries](../docs/technical-decisions.md#recipe-catalogue-and-matching) explain unavailable fields and estimates.

Cooking keeps up to 20 visible messages across step changes, including recognized voice commands and recognition failures. Restarting a recipe starts a new conversation. Model context is managed separately by the cooking session memory. Visual AI, background reminders and process-death recovery remain future work; see the [agreed plan](../docs/technical-decisions.md#9-future-improvements).

## Retained regression suite

The 2026-11-05 cleanup retained **15 of 76 automated test files (19.7%)**: 11 JVM files and four device files. The representative account tests selected for the 2026-11-17 upload add two device files and one backend test file; existing preference and migration tests are updated. Additional UI and ViewModel-lifecycle tests were verified locally but are not included in this selection. Required runners, fixtures and shared actions are not counted as test files.

| Test file | Main coverage |
| --- | --- |
| DirectModelAiClientTest | Configuration, strict responses, transport errors and no automatic replay |
| DirectCookingIntegrationTest | Cooking state through the real client, cancellation and stale answers |
| PreparationDirectIntegrationTest | Checklist requests, validation, limits and one explicit reissue |
| PreparationChecklistTest | Frozen review input, edits, late replies and cooking handoff |
| CookingTimerTest | Confirmation, elapsed time, replacement and timer lifecycle |
| CatalogRecipeDataSourceTest | Full production snapshot and preference evaluation |
| IngredientsRecommendationStateTest | Ingredient queries, preference changes, cancellation and retries |
| PreferencesPersistenceTest | Load/save failures, committed values and duplicate writes |
| FavoritesTest | Snapshot preservation, concurrent actions and error recovery |
| ShoppingListTest | Grouping, amounts, edits, deduplication and write failures |
| RecipeInstructionsTest | Original instructions and step parsing |
| PrototypeUiTest | Navigation, recipe review, preferences and cooking workflows |
| CookingVoiceUiTest | Direct voice commands, manual confirmation, stale callbacks, permission and playback failures |
| RoomLocalStorageTest | Real database preferences/favorites, reopen and corruption handling |
| ShoppingStorageTest | v1/v2 migrations, transactions and persistent Shopping data |
| AccountStorageTest | v1/v2/v3 migrations, isolation, import, durable outbox and encrypted sessions |
| AccountRuntimeTest | Two-device synchronization, offline account switches, response-loss retries, concurrent refreshes, writes arriving during pulls, revoked sessions and malformed remote data |

The JVM suite uses local data and synthetic HTTP responses. Removed exploratory live-service tests and retired gateway tests are no longer part of the suite.

With an idle test emulator running:

```powershell
$runId = "offline-" + [guid]::NewGuid().ToString("N")
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.runId=$runId"
```

`IsolatedTestRunner` installs fixed dependencies before Activity startup. Use `-Pandroid.testInstrumentationRunnerArguments.class=package.Test#method` to select a test. Device substitutes do not establish real microphone, TTS, camera or supplier availability.

Optional screenshot checks use `tools/verify_ui.py`; supply `--adb`, `--device`, `--output` and a unique `--run-id`. Outputs belong under `app/build/reports/ui`. The helper restores display and keyboard settings. `tools/check_process_restore.py` and `tools/check_preference_restore.py` predate the production login gate; their old navigation assumptions need updating before using them for account acceptance. These manual diagnostic tools are separate from the automated suite.
