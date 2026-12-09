# Technical Decisions


## Team Information

Group Number: 26

Project Name: AI-Assisted Cooking

Beta source baseline: [09bd6d4](https://github.com/COMP3011J-Android-2026/Group_26/commit/09bd6d4), dated 7 December 2026. The Android build configuration identifies this source as `0.2.5-internal`, version code `7`.


---

# 1. Application Architecture


Architecture Used:

Single-activity Kotlin/Compose application using Navigation Compose, screen ViewModels, immutable UI state, explicit events and lifecycle-aware StateFlow collection. Signed-in sessions use the account AI client with a packaged recipe data source, Room repositories and native voice/camera controllers. Fixed dependencies support isolated demonstrations and tests.

Reason for Selection:

Recipe discovery, local storage, model calls and device operations have different failure and lifecycle behaviour. Explicit boundaries let the team test them without requiring every screen to use a live provider. Cooking state and timer transitions remain under application control rather than being changed directly by a Compose screen or AI answer.


---

# 2. Programming Language and Development Environment


## Programming Language

Selection: Kotlin.

Reason:

Kotlin is used throughout the Android application, including the UI, state handling and asynchronous operations.


## Development Tools

Tools Used: Android Studio, Gradle, JDK 17, Android emulator, JVM tests and device tests.

Reason:

Android Studio and Gradle support development and builds; the emulator and test tools help check UI flows, dependencies and app behaviour.


---

# 3. Data Storage Decisions


## Storage Technology

Technology Used:

Room over SQLite, schema version 5, holds account-owned persistent data and offline synchronization state. TheMealDB data ships in a packaged catalogue. Active cooking state, conversation history and draft edits live in process memory.

Reason for Selection:

Preferences, favorite snapshots and Shopping must survive normal app relaunches. A local recipe snapshot makes normal search predictable without a network, but requires deliberate updates. The current cooking session stays in memory; restoring it after process death remains future work. Temporary API credentials are not saved persistently.


## Data Stored

- Room stores committed preferences, favourite snapshots, Shopping groups and entries, personal recipes, weekly meal slots, and recommendation history, saved search conditions and feedback.
- Room migrations 1→2 and 2→3 added difficulty selections and Shopping tables. Migration 3→4 added owner-scoped records, an outbox, sync cursors and a one-account legacy-import claim. Migration 4→5 extended the outbox for record-specific conflicts. Legacy tables are retained for explicit import.
- The packaged recipe catalogue contains 793 TheMealDB records captured on 2026-10-30; image binaries are not bundled.
- The account service implements email registration, login, password reset and sync. Android encrypts saved session credentials using Keystore and clears account-scoped runtime state on logout or account switch. Android backup is disabled.

## Accounts and synchronization

Production entry requires an account, while a restored, unexpired login permits offline work. The existing repository interfaces are reused with an immutable owner per instance. SQLite transactions combine queued writes with the owner's current view. The server resolves conflicts by receipt order per record, deduplicates retried operation IDs and retains deletion markers. WorkManager schedules network-constrained delivery, with foreground refreshes for other-device changes. Account-scoped ViewModel stores preserve rotation behaviour while clearing timers, drafts and voice resources on logout/switch.

Legacy data is imported after an initial sync and explicit user confirmation. One account claims the old data, and existing cloud records and deletion markers take precedence. The separate FastAPI/SQLite account service was initially deployed on 18 November. The project recorded HTTPS and receipt of a real registration-code email. Full app authentication flows and live two-device sync need separate end-to-end acceptance evidence. [Backend contracts and verification](../backend/README.md).

Personal recipes preserve their original snapshot and have independent IDs. A personal-recipe conflict can block the affected outbox record while keeping the user's edits visible and letting unrelated operations continue. Meal plans store recipe snapshots by date and meal, and the weekly grocery view aggregates the scheduled ingredients. Cooking uses an independent snapshot of the reviewed recipe.


## Recipe Catalogue and Matching

Normal Browse and Ingredients searches use the packaged 793-recipe snapshot dated 2026-10-30. Recipe names, ingredients, original instructions and source/image URLs are retained; remote image binaries are not bundled. Ingredient matching compares names, not available quantities. Missing nutrition and ambiguous dietary attributes remain unverified. The catalogue records the provenance of cooking time and flavour values and stores calculated difficulty levels.

`VerifiedRecipeData` contains reviewed facts for 20 recipes, including 17 total times and eight complete per-serving nutrition records. These facts apply only when the stored fingerprint matches the current source recipe. A changed fingerprint invalidates the reviewed facts; estimates do not replace missing measured nutrition.

To refresh the catalogue, run the following from `Group_26/app`, using a new empty output directory for each collection:

```powershell
.\tools\fetch_recipe_catalog.ps1 -OutputDirectory .\build\catalog-refresh
node .\tools\package_recipe_catalog.cjs .\build\catalog-refresh
```

The first command downloads recipe metadata and cross-checks category IDs. The second updates the bundled catalogue and the cuisine options in `PreferenceOptions.kt`. Review both diffs, the retrieval date, record counts, provenance and fingerprint-dependent facts, then rerun the retained JVM suite and debug build before committing an update. These commands were inspected for this documentation review; no catalogue refresh was run.

After changing the catalogue or its enrichment rules, run the catalogue support test and copy its generated output into the app resources. The test writes the replacement before checking the bundled copy. Run it again after copying to verify every recipe against the current rules.

```powershell
.\gradlew.bat :app:testDebugUnitTest --tests '*CatalogRecipeDataSourceTest.preparedSupportMatchesCurrentCatalogAndRules'
Copy-Item .\app\build\reports\catalog-enrichment-20261030\catalog-support.json .\app\src\main\resources\themealdb\catalog-support.json
```


## Startup Recipe Selection

The app captures the device's local time when the account-scoped startup ViewModel is created. It first filters using saved time, flavour, dietary, cuisine and difficulty choices. It reuses the Browse evidence checks and excludes unverified matches. Within that pool, the following rules determine the time-of-day preference:

| Local time | Candidate recipes |
|---|---|
| 06:00-09:59 | Category or tag `Breakfast`. |
| 00:00-05:59, 15:00-16:59, 21:00-23:59 | Category `Dessert`, or tag `Dessert`/the catalogue's historical spelling `Desert`. |
| All other hours | Recipes that do not match the Breakfast rule. |

The app excludes favourites and recipes marked less recommended from the startup pool. It deduplicates the remaining candidates and selects randomly within the eligible time category, falling back to other preference matches when needed. An empty pool lets the user adjust preferences or skip. The UI explains the selected recipe. Ingredient search also uses browsing and cooking history to rank results and show recommendation reasons.

The user can open the suggested recipe or dismiss it; neither action automatically starts cooking. Repeated resumes and Activity recreation reuse the result. Saved preference changes can refresh a still-unconsumed suggestion; dismissal or navigating to preferences consumes this startup attempt. The recommendation remains rule-based and does not call AI. Other stored legacy query fields remain outside the current preference-page filtering, as in Browse.

The [26 November verification](personalized-recommendations-verification-2026-11-26.md) records targeted JVM, backend and API 36 emulator cases for an earlier Beta checkpoint. [Temporary flavour verification](temporary-flavors-verification-2026-11-26.md) records the separation of per-search choices from saved preferences.



---

# 4. External APIs and Services


| API / Service | Purpose | Link |
|---|---|---|
| TheMealDB | Source of the dated recipe catalogue, original instructions, ingredients, source/image URLs and optional recipe adapters. Normal production search uses the packaged snapshot. | https://www.themealdb.com/api.php |
| FastAPI account service | Email authentication, owner-scoped sync and access to optional AI routes. | [Backend guide](../backend/README.md) |
| Alibaba Cloud Model Studio Chat Completions | Upstream provider for account AI cooking, discovery, recipe organisation and preparation requests. | [Account AI](../backend/README.md#account-ai) |
| Android speech recognition and text-to-speech | Native voice input and spoken output, with text/button alternatives. | Android platform APIs. |


## Justification

TheMealDB supplies the recipe data used for discovery and review. Ordinary searches use a local snapshot, while remote images and catalogue updates depend on the source. Optional AI runs through the account service. Text input, manual search, preparation and cooking controls remain available when voice or AI is unavailable.


## Model Configuration and Request Boundaries

The server supplies the Beijing endpoint and model credentials for signed-in users. The direct Model Studio client and its in-memory temporary settings remain available to isolated tests.

On the signed-in path, cooking questions, preparation and equipment suggestions, ingredient and Cookie search interpretation, and original recipe-step organisation use account authentication, quota checks and server-side Model Studio calls. Step organisation validates ordered quotes against the original and requires explicit draft adoption. Inconsistent timer metadata can be discarded while retaining verified steps. Preparation uses the adopted snapshot and validates suggestions against the recipe and preparation scope. Cookie collects conditions over several turns, and the app applies them to the local catalogue.

Request deadlines and response sizes are bounded, with a longer allowance for recipe organisation. The model transport rejects redirects and has no automatic retry for provider failures. The user can explicitly retry an eligible failure once while its captured context remains valid. A cancelled request may already have reached the upstream service. Cooking questions send a bounded selection of recent messages, earlier user statements, notes and action records from the current session. New memory quotes are checked against the user's original wording. Restarting starts a fresh session.

See the [account AI routes](../backend/README.md#account-ai), [session memory](../app/app/src/main/java/com/group26/aicooking/domain/model/CookingSessionMemory.kt) and [preparation contract](../app/app/src/main/java/com/group26/aicooking/ai/PreparationChecklistContract.kt) for implementation details. Recorded mock-provider checks, scoped live checks and acoustic acceptance cover different parts of the workflow.



---

# 5. Libraries and Open Source Components


| Library / Resource | Purpose | Link | License |
|---|---|---|---|
| Jetpack Compose, Material 3, AndroidX Navigation/ViewModel | UI, navigation and screen state. | — | To confirm. |
| Room, Coroutines/Flow | Persistent data and asynchronous observable operations. | — | To confirm. |
| Retrofit, OkHttp, kotlinx.serialization | Recipe adapters and structured model requests/responses. | — | To confirm. |
| Coil, CameraX | Remote recipe images and camera capture. | — | To confirm. |
| WorkManager, sherpa-onnx | Network-constrained sync and local wake-word detection. | [Dependency notes](../app/THIRD_PARTY.md) | See dependency notes. |
| Food-Recipes-App, SpeechAndText, openai-kotlin | Open-source projects studied during development; no code or assets copied. | https://github.com/samehesmael277/Food-Recipes-App ; https://github.com/ndenicolais/SpeechAndText ; https://github.com/aallam/openai-kotlin | To confirm. |


## Modifications Made

We studied the three GitHub projects as references and built our own recipe, voice and model flows using the libraries and services listed above. We did not modify or incorporate code or assets from those three repositories.


## Reference Baseline and Team Additions

Our original `Project_Overview.pdf` records the candidate recipe app on p. 1, the existing-feature/proposed-improvement comparison on p. 2 and the speech/client references on p. 3. `Outline.pptx` slide 6 presents the same candidates; slides 5 and 7-11 describe planned interactions. The candidate's existing capabilities and the actual reference/code-reuse boundaries are summarised in [Open Source Reference Capabilities](project-outline.md#open-source-reference-capabilities). Food-Recipes-App and SpeechAndText are applications; openai-kotlin is a client library.

The comparison below separates the established reference capability from our independent implementation and additional behaviour. An addition means an extension of our project's described baseline, not a modification to the reference repository or a claim of worldwide novelty.

| Reference or planning baseline | What Group 26 implemented through Beta | Code evidence |
|---|---|---|
| Food-Recipes-App provides recipe browsing, instructions, categories and offline favourites. | **Shared foundation, independently implemented:** Browse/details and favourites are existing concepts, not claimed as new inventions. Our implementation packages 793 recipes for local discovery, retains original/source information, and stores original favourite snapshots, saved preferences and Shopping data in Room. Images still use their remote service. | [CatalogRecipeDataSource](../app/app/src/main/java/com/group26/aicooking/data/remote/themealdb/CatalogRecipeDataSource.kt), [AppDatabase](../app/app/src/main/java/com/group26/aicooking/data/local/AppDatabase.kt), [ShoppingStorage](../app/app/src/main/java/com/group26/aicooking/data/local/ShoppingStorage.kt). |
| The overview's functional requirements 1, 2 and 4 propose improving discovery and filters. | **Discovery improvements:** Combine saved preferences with available and missing ingredients. Cookie gathers natural-language conditions, while local code matches recipe names and evidence, applies restrictions and ranks eligible candidates. Startup recommendations use local signals. Ingredient matching uses names, and the UI exposes the recorded recipe amounts separately. | [IngredientsViewModel](../app/app/src/main/java/com/group26/aicooking/ui/whatcanicook/IngredientsViewModel.kt), [StartupRecommendationViewModel](../app/app/src/main/java/com/group26/aicooking/ui/startup/StartupRecommendationViewModel.kt). |
| The candidate supplies recipe instructions; the outline proposes connecting instructions to cooking assistance. | **Review and preparation workflow:** Preserve the original instructions, parse/edit working steps and freeze the reviewed snapshot before cooking. Add an ingredient checklist, editable preparation/equipment tasks and optional AI task suggestions. Selected missing ingredients can be added to Shopping. These are our connected review/preparation interactions. | [RecipeReviewViewModel](../app/app/src/main/java/com/group26/aicooking/ui/review/RecipeReviewViewModel.kt), [PreparationChecklistViewModel](../app/app/src/main/java/com/group26/aicooking/ui/preparation/PreparationChecklistViewModel.kt), [ShoppingListViewModel](../app/app/src/main/java/com/group26/aicooking/ui/shopping/ShoppingListViewModel.kt). |
| SpeechAndText demonstrates generic speech-to-text and text-to-speech. Functional requirement 3 proposes contextual voice assistance. | **Cooking-specific speech integration:** Native recognition and TTS serve English and Chinese cooking questions and local commands. Hey Cookie hands off to speech input from the foreground cooking screen. Context and lifecycle checks reject obsolete callbacks. Text and buttons remain available. | [VoiceController](../app/app/src/main/java/com/group26/aicooking/voice/VoiceController.kt), [CookingVoiceControls](../app/app/src/main/java/com/group26/aicooking/voice/CookingVoiceControls.kt), [Wake-word setup](../app/WAKE_WORD_SETUP.md). |
| openai-kotlin is a general Kotlin API client reference. The outline proposes recipe/step-aware AI guidance. | **Independent contextual model integration:** The app uses authenticated AI with bounded requests, an editable source-linked recipe draft, a reviewed preparation snapshot and cross-step context for one cooking session. The app validates action proposals and owns execution. | [Account AI routes](../backend/README.md#account-ai), [AiTask](../app/app/src/main/java/com/group26/aicooking/ai/AiTask.kt), [CookingSessionMemory](../app/app/src/main/java/com/group26/aicooking/domain/model/CookingSessionMemory.kt). |
| Functional requirement 5 and the outline's example propose recipe-step timers and reminders. | **Timer control and expiry:** One app-owned countdown tracks the active step. Foreground expiry alerts the user without advancing the step. Background delivery uses AlarmManager and a notification when the required settings are available. | [TimerManager](../app/app/src/main/java/com/group26/aicooking/domain/usecase/TimerManager.kt), [AndroidTimerAlarmScheduler](../app/app/src/main/java/com/group26/aicooking/data/local/timer/AndroidTimerAlarmScheduler.kt). |

Beta also adds owner-scoped accounts and sync, personal recipe versions, and weekly meal planning. The in-app camera supports local preview and single-frame capture. Follow-up acceptance and feature work are listed in [Future Improvements](#9-future-improvements).

The production selection is visible in [AppDependencies.production](../app/app/src/main/java/com/group26/aicooking/AppDependencies.kt); fixed demonstrations and synthetic tests are separate from that entry. These code references identify the implemented paths. Real-device and live-provider checks retain the limits in [Debugging and Validation Evidence](#debugging-and-validation-evidence). [Weekly Progress](weekly-progress.md) records this comparison as documentation work.



---

# 6. AI Tools Usage


## Tool Used

Codex.


## Purpose

Requirements analysis, Android/API understanding, implementation assistance, debugging, testing ideas, documentation and asset selection.


## How It Was Used

Codex assisted with scaffolding, UI and state code, integration, tests and explanations. The Alpha record for 5 November shows 116 passing JVM cases, a successful debug build, Lint warnings and a device run with 61 passes, one failure and one skip. The [Beta progress record](weekly-progress.md#beta-checkpoint) identifies later checks and the limits of their evidence.

A separate source audit on 2026-11-13 reran `:app:testDebugUnitTest` and `:app:assembleDebug` offline with JDK 17 and `--rerun-tasks`. All 116 JVM tests passed (zero failures, errors or skips), and the debug APK built successfully. This audit did not rerun Lint or device tests, make live-model calls, or resolve the recorded navigation timeout.


---

# 7. Important Technical Decisions


## Decision 1

Problem:

Normal recipe search would otherwise depend on a live TheMealDB request, while the source data has incomplete metadata and free-text instructions.

Chosen Solution:

Use a dated packaged catalogue for normal search, preserve source instructions/ingredient rows and source links, map valid data to recipe models, and keep estimates distinct from verified facts. Review parsed steps before cooking.

Reason:

Local search is predictable without a network. Keeping original text and a reviewed snapshot lets users check the source and correct automatic parsing. The tradeoff is that upstream changes require an explicit catalogue update; unknown nutrition and ambiguous ingredients cannot be treated as confirmed matches.


---

## Decision 2

Problem:

Model replies and voice callbacks may arrive after a recipe/step changes, and a generated answer must not accidentally advance cooking or start a timer.

Chosen Solution:

The app accepts structured action proposals only after checking their type, parameters and current session and step. UI, voice and AI paths share the app's control rules. Actions that would cancel an active timer, finish cooking or end the session require confirmation. The UI asks the user to confirm the starting condition for a reviewed timer. Context checks reject delayed responses after the session changes.

Reason:

The app owns the current step and timer state. A proposed action can only reach the same validated control path as a local interaction. One in-memory countdown serves the active session. When it moves into the background, Android can schedule expiry delivery separately through an alarm receiver and notification channel.

## Decision 3

**Problem.** Offline edits, delayed acknowledgements and account switches can apply changes to the wrong view or replay work.

**Chosen solution.** Store records and a durable outbox under the stable account owner. Apply acknowledgements and cursor updates in transactions. Schedule retryable sync through network-constrained WorkManager jobs.

**Reason.** Committed local changes remain available while offline. Queued work retains its owner, and conflicts can be shown without blocking synchronization of unrelated records.


---

# 8. Security and Privacy Considerations


- Saved records and pending operations are owner-scoped. Tokens use Android Keystore encryption. The server stores Argon2id password hashes and hashed revocable sessions. Mail credentials stay server-side. Offline logout retains the original owner's queue and schedules token revocation. Android backup is disabled.
- Microphone and camera access are requested when needed. Camera capture is local and temporary. The wake detector runs in the foreground cooking view and pauses during recognition or playback. Text and button controls remain available when device access is denied.
- Signed-in AI requests go through the account service. Recipe discovery sends request text for interpretation and uses confirmed criteria and catalogue data for local matching.
- The signed-in app uses server-managed credentials. The isolated direct-client Settings keep temporary credentials in process memory and mask them in display and logs.
- Model and transport responses are validated and bounded. The server records request identities and enforces quotas and a configurable AI cutoff.


---

# 9. Future Improvements


The Beta changes listed above are implemented in the referenced source. Follow-up work is focused on acceptance and remaining scope.

1. Verify the current navigation and cooking paths on a fresh build. Keep the recorded Alpha navigation timeout as a historical result until the affected path has dated rerun evidence.
2. Check speech recognition, TTS and wake-word handoff on target phones in typical cooking conditions. Verify timer notifications with the relevant permissions and lock-screen settings, and record the tested device and build.
3. Record end-to-end account registration, sign-in, password reset and two-device sync against the deployed service. Record any live-model checks by operation and build.
4. Evaluate camera-based visual assistance, serving-size conversion, substitutions and process-death or reboot recovery as separate features. The current camera captures a local frame, and the current cooking session is in memory.


---

# 10. Learning Outcomes


These outcomes connect the work from Alpha to Beta with the Android course material and the technical choices in the group reports.


## Recipe Data and Reviewed Instructions

Work Applied:

Mapped TheMealDB ingredient/measure fields into recipe models, combined search conditions, preserved original instructions and allowed users to review parsed steps.

Learning Outcome:

We learned to separate source data, application models and presentation. Empty fields and inconsistent numbering require explicit conversion rules, and a parsed step still needs user review. Ingredient-name matches do not establish available quantities; missing nutritional information and ambiguous dietary labels must remain unverified.

Effect on Technical Choices:

We use a dated local catalogue for predictable searches, retain source text and provenance, label estimates and freeze a reviewed snapshot before cooking. This makes automatic processing inspectable rather than allowing it to silently replace the original recipe.


## Asynchronous Requests and Lifecycle

Work Applied:

Applied the lifecycle and state concepts in PDF 03, Activities-Fragments-layout, and used ViewModels, coroutines and context checks for cooking questions, speech and camera interaction.

Learning Outcome:

We learned that a technically valid response can become irrelevant after navigation or a step change. Cancellation, callback cleanup and identity checks are needed before updating the current screen. Structured JSON alone does not make a generated suggestion safe to execute.

Effect on Technical Choices:

We reject outdated results, validate proposed actions and apply the current step and timer rules in the app. Session memory retains a bounded selection of relevant history across steps. A restart begins a new session.


## Persistent Data and Temporary State

Work Applied:

Applied the Room and DAO concepts from PDF 09, Data Storage, to persistent app records. The Beta sync queue uses the constrained background work covered in PDF 05, Services, WorkManager and Alarms.

Learning Outcome:

We learned to choose storage according to how long data must survive. Saved user data should remain after relaunch, while an unfinished draft and an expiring credential have different requirements. Surviving Activity recreation does not prove that cooking state can recover after process death.

Effect on Technical Choices:

We persist committed user data and pending sync in Room, and keep the active cooking session and drafts in memory. Account-owned records, secure session storage and in-memory cooking state have different retention rules.


## Language Resources and Device Permissions

Work Applied:

Added English/Chinese string resources and requested microphone/camera access when needed, connecting Lectures 08 and 13 to the app.

Learning Outcome:

We learned that adding locale-specific resources is only part of localisation: screens, recognition, speech and model answers must also use consistent languages. Restricted device access can be denied or unavailable, so permission handling belongs in the normal interaction flow.

Effect on Technical Choices:

We use English and Simplified Chinese resources across the interface, catalogue and compatible speech and AI workflows. Manual text and button alternatives remain available when device access fails. The cooking camera releases resources when the screen leaves use.


## Debugging and Validation Evidence

Work Applied:

Used JVM tests, debug builds, Lint and emulator checks to investigate recipe, storage and navigation behaviour, applying Lecture 14 debugging practices.

Learning Outcome:

We learned to distinguish build success, local logic tests, instrumented execution and real-service acceptance. Test doubles help reproduce failures but do not prove actual microphone/TTS or live-model behaviour. A failed or skipped test must remain visible in the progress record.

Effect on Technical Choices:

We record dated checks and their limits. The 13 November audit reran the 116 JVM cases and debug build. The [Beta evidence](weekly-progress.md#beta-checkpoint) identifies the later fixed-data and mock-provider tests, with separate checks for target-device audio and live services.

## Background Work and Timer Alerts

Applying PDF 05, Services, WorkManager and Alarms, taught us to schedule account sync when network conditions allow and to use a separate alarm for a timer deadline. The timer receiver and notification channel apply concepts from PDFs 04 and 07. Device permissions and notification settings affect delivery, while the cooking session itself remains in memory.


## Week 10 Documentation and Meeting Preparation

Work Applied:

Improved GitHub documentation and the explanation of Alpha submission content, using the two-page progress report and updated presentation to prepare the Week 11 discussion.

Learning Outcome:

We learned to connect completed work with evidence, technical reasons and learning instead of listing features alone. Current results, known limitations and future plans need distinct wording. Individual contribution statements should be supported by each member's own commits and the code they can explain.

Effect on Technical Choices:

We preserve the repository template, connect learning to progress in [Weekly Progress](weekly-progress.md), and date the preparation as part of the Alpha record. The Beta checkpoint describes the later source and verification evidence.
