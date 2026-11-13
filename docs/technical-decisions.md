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

Room over SQLite, with database schema version 3, for user-owned persistent data; a packaged TheMealDB recipe catalogue; process memory for active cooking state, drafts and temporary model configuration.

Reason for Selection:

Preferences, favorite snapshots and Shopping must survive normal app relaunches. A local recipe snapshot makes normal search predictable without a network, but requires deliberate updates. The current cooking session stays in memory; restoring it after process death remains future work. Temporary API credentials are not saved persistently.


## Data Stored

- Room stores committed preferences, complete original favorite recipe snapshots with source metadata, and Shopping groups/entries with amounts, edits and purchased state.
- Room migrations 1→2 and 2→3 add difficulty selections and Shopping tables while retaining existing data.
- The packaged recipe catalogue contains 793 TheMealDB records captured on 2026-10-30; image binaries are not bundled.
- Reviewed/preparation/cooking state and temporary model credentials remain in memory. No account system or cloud synchronization is implemented; Android backup is disabled in the manifest.


---

# 4. External APIs and Services


| API / Service | Purpose | Link |
|---|---|---|
| TheMealDB | Source of the dated recipe catalogue, original instructions, ingredients, source/image URLs and optional recipe adapters. Normal production search uses the packaged snapshot. | https://www.themealdb.com/api.php |
| Alibaba Cloud Model Studio Chat Completions | Direct, optional cooking questions and preparation task suggestions. | — |
| Android speech recognition and text-to-speech | Native voice input and spoken output, with text/button alternatives. | Android platform APIs. |


## Justification

TheMealDB supplies recipe data needed for discovery and review. The team packages a dated snapshot so ordinary searches work without a live lookup; remote images and catalogue updates still depend on the source. The direct Model Studio client removes the earlier self-hosted gateway from the current request path but requires temporary credential entry, expiry and error handling. Native speech/TTS supports cooking interaction while text and buttons remain available. Real-device audio and live-provider checks are planned.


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


---

# 6. AI Tools Usage


## Tool Used

Codex.


## Purpose

Requirements analysis, Android/API understanding, implementation assistance, debugging, testing ideas, documentation and asset selection.


## How It Was Used

Codex assisted with scaffolding, UI and state code, integration, tests and explanations. We checked the app with builds, JVM tests, Lint and device tests. As of 2026-11-05, 116 JVM tests passed, the debug build succeeded, Lint had no errors but some warnings, and device runs recorded 61 passed cases, one failed and one skipped. Real-device voice and live model checks remain on the plan.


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


- User preferences, favorite snapshots and Shopping data are local Room records. No account system or cloud sync is implemented; Android backup is disabled in the manifest.
- Microphone and camera access are requested when needed. Text/button alternatives remain when voice or camera permission is unavailable.
- Cooking questions, recipe context and recent messages are sent directly to Alibaba Cloud when the optional model request is used.
- Settings accept a temporary `st-` model key and expiry, keep it in process memory, mask it in display/log representations and do not renew it automatically. Permanent keys remain outside the app and repository.
- Model and transport responses are validated and bounded. Real-device voice and live-provider checks remain on the plan.


---

# 9. Future Improvements


1. Validate real-device voice and model behaviour, resolve the remaining navigation UI-test failure and review Room dependency alignment.

2. Decide and, if agreed, implement reliable background/lock-screen timer reminders and process-death recovery.

3. Decide the final scope of AI ingredient extraction, AI recipe rewriting and visual recognition; finish agreed accessibility, localization and attribution work before the planned Final submission.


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

We record dated checks and their limits, retain the unresolved navigation timeout, and plan separate device/model tests. This Week 10 documentation update does not claim a new test run or a fix for that failure.


## Week 10 Documentation and Meeting Preparation

Work Applied:

Improved GitHub documentation and the explanation of Alpha submission content, using the two-page progress report and updated presentation to prepare the Week 11 discussion.

Learning Outcome:

We learned to connect completed work with evidence, technical reasons and learning instead of listing features alone. Current results, known limitations and future plans need distinct wording. Individual contribution statements should be supported by each member's own commits and the code they can explain.

Effect on Technical Choices:

We preserve the repository's document template, add learning outcomes to the named course files and relate progress to reflection in [Weekly Progress](weekly-progress.md). The meeting will cover Alpha work and subsequent progress; preparing its agenda is recorded now, while attendance, live demonstration and feedback outcomes remain future events.
