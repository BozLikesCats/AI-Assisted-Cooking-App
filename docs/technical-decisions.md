# Technical Decisions


## Team Information

Group Number: 26

Project Name: AI-Assisted Cooking


---

# 1. Application Architecture


Architecture Used:

Single-activity Kotlin/Compose application using Navigation Compose, screen ViewModels, immutable UI state, explicit events and lifecycle-aware StateFlow collection. Production dependencies select a packaged recipe data source, direct model client, Room repositories and native voice/camera controllers; fixed dependencies support isolated demonstrations and tests.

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

Room over SQLite, with database schema version 4, for account-owned persistent data and offline synchronization; a packaged TheMealDB recipe catalogue; process memory for active cooking state, drafts and temporary model configuration.

Reason for Selection:

Preferences, favorite snapshots and Shopping must survive normal app relaunches. A local recipe snapshot makes normal search predictable without a network, but requires deliberate updates. The current cooking session stays in memory; restoring it after process death remains future work. Temporary API credentials are not saved persistently.


## Data Stored

- Room stores committed preferences, complete original favorite recipe snapshots with source metadata, and Shopping groups/entries with amounts, edits and purchased state.
- Room migrations 1→2 and 2→3 add difficulty selections and Shopping tables. Migration 3→4 adds owner-scoped records, an outbox, sync cursors and a one-account legacy-import claim, retaining the original tables for explicit import.
- The packaged recipe catalogue contains 793 TheMealDB records captured on 2026-10-30; image binaries are not bundled.
- Email registration/login, password reset and per-account synchronization are implemented locally as of 2026-11-17; deployment and real mail acceptance remain pending. Reviewed/preparation/cooking state and temporary model credentials remain in memory and are cleared on account changes. Android backup is disabled.

## Accounts and synchronization

Production entry requires an account, while a restored, unexpired login permits offline work. The existing repository interfaces are reused with an immutable owner per instance. SQLite transactions combine queued writes with the owner's current view. The server resolves conflicts by receipt order per record, deduplicates retried operation IDs and retains deletion markers. WorkManager schedules network-constrained delivery, with foreground refreshes for other-device changes. Account-scoped ViewModel stores preserve rotation behaviour while clearing timers, drafts and voice resources on logout/switch.

Legacy data has no inferred owner. The import dialog requires explicit confirmation after an initial sync, atomically claims the old data for one account, and preserves existing cloud records. A small separate FastAPI/SQLite service handles verified email/password accounts, revocable sessions and personal data; it does not share the retired AI gateway's state. [The backend guide](../backend/README.md) contains contracts, limits, SMTP configuration and deployment/rollback steps. Live deployment remains an acceptance requirement, not a result of local tests.


## Recipe Catalogue and Matching

Normal Browse and Ingredients searches use the packaged 793-recipe snapshot dated 2026-10-30. Recipe names, ingredients, original instructions and source/image URLs are retained; remote image binaries are not bundled. Ingredient matching compares names, not available quantities. Missing nutrition and ambiguous dietary attributes remain unverified. Time, flavour and difficulty estimates are labelled separately from reviewed source facts.

`VerifiedRecipeData` contains reviewed facts for 20 recipes, including 17 total times and eight complete per-serving nutrition records. These facts apply only when the stored fingerprint matches the current source recipe. A changed fingerprint invalidates the reviewed facts; estimates do not replace missing measured nutrition.

To refresh the catalogue, run the following from `Group_26/app`, using a new empty output directory for each collection:

```powershell
.\tools\fetch_recipe_catalog.ps1 -OutputDirectory .\build\catalog-refresh
node .\tools\package_recipe_catalog.cjs .\build\catalog-refresh
```

The first command downloads recipe metadata and cross-checks category IDs. The second updates the bundled catalogue and the cuisine options in `PreferenceOptions.kt`. Review both diffs, the retrieval date, record counts, provenance and fingerprint-dependent facts, then rerun the retained JVM suite and debug build before committing an update. These commands were inspected for this documentation review; no catalogue refresh was run.


## Startup Recipe Selection

The app captures the device's local time when the account-scoped startup ViewModel is created. As of 2026-11-18, it first filters the catalogue using the current account's saved preference-page fields: time, flavour, dietary choices, cuisine and difficulty. It reuses the same evidence checks as Browse and excludes unverified matches. Within that preference-matched pool, selection uses these time rules:

| Local time | Candidate recipes |
|---|---|
| 06:00-09:59 | Category or tag `Breakfast`. |
| 00:00-05:59, 15:00-16:59, 21:00-23:59 | Category `Dessert`, or tag `Dessert`/the catalogue's historical spelling `Desert`. |
| All other hours | Recipes that do not match the Breakfast rule. |

Candidates are deduplicated by recipe ID. If any preference-matched dishes fit the time rule, one of those is selected randomly. Otherwise one is selected randomly from the remaining preference-matched pool, under the neutral title “A recipe for you”. Time fallback never relaxes saved preferences. If there are no confirmed preference matches at all, a small cream-and-gold dialog invites the user to adjust preferences or skip; it never changes saved choices automatically. A loading exception ends the attempt without misreporting a preference mismatch.

The user can open the suggested recipe or dismiss it; neither action automatically starts cooking. Repeated resumes and Activity recreation reuse the result. Saved preference changes can refresh a still-unconsumed suggestion; dismissal or navigating to preferences consumes this startup attempt. The recommendation remains rule-based and does not call AI. Other stored legacy query fields remain outside the current preference-page filtering, as in Browse.

Validation on 2026-11-18: all 130 JVM tests passed, including five startup-selection tests; three startup UI scenarios passed on the emulator. Debug build and Lint completed with no errors. The actual empty-state dialog was visually checked separately from the generated design preview.



---

# 4. External APIs and Services


| API / Service | Purpose | Link |
|---|---|---|
| TheMealDB | Source of the dated recipe catalogue, original instructions, ingredients, source/image URLs and optional recipe adapters. Normal production search uses the packaged snapshot. | https://www.themealdb.com/api.php |
| Alibaba Cloud Model Studio Chat Completions | Direct, optional cooking questions and preparation task suggestions. | — |
| Android speech recognition and text-to-speech | Native voice input and spoken output, with text/button alternatives. | Android platform APIs. |


## Justification

TheMealDB supplies recipe data needed for discovery and review. The team packages a dated snapshot so ordinary searches work without a live lookup; remote images and catalogue updates still depend on the source. Cooking questions use the account backend. Optional preparation suggestions use the direct Model Studio client with temporary credentials. Native speech/TTS supports cooking interaction while text and buttons remain available. Real-device audio and live-provider checks are planned.


## Model Configuration and Request Boundaries

For optional preparation suggestions, Settings accepts an official Beijing HTTPS Base URL ending in `/compatible-mode/v1/`, a model name, a temporary `st-` key and its `expires_at` value in Unix seconds. The checked-in defaults are `https://dashscope.aliyuncs.com/compatible-mode/v1/` and `qwen3.8-flash`. The expiry must be in the future and within 30 minutes when saved. Configuration remains in process memory and must be re-entered after process restart. Saving validates the fields locally.

On the signed-in app path, cooking questions (`askCooking`) go to the account service for session authentication, a quota reservation and a server-side Model Studio request. Preparation/equipment suggestions (`prepareChecklist`) continue through the direct client. AI ingredient extraction (`extractIngredients`) and step organisation (`prepareRecipe`) return `OPERATION_NOT_AVAILABLE`. Manual ingredient entry, review and cooking controls remain available.

Requests have a maximum 30-second deadline and a 262144-byte response cap. Redirects and automatic replay are disabled. Eligible request failures permit at most one explicit reissue while the captured input/context remains valid; cancellation does not prove that upstream usage was zero. Answers are validated, late results are rejected and model output cannot operate steps or timers. Cooking questions include at most six recent messages; confirmed next/previous steps currently clear that history. Cross-step session memory remains planned in [Future Improvements](#9-future-improvements).

See the [account AI route](../backend/README.md#account-ai-cooking-questions) and [preparation contract](../app/app/src/main/java/com/group26/aicooking/ai/PreparationChecklistContract.kt) for the implemented formats and validation. The retained tests use local data and synthetic HTTP responses. Live-provider and real-device audio acceptance remain separate checks.



---

# 5. Libraries and Open Source Components


| Library / Resource | Purpose | Link | License |
|---|---|---|---|
| Jetpack Compose, Material 3, AndroidX Navigation/ViewModel | UI, navigation and screen state. | — | To confirm. |
| Room, Coroutines/Flow | Persistent data and asynchronous observable operations. | — | To confirm. |
| Retrofit, OkHttp, kotlinx.serialization | Recipe adapters and structured model requests/responses. | — | To confirm. |
| Coil, CameraX | Remote recipe images and camera capture. | — | To confirm. |
| Food-Recipes-App, SpeechAndText, openai-kotlin | Open-source projects studied during development; no code or assets copied. | https://github.com/samehesmael277/Food-Recipes-App ; https://github.com/ndenicolais/SpeechAndText ; https://github.com/aallam/openai-kotlin | To confirm. |


## Modifications Made

We studied the three GitHub projects as references and built our own recipe, voice and model flows using the libraries and services listed above. We did not modify or incorporate code or assets from those three repositories.


## Reference Baseline and Team Additions

Our original `Project_Overview.pdf` records the candidate recipe app on p. 1, the existing-feature/proposed-improvement comparison on p. 2 and the speech/client references on p. 3. `Outline.pptx` slide 6 presents the same candidates; slides 5 and 7-11 describe planned interactions. The candidate's existing capabilities and the actual reference/code-reuse boundaries are summarised in [Open Source Reference Capabilities](project-outline.md#open-source-reference-capabilities). Food-Recipes-App and SpeechAndText are applications; openai-kotlin is a client library.

The comparison below separates the established reference capability from our independent implementation and additional behaviour. An addition means an extension of our project's described baseline, not a modification to the reference repository or a claim of worldwide novelty.

| Reference or planning baseline | What Group 26 implemented in the current Alpha | Code evidence |
|---|---|---|
| Food-Recipes-App provides recipe browsing, instructions, categories and offline favourites. | **Shared foundation, independently implemented:** Browse/details and favourites are existing concepts, not claimed as new inventions. Our implementation packages 793 recipes for local discovery, retains original/source information, and stores original favourite snapshots, saved preferences and Shopping data in Room. Images still use their remote service. | [CatalogRecipeDataSource](../app/app/src/main/java/com/group26/aicooking/data/remote/themealdb/CatalogRecipeDataSource.kt), [AppDatabase](../app/app/src/main/java/com/group26/aicooking/data/local/AppDatabase.kt), [ShoppingStorage](../app/app/src/main/java/com/group26/aicooking/data/local/ShoppingStorage.kt). |
| The overview's functional requirements 1, 2 and 4 propose improving basic discovery/search and category filters. | **Discovery improvements:** Combine saved time, flavour, dietary, cuisine and difficulty preferences; rank recipes using entered ingredient names and show available/missing names. Startup selection now filters by saved preferences before applying local time and category/tags, falling back only within the preference-matched pool. Matching does not check quantities; startup selection does not use AI. The UI exposes only part of the domain query options. | [EvaluateRecipePreferences](../app/app/src/main/java/com/group26/aicooking/domain/usecase/EvaluateRecipePreferences.kt), [FindRecipesWithMissingIngredients](../app/app/src/main/java/com/group26/aicooking/domain/usecase/FindRecipesWithMissingIngredients.kt), [StartupRecommendationViewModel](../app/app/src/main/java/com/group26/aicooking/ui/startup/StartupRecommendationViewModel.kt). |
| The candidate supplies recipe instructions; the outline proposes connecting instructions to cooking assistance. | **Review and preparation workflow:** Preserve the original instructions, parse/edit working steps and freeze the reviewed snapshot before cooking. Add an ingredient checklist, editable preparation/equipment tasks and optional AI task suggestions. Selected missing ingredients can be added to Shopping. These are our connected review/preparation interactions. | [RecipeReviewViewModel](../app/app/src/main/java/com/group26/aicooking/ui/review/RecipeReviewViewModel.kt), [PreparationChecklistViewModel](../app/app/src/main/java/com/group26/aicooking/ui/preparation/PreparationChecklistViewModel.kt), [ShoppingListViewModel](../app/app/src/main/java/com/group26/aicooking/ui/shopping/ShoppingListViewModel.kt). |
| SpeechAndText demonstrates generic speech-to-text and text-to-speech. Functional requirement 3 proposes contextual voice assistance. | **Cooking-specific speech integration:** Use native speech input for cooking questions and local commands; speak available answers/instructions and require confirmation for next/previous/completion transitions. Identity/lifecycle checks reject obsolete callbacks, and text/buttons remain available. This integration is implemented; real-device speech quality remains a separate acceptance check. | [VoiceController](../app/app/src/main/java/com/group26/aicooking/voice/VoiceController.kt), [CookingVoiceControls](../app/app/src/main/java/com/group26/aicooking/voice/CookingVoiceControls.kt), [CookingViewModel](../app/app/src/main/java/com/group26/aicooking/ui/cooking/CookingViewModel.kt). |
| openai-kotlin is a general coroutine-based API client reference. The outline proposes recipe/step-aware AI guidance. | **Independent contextual model client:** Direct Model Studio requests include recipe, current step, timer snapshot and at most six recent messages; optional checklist requests use reviewed input. Temporary configuration, strict responses, cancellation, bounded manual retry and stale-result rejection are application code. Model answers cannot operate steps/timers. This is not use of the openai-kotlin dependency or full cooking-session memory. | [DirectModelAiClient](../app/app/src/main/java/com/group26/aicooking/ai/DirectModelAiClient.kt), [AiTask](../app/app/src/main/java/com/group26/aicooking/ai/AiTask.kt), [ModelApiSettings](../app/app/src/main/java/com/group26/aicooking/ai/ModelApiSettings.kt). |
| Functional requirement 5 and the outline's example propose recipe-step timers and spoken reminders. These were planned extensions. | **Timer control, partly fulfilling the proposal:** One application-controlled countdown starts after confirmation. Expiry updates the in-app timer/message and leaves the current step unchanged. Automatic spoken expiry reminders, reliable background/lock-screen delivery and process recovery are not claimed as completed. | [TimerManager](../app/app/src/main/java/com/group26/aicooking/domain/usecase/TimerManager.kt), [CookingViewModel](../app/app/src/main/java/com/group26/aicooking/ui/cooking/CookingViewModel.kt). |

The original plans also mention AI recipe recommendations, natural-language ingredient extraction and continuous dialogue. Current preference/ingredient matching and startup suggestions are rule-based. The direct client rejects AI ingredient extraction and AI step organisation as unavailable, while full cross-step memory remains the first new feature priority. Vision, wake-word activation, complete bilingual interaction and background reminders remain planned in [Future Improvements](#9-future-improvements). These limits prevent a proposal or example dialogue from being reported as a completed Alpha feature.

The production selection is visible in [AppDependencies.production](../app/app/src/main/java/com/group26/aicooking/AppDependencies.kt); fixed demonstrations and synthetic tests are separate from that entry. These code references identify the implemented paths. Real-device and live-provider checks retain the limits in [Debugging and Validation Evidence](#debugging-and-validation-evidence). [Weekly Progress](weekly-progress.md) records this comparison as documentation work.



---

# 6. AI Tools Usage


## Tool Used

Codex.


## Purpose

Requirements analysis, Android/API understanding, implementation assistance, debugging, testing ideas, documentation and asset selection.


## How It Was Used

Codex assisted with scaffolding, UI and state code, integration, tests and explanations. We checked the app with builds, JVM tests, Lint and device tests. As of 2026-11-05, 116 JVM tests passed, the debug build succeeded, Lint had no errors but some warnings, and device runs recorded 61 passed cases, one failed and one skipped. Real-device voice and live model checks remain on the plan.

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

The direct model returns an answer with `proposedAction:null`; non-null model actions are rejected. Local voice intents and UI controls request step/timer changes through explicit confirmation. Requests are tied to the current session, step and configuration so stale results can be discarded.

Reason:

Application-controlled transitions prevent a generated sentence or late callback from operating cooking functions unexpectedly. The team originally considered AI-proposed `START_TIMER` and `NEXT_STEP` actions, then chose explicit user confirmation. The current timer remains one in-memory countdown; background delivery is future work.


---

# 8. Security and Privacy Considerations


- Preferences, favorite snapshots and Shopping have owner-scoped Room storage and an authenticated cloud-sync implementation. Tokens use Android Keystore encryption; the server stores Argon2id password hashes and hashed revocable sessions. Mail credentials stay server-side. Offline logout preserves the old owner's queue and schedules token revocation; Android backup remains disabled.
- Microphone and camera access are requested when needed. Text/button alternatives remain when voice or camera permission is unavailable.
- Cooking questions, recipe context and recent messages are sent directly to Alibaba Cloud when the optional model request is used.
- Settings accept a temporary `st-` model key and expiry, keep it in process memory, mask it in display/log representations and do not renew it automatically. Permanent keys remain outside the app and repository.
- Model and transport responses are validated and bounded. Real-device voice and live-provider checks remain on the plan.


---

# 9. Future Improvements


The following is the current development plan as of Week 10 (2026-11-13). The first new feature priority follows the Alpha report; the Week 11 discussion may refine its scope and sequence. These items are planned, not completed features.

1. **Cooking-session conversation memory:** Retain relevant questions and answers across step changes within one recipe session and keep different recipe sessions separate. The current six-message request context and history cleared on next/previous steps do not provide this feature. Agree retention/reset rules before implementation; persistent recovery is a separate decision.

2. **Reliability and preparation:** Investigate the navigation UI-test timeout and Room dependency alignment, validate real-device voice/model behaviour and improve model configuration/error feedback. Review preparation readiness and its Shopping connection alongside the memory work.

3. **Remaining feature scope:** Review serving-size conversion, personal recipe variants, weekly meals, substitutions and bilingual interaction. Background/lock-screen reminders, timer/process recovery, visual AI and wake-word interaction remain later proposals. AI ingredient extraction and recipe rewriting also remain subject to scope agreement; no completion is claimed.

4. **Feedback and delivery:** Record the Week 11 feedback, agree owners and acceptance checks, and update [Weekly Progress](weekly-progress.md) and the [Development Timeline](project-outline.md#8-development-timeline). Confirm current official Beta/Final deadlines separately; the earlier dates in the timeline are historical planning targets.

Complete agreed accessibility, localisation and attribution checks as part of the selected work. The open-source projects remain references according to the current attribution record; this plan does not imply that their code was integrated or that the teacher has accepted that approach.


---

# 10. Learning Outcomes


The outcomes below relate to the implemented Alpha work and the Week 10 documentation review, updated on 2026-11-13. They connect the Alpha progress report and presentation to our technical choices. Full cooking-session memory, background reminders, process-death recovery, visual AI and wake-word interaction remain future work.


## Recipe Data and Reviewed Instructions

Work Applied:

Mapped TheMealDB ingredient/measure fields into recipe models, combined search conditions, preserved original instructions and allowed users to review parsed steps.

Learning Outcome:

We learned to separate source data, application models and presentation. Empty fields and inconsistent numbering require explicit conversion rules, and a parsed step still needs user review. Ingredient-name matches do not establish available quantities; missing nutritional information and ambiguous dietary labels must remain unverified.

Effect on Technical Choices:

We use a dated local catalogue for predictable searches, retain source text and provenance, label estimates and freeze a reviewed snapshot before cooking. This makes automatic processing inspectable rather than allowing it to silently replace the original recipe.


## Asynchronous Requests and Lifecycle

Work Applied:

Used ViewModels, coroutines and request/session checks for cooking questions and speech callbacks, applying the lifecycle and state concepts in Lecture 03.

Learning Outcome:

We learned that a technically valid response can become irrelevant after navigation or a step change. Cancellation, callback cleanup and identity checks are needed before updating the current screen. Structured JSON alone does not make a generated suggestion safe to execute.

Effect on Technical Choices:

We reject outdated results and keep step/timer transitions under application control and explicit confirmation. Recent-message context is not full session memory: the current message history is cleared on confirmed next/previous steps. Cross-step conversation retention therefore remains a separate development task.


## Persistent Data and Temporary State

Work Applied:

Applied Room entities, DAOs, migrations and Flow from Lecture 09 to preferences, favorite snapshots and Shopping.

Learning Outcome:

We learned to choose storage according to how long data must survive. Saved user data should remain after relaunch, while an unfinished draft and an expiring credential have different requirements. Surviving Activity recreation does not prove that cooking state can recover after process death.

Effect on Technical Choices:

We persist committed user data in Room and keep the active cooking session, drafts and temporary model credentials in memory. Migrations preserve existing records. Background delivery and recovery require their own implementation and device checks rather than being inferred from the database or ViewModel.


## Language Resources and Device Permissions

Work Applied:

Added English/Chinese string resources and requested microphone/camera access when needed, connecting Lectures 08 and 13 to the app.

Learning Outcome:

We learned that adding locale-specific resources is only part of localisation: screens, recognition, speech and model answers must also use consistent languages. Restricted device access can be denied or unavailable, so permission handling belongs in the normal interaction flow.

Effect on Technical Choices:

We use language resources and retain manual text/button alternatives when device access fails. The Week 11 demonstration must use English. Complete bilingual coverage and real-device speech quality remain to be verified.


## Debugging and Validation Evidence

Work Applied:

Used JVM tests, debug builds, Lint and emulator checks to investigate recipe, storage and navigation behaviour, applying Lecture 14 debugging practices.

Learning Outcome:

We learned to distinguish build success, local logic tests, instrumented execution and real-service acceptance. Test doubles help reproduce failures but do not prove actual microphone/TTS or live-model behaviour. A failed or skipped test must remain visible in the progress record.

Effect on Technical Choices:

We record dated checks and their limits, retain the unresolved navigation timeout, and plan separate device/model tests. The separate 2026-11-13 audit reran the 116 JVM tests and debug build successfully. Lint, device/audio and live-provider checks were not rerun, and the navigation failure remains unresolved.


## Week 10 Documentation and Meeting Preparation

Work Applied:

Improved GitHub documentation and the explanation of Alpha submission content, using the two-page progress report and updated presentation to prepare the Week 11 discussion.

Learning Outcome:

We learned to connect completed work with evidence, technical reasons and learning instead of listing features alone. Current results, known limitations and future plans need distinct wording. Individual contribution statements should be supported by each member's own commits and the code they can explain.

Effect on Technical Choices:

We preserve the repository's document template, add learning outcomes to the named course files and relate progress to reflection in [Weekly Progress](weekly-progress.md). The meeting will cover Alpha work and subsequent progress; preparing its agenda is recorded now, while attendance, live demonstration and feedback outcomes remain future events.
