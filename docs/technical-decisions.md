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

Room v3 over SQLite for user-owned persistent data; a packaged TheMealDB recipe catalogue; process memory for active cooking state, drafts and temporary model configuration.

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
