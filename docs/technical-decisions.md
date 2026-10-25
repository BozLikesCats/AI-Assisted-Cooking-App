# Technical Decisions

## Team Information

- **Group Number:** 26
- **Project Name:** AI-assisted Cooking App

## Source-review Baseline (before the account implementation)

Reviewed on **2026-10-25**, against `bb38de9`. The native Android application now includes production TheMealDB browsing, editable recipe review, independent cooking snapshots, real in-process timers, an HTTPS AI client, Android speech/TTS and local CameraX preview. Advanced recipe searches are implemented in the data/domain layers but are not called by the main UI. Fixed dependencies remain available for explicit tests and prototype scenarios.

The Python gateway implements only `askCooking`, with a persistent SQLite call ledger. Its retained 2026-10-24 deployment evidence records `closed-no-model`. Room-backed user data, the other two AI server operations, background/lock-screen reminders and physical-device voice acceptance remain incomplete. See [Weekly Progress](weekly-progress.md) for dated evidence, including the current unit-test compilation failure. Earlier test results below are historical.

The recorded P06 plan is retained in [Project Outline](project-outline.md). The former `docs_we_add/` planning/evidence files were removed in `a4f69e6`; earlier versions remain in Git history.

## 1. Application Architecture

**Selected UI architecture:** Single-activity Compose UI, Navigation Compose, screen-specific ViewModels, immutable UiState and explicit UiEvent types, exposed through StateFlow and collected with lifecycle awareness.

**Reason:** Screens use replaceable data/device boundaries and can be exercised with fixed dependencies. A single activity owns the normal-flow ViewModels, retaining in-memory choices during navigation and rotation.

- `ui/home`, `ui/recipe`, `ui/cooking`, `ui/preferences`, `ui/whatcanicook` contain screens and relevant state/event handling.
- `domain/model` contains minimal Recipe, Ingredient and Step contracts; `domain/repository/RecipeDataSource` is replaceable.
- `AppDependencies.production()` selects `TheMealDbRecipeDataSource`, `HttpsAiGatewayClient`, `AndroidVoiceController` and `AndroidCameraCaptureController`. Screens delegate data requests to their ViewModels/data sources.
- `data/demo/DemoRecipeDataSource` and fixed AI/voice/camera implementations support isolated tests and prototype scenarios; failed production recipe calls do not fall back to demo meals.
- CookingViewModel owns the accepted snapshot, confirmation flow and `TimerManager` integration. It runs in-process countdowns and rejects stale AI responses; it does not schedule persisted alarms.
- Review owns the editable draft and source provenance; Cooking receives an independent snapshot only after confirmation. Preferences and Saved still lack persistent storage.

## 2. Programming Language and Development Environment

### Programming Language

**Selection:** Kotlin, as specified in the project PDF.

**Reason:** Kotlin is the team's planned primary language for the Android application and is also used by the candidate recipe foundation. It will be used to implement the proposed recipe, speech, AI, storage, and cooking-control features.

### Development Tools

**Tools Used / Planned:**

| Tool | Planned Purpose | Status |
|---|---|---|
| Android Studio | Develop and build the Android application. | Installed locally; the Week 06 project builds using the versions below. |
| Git / GitHub | Version control, collaboration, progress tracking, and contribution records. | Current history includes all three members' commits through `bb38de9`; representative contributions are listed in [Team Members](team-members.md). |

The package/application ID is `com.group26.aicooking`; minSdk is 26, compileSdk/targetSdk are 36. The Android project root is `app/`, with application module `app/app/`.

Pinned build choices: JDK 17, Gradle 8.13, AGP 8.11.1, Kotlin/Compose compiler plugin 2.1.20, Compose BOM 2025.04.01, Activity Compose 1.10.1, Lifecycle 2.9.0, Navigation Compose 2.9.0 and Coroutines 1.10.2. Exact dependencies are recorded in the version catalog. Newer-version lint advisories are retained; they are not build failures.

The generated Gradle Wrapper uses the official distribution URL. Its URL-validation probe failed on this machine, so generation used the installed Gradle distribution with URL validation disabled; actual project builds succeeded. Build/cache directories and machine-specific SDK paths are ignored. No machine-specific JDK path is committed.

Follow-up diagnosis on 2026-10-13: Android Studio had opened `Group_26/` as an ordinary Java module with no linked Gradle project, leaving Run unavailable. The correct project root is `Group_26/app/`; its ignored local IDE configuration now links Gradle and selects the installed JDK 17. The debug APK rebuilt successfully and a direct launch on the API 36 phone emulator returned `Status: ok`. The repository and app READMEs now explain the two directory levels and the import/sync steps.

References: [AGP compatibility](https://developer.android.com/build/releases/agp-8-11-0-release-notes), [Compose setup](https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler).

## 3. Data Storage Decisions

### Storage Technology

**Technology Used / Planned:** Room for local persistence.

**Current implementation:** Room 2.7.2 and KSP are declared, but the current source contains no application database, entities, DAOs or exported schema. Preferences, reviewed recipes, cooking sessions and gateway settings are in memory. The Python gateway uses SQLite for call allowances/attempts; this does not implement the planned Android storage below.

**Reason for Selection:** The project PDF explicitly assigns Room to user preferences, saved recipes, and application data. Local persistence supports retaining these user choices between application sessions and reusing them in recipe discovery.

### Data Stored

| Data | Planned Use | Detail Still to Be Decided |
|---|---|---|
| User preferences | Cooking-time, flavor, dietary, and cuisine preferences used in filtering and recommendations. | Fields, permitted values, defaults, and update rules. |
| Saved recipes / favorites | Recipes selected for later access through the favorites interface. | Stored recipe fields and refresh behavior. |
| Relevant application data | Data needed to support the agreed recipe and cooking workflow. | Exact retention scope, including whether and how cooking-session state is persisted. |

The Android recipe/preference storage schema and data-update behavior have not been finalized. Remote recipe information and locally saved information will be distinguished. The subsequent account requirement is implemented in the server schema described in section 15; user-data synchronization and complete offline AI operation remain unimplemented.

## 4. External APIs and Services

| API / Service | Purpose | Link |
|---|---|---|
| TheMealDB API | Connected source for recipe browsing/details; also supports the implemented data-layer search operations. | [Service website](https://www.themealdb.com/) |
| Android Speech Recognition API | Convert spoken ingredient descriptions, questions, and progress reports to text. | [SpeechAndText reference repository](https://github.com/ndenicolais/SpeechAndText), supplied in the project PDF. |
| Android Text-to-Speech API | Read AI responses, cooking instructions, and timer reminders aloud. | [SpeechAndText reference repository](https://github.com/ndenicolais/SpeechAndText), supplied in the project PDF. |
| LLM API | `askCooking` gateway implemented for Alibaba Model Studio, Beijing `qwen3.8-flash`; other planned operations remain unsupported server-side. | [Gateway implementation and setup](../gateway/README.md); Android uses Retrofit/OkHttp, not the candidate openai-kotlin library. |

### Justification

TheMealDB supplies live browsing and recipe instructions. Missing cooking time and timer conditions remain unknown. Ingredient-based rules are implemented for selected dietary filters, but no verified nutrition or certification data is inferred from them.

Speech recognition now fills editable input on demand; sending remains explicit. TTS supports manual reading of the current instruction and latest AI answer. Automatic spoken timer reminders remain planned, and physical-device recognition/playback acceptance is not established by the retained evidence.

The implemented cooking request includes the reviewed recipe, current step, recent history and timer snapshot. The app owns progress and countdowns; the gateway requests `message` and `proposedAction:null`. Provider secrets stay server-side and the App holds a separate gateway access code in memory. Controlled test allowances are not a general-chat quota policy.

The client handles missing configuration, HTTP errors, timeout, invalid responses and stale context. Speech failure or denied permission leaves text/button controls available. Implemented failure paths and historical test evidence do not imply every real-device or service condition has been validated.

## 5. Libraries and Open Source Components

The PDF and presentation identify the following technologies and candidates. The candidate repositories and future service libraries still require evaluation. Implemented UI dependencies are pinned and their source/license notes are recorded in app/THIRD_PARTY.md.

| Library / Resource | Purpose | Link | License |
|---|---|---|---|
| Food-Recipes-App | Candidate foundation for recipe data access, browsing, search, categories, and favorites. | [Repository](https://github.com/samehesmael277/Food-Recipes-App) | To be verified before reuse. |
| SpeechAndText | Reference for connecting Android speech input and output. | [Repository](https://github.com/ndenicolais/SpeechAndText) | To be verified before reuse. |
| openai-kotlin | Candidate LLM API client. | [Repository](https://github.com/aallam/openai-kotlin) | To be verified for the selected version. |
| Jetpack Compose | Implemented Week 06 UI. | [AndroidX](https://developer.android.com/jetpack/compose) | Apache-2.0; see dependency notes. |
| Retrofit | Communicate with TheMealDB and other appropriate web APIs. | Not provided in the supplied outline. | To be verified for the selected version. |
| Room | Store preferences, favorites, and relevant application data locally. | Not provided in the supplied outline. | To be verified for the selected dependencies. |
| Coroutines / Flow | Implemented asynchronous sample loading and UI state. | [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) | Apache-2.0; see dependency notes. |

### Modifications Made

Week 06 adds original Compose screens, shared components, vector-like Canvas illustrations, fixtures, state/event logic and tests. No source code or assets were copied from the three candidate repositories. Their evaluation remains pending.

AndroidX, Kotlin, Coroutines, Navigation, Retrofit, Room and test libraries are declared in the Gradle version catalog. CameraX 1.5.3 supports the local preview/frame interface; Coil 3.2.0 loads recipe photos. Dependency source/license notes are collected in [THIRD_PARTY.md](../app/THIRD_PARTY.md). Declaring Room does not establish a working user-data database.

The planned additions to any suitable reused foundation are combined preference recommendations, ingredient matching, conversational ingredient input, contextual voice assistance, user-confirmed step control, recipe-based timers, and improvements to the connected UI workflow. Actual reused code, modifications, attribution, and validation results will be recorded when implemented.

## 6. AI Tools Usage

### Tool Used

Codex has been used to organize supplied materials, populate documentation and implement the explicitly authorized Week 06 UI prototype. This 2026-10-25 review reconciles documents with code, callers and Git history. The runtime AI gateway is a separate application feature, implemented for Beijing `qwen3.8-flash`.

### Purpose

Assistance covers requirements extraction, planning, Android scaffolding, Compose components, state/event logic, tests, debugging and documentation. This is AI-assisted work prepared at Hu Zhuoxu's request, not evidence that every member has individually authored or reviewed the code.

### How It Was Used

The supplied materials were read and compared with the repository templates. Drafted content was checked against the project requirements, with unconfirmed choices and planned work identified explicitly. Markdown changes are reviewed through file readback and Git diff checks.

Historical UI work recorded build/lint, state tests and emulator checks, including fixes to initial lint and screenshot-export problems. Later gateway captures and deployment checks are linked in [Weekly Progress](weekly-progress.md). The 2026-10-25 JVM suite attempt failed while compiling two incompatible search-test calls, before executing test cases. Physical-device voice, Android persistent storage and background reminders are not reported as validated. The teaching requirements remain that the team understands, tests, and validates generated or reused code and can explain the submitted implementation.

## 7. Important Technical Decisions

### Decision 1: Preserve Recipe and Step Context in Voice Guidance

**Status (2026-10-25):** Recipe/step/timer context, typed questions, editable speech transcription and manual TTS are implemented. Continuous voice action control and physical-device acceptance are not complete. The chosen solution below retains the full planned behavior.

**Problem:** A cooking assistant must answer questions about the dish and step the user is actually following, while allowing explanations and follow-up questions without losing progress.

**Chosen Solution:** Connect speech-to-text, intent processing, selected-recipe and current-step context, the LLM API, and TTS. Keep progress under application control. Support repeat, explain, previous-step, and confirmed next-step actions, with button alternatives.

**Reason:** This supports the project's proposed contribution of contextual cooking dialogue and a connected flow from recipe selection to practical cooking assistance.

### Decision 2: Start Timers Only After User Confirmation

**Status (2026-10-25):** Confirmed in-process countdown and local completion handling are implemented. Automatic speech and background reminders in the chosen solution below remain planned.

**Problem:** Reading an instruction does not mean the user has completed its prerequisite action. Starting a countdown too early or advancing after a reminder could lose track of actual cooking progress.

**Chosen Solution:** Start a recipe-based timer only after the user confirms the relevant starting condition. Let the app run the countdown, then speak the reminder and next instruction when it finishes. Keep step progression subject to user confirmation. Questions and repeated instructions must not change the current step.

**Reason:** The timing and step state should follow the user's actual progress. The presentation's five-minute simmering example illustrates this rule; its duration is specific to that example recipe.

### Decisions Still Pending

- Remaining service/UI integration beyond the implemented TheMealDB browsing, HTTPS AI client and confirmed cooking state/timer flow.
- Evaluation of candidate repositories and permission to reuse their code or assets.
- General AI availability and broader request limits beyond the implemented controlled Beijing qwen3.8-flash gateway and server-only credential design.
- Live AI recipe enrichment: client parsing, provenance, user review and snapshots exist, but the gateway has no `prepareRecipe` implementation.
- Database schema, retained application data, and update rules.
- Physical-device verification of the implemented English-first, button-triggered speech, engine availability and failure handling.
- Implementing one active timer with background/lock-screen speech, persisted session state, permissions and real-device verification; forced-stop/reboot recovery is outside this iteration.

## 8. Security and Privacy Considerations

The following requirements come from the teaching materials and will guide implementation:

| Area | Planned Approach | Status |
|---|---|---|
| User data | Store only information needed for the agreed features and define access, retention, and update behavior. | Preferences and saved recipes are planned; detailed rules remain to be designed. |
| Authentication | Use server-validated accounts and protect password/session material. | Account/password login and one active device session were explicitly requested and implemented on 2026-10-25; see section 15 for deployment status. |
| Permissions | Request permissions appropriate to the selected features, explain their purpose, and handle denial with relevant alternative controls. | Microphone/camera requests are user-triggered with denial and lifecycle handling. Background notification/alarm behavior remains unimplemented. |
| API credentials | Protect private credentials and exclude secrets from the repository, shared documentation, and submission materials. | Provider key stays server-side; the separate App gateway access code is process-only. Gateway URL validation requires HTTPS and rejects embedded credentials/query/fragment. |
| External data transfer | Consider what recipe, preference, and conversation data must be sent to services, use secure transmission, and avoid exposing unnecessary personal information. | askCooking sends recipe text, current instruction, ingredients/steps, recent conversation and the timer snapshot. Camera preview/manual frames stay local; no visual-analysis upload is implemented. |
| Validation | Check error handling, permission behavior, persistence, and service interactions as they are implemented. | Build/lint, unit and emulator UI checks are recorded; these are not a security audit or validation of unimplemented services. |

## 9. Future Improvements

No implemented feature has been recorded here as omitted because of time limits. The current implementation extends beyond the initial UI prototype, with incomplete integrations explicitly listed above.

The presentation identifies missing-ingredient details as an optional enhancement to meal suggestions. A data/domain search now returns missing-ingredient details and ordering, but its UI integration remains incomplete.

Further improvements should be recorded from actual testing and feedback, with a clear reason for deferral. The core features already promised in the outline remain planned scope and should not be relabeled as optional improvements without an explicit project change.

## Source References

- `Project_Overview.pdf`, pages 1–3: candidate foundation, planned contributions, cooking-control rules, APIs, tools, and planning stage.
- `Outline.pptx`, slides 6–11: candidate components, data and voice workflows, timer example, and UI prototypes.
- Teacher's four-aspect requirements, particularly external-service handling, data storage, privacy, and AI-assisted development.
- The development status confirmed on 2026-10-13 and the documentation work performed in this chat.

The original requirements transcription remains in Git history before `a4f69e6`. Product scope is detailed in [Project Outline](project-outline.md), and the teacher's repository requirements remain in [README](../README.md).

## 10. AI Action, Timer Event and Cooking Context Design

**Decision date:** 2026-10-15

**Status:** Historical design confirmed on 2026-10-15. The named components and JSON examples below remain a design proposal, not a description of every current class or wire field. The implemented Alpha path uses `CookingViewModel` → `AiTask` → `HttpsAiGatewayClient` → `AiResponseParser`, with server-side prompt assembly; it does not execute AI action proposals. Persisted timer events, automatic speech and background notifications remain planned. Current details are recorded in section 14.
**Origin:** These three implementation ideas were proposed by the user and refined into explicit component boundaries and validation rules so that other team members can implement them consistently.

### Decision 3: AI Returns Structured Messages and Proposed Actions

**Problem:** The cooking assistant must sometimes suggest an application operation, such as starting a step timer, while ordinary questions, explanations and repeated instructions must not accidentally change the cooking state. Free-form AI text is not a safe or reliable command interface.

**Chosen Solution:** Ask the AI to return a structured response containing a user-facing `message` and an optional `proposedAction`. The AI may propose an operation, but it does not directly invoke application functions. The response passes through parsing, schema validation, current-session validation, the cooking use case and any required user confirmation before the application performs an operation.

Example response shape:

```json
{
  "schemaVersion": 1,
  "message": "The soup appears ready to simmer. Would you like to start the timer?",
  "proposedAction": {
    "type": "START_TIMER",
    "stepId": "step-3",
    "timerId": "soup-step-3",
    "requiresConfirmation": true
  }
}
```

The planned processing boundary is:

```text
User input
  -> CookingAssistant builds the request
  -> AiRepository calls the remote AI data source
  -> AiResponseParser parses the structured response
  -> action and session validation
  -> HandleCookingActionUseCase applies confirmation and state rules
  -> the relevant application component performs the operation
```

`AiRepository` is responsible for communicating with the AI data source and converting service failures. `AiResponseParser` is responsible for parsing the structured response. `CookingAssistant` coordinates the request and response flow. Domain use cases and the cooking state machine remain responsible for deciding whether an action is valid and executing it.

Action types must come from an application-defined allowlist, such as `NONE`, `START_TIMER`, `NEXT_STEP`, `PREVIOUS_STEP`, `REPEAT_STEP` and `EXPLAIN_STEP`. Unknown actions, malformed data, stale responses, mismatched recipe/session/step identifiers and actions that conflict with the current state must be rejected without changing cooking progress.

Normal recipe timers use the duration and start condition from the user-reviewed cooking snapshot. An AI response should normally reference a `stepId` or `timerId` instead of inventing a new duration. Any AI-proposed change to a duration or condition requires a separate visible review and confirmation flow. Requests and actions will carry stable identifiers or state versions as needed, and execution must be idempotent so repeated responses or taps cannot start duplicate timers or advance multiple steps.

When the selected AI service is known, its supported structured-output or tool-calling mechanism should be evaluated. Regardless of service capability, application-side parsing, allowlisting, validation and confirmation remain mandatory.

### Decision 4: Timer Expiry Is a Local Event That Can Be Shared with the AI

**Problem:** When a timer finishes, the assistant should know which recipe, step and timer have completed so that it can give a relevant response. However, a safety-relevant timer notification must not depend on network availability, AI latency, service limits or a valid AI response.

**Chosen Solution:** The application handles timer completion locally first. The timer scheduler or receiver identifies the persisted `timerId`, records one idempotent `TIMER_EXPIRED` event, updates the cooking-session timer state, displays the notification and uses the saved reminder text for TTS. It may then send the event to the AI to produce an optional contextual explanation or follow-up message.

Example internal event:

```json
{
  "eventType": "TIMER_EXPIRED",
  "sessionId": "session-12",
  "recipeId": "recipe-53",
  "stepId": "step-3",
  "timerId": "soup-step-3",
  "durationSeconds": 1200,
  "currentInstruction": "Simmer the soup for 20 minutes."
}
```

This event is application context rather than a visible user message. The basic notification and spoken reminder use persisted content and do not wait for an online AI request. If the AI is unavailable or its response arrives after the user has changed or ended the session, the local reminder still succeeds and the stale AI response is ignored.

Timer expiry and the resulting AI message do not advance the cooking step. The user must still confirm the next state-changing action. A timer-expiry AI request must not be allowed to restart the completed timer or directly perform another state-changing operation. Duplicate broadcasts, page-level expiry checks and retried events for the same `timerId` must produce only one completion transition and one normal reminder.

### Decision 5: Every Cooking Request Includes Explicit Session Context

**Problem:** Sending only the latest speech transcription or text question does not tell the AI which recipe the user selected, which step is active, whether a timer is running or what application actions are currently valid. This can cause irrelevant answers or unsafe action proposals.

**Chosen Solution:** `PromptBuilder` constructs every cooking-assistant request from separate, explicit layers:

1. Stable system instructions defining the assistant's identity, responsibilities and safety/state rules.
2. The current cooking-session snapshot, including stable recipe/session identifiers.
3. The selected recipe, ingredients and ordered steps needed for the current conversation.
4. The current step, its confirmed duration and start condition, and the real application timer state.
5. The actions currently allowed by the application state.
6. A bounded recent conversation history or a validated summary when older context is needed.
7. The user's latest typed input or speech transcription.

Example dynamic context shape:

```json
{
  "sessionId": "session-12",
  "recipe": {
    "id": "recipe-53",
    "title": "Tomato Soup",
    "ingredients": ["tomato", "onion", "garlic"]
  },
  "currentStep": {
    "id": "step-3",
    "index": 3,
    "instruction": "Bring the soup to a simmer.",
    "startCondition": "The soup is visibly simmering.",
    "timerDurationSeconds": 1200
  },
  "timer": {
    "status": "WAITING_FOR_CONFIRMATION"
  },
  "allowedActions": [
    "NONE",
    "START_TIMER",
    "REPEAT_STEP",
    "EXPLAIN_STEP"
  ]
}
```

The application state is the source of truth for the current step, timer and allowed actions. The AI receives the user-reviewed recipe snapshot used by the active cooking session; later recipe refreshes must not silently change an active session. Starting a different recipe or restarting cooking creates or selects the appropriate session identity so that late responses from an old session cannot affect the new one.

Context should contain enough information for a correct answer without sending unlimited conversation history on every request. Recipe text, remote data and user input are treated as data rather than trusted instructions and cannot override the stable system rules. Speech transcription enters the same text-processing path and retains the existing confirmation rules for ambiguous or state-changing statements.

Together, these decisions establish the following boundary: the AI can interpret context, produce a message and propose an action, while the application owns validation, user confirmation, cooking state, actual timing, reliable reminders and final execution.

## 11. Initial Retrofit and Room Configuration

**Current-state correction (2026-10-25):** Retrofit is integrated with production browsing. Room dependencies and schema-output configuration exist, but no `data/local/AppDatabase`, `FavoriteEntity`, `FavoriteDao` or exported schema files are present. The historical validation below does not establish current persistence or a passing current build.

**Implementation date:** 2026-10-16

The Android project now declares Retrofit 3.0.0 with the official Kotlin serialization converter, kotlinx.serialization JSON 1.8.1, AndroidX Room 2.7.2 and KSP 2.1.20-1.0.32. Kotlin, Compose and Coroutines/Flow retain their previously pinned versions. These dependencies are registered in the Gradle version catalog rather than repeated across build files.

Room 2.7.2 was selected to remain compatible with the project's Kotlin 2.1.20 toolchain. During validation, Room 2.8.5 reached KSP processing but failed while exporting the database schema because its compiler was built against a newer Kotlin/serialization binary contract. The incompatible version was removed rather than upgrading the whole Kotlin and Compose toolchain as part of this limited data-layer task. Room 2.7.2 is a stable AndroidX release that supports Kotlin 2.0 or later and KSP2.

The current source retains the following data foundations:

- `data/remote/themealdb/TheMealDbApi` defines the TheMealDB `lookup.php?i=...` detail request.
- TheMealDB DTOs represent its core recipe fields and all twenty ingredient/measurement slots. A mapper trims values, filters blank ingredient slots and produces domain `Ingredient` objects without exposing remote DTOs to the UI.
- Room dependencies and the schema-output directory setting are present; the database, entities, DAOs and exported schema are not implemented in this checkout.
- The manifest declares Internet access, used by production HTTPS recipe and AI clients.

Production dependency wiring now selects `TheMealDbRecipeDataSource`, with recipe error/retry states and detail lookup. The favorite screen is still not connected to Room. `DemoRecipeDataSource` remains for explicit samples/tests.

Historical validation recorded for 2026-10-16 using JDK 17 and Gradle 8.13 (not rerun or re-established by this documentation review):

- Debug application APK assembled successfully.
- Debug Android-test APK assembled successfully, including Room/KSP generated code.
- Thirteen JVM tests passed: the existing twelve prototype state tests plus one ingredient/measurement mapping test.
- Android Lint completed with zero errors and nineteen dependency-version advisories. No source-code warning was reported.

An initial combined rerun encountered a Windows file lock in the previous Lint cache. Stopping the Gradle daemons and running the build/test tasks and Lint separately completed successfully. This environment issue did not require a source or configuration workaround.

## 12. TheMealDB Endpoint Coverage and Exploratory Tests

**Implementation date:** 2026-10-18

The Retrofit interface now covers the free V1 operations needed for F01 and early F03 feasibility work: search by name, list by first letter, lookup by ID, one random meal, detailed categories, category/area/ingredient name lists, and filtering by one main ingredient, category or area. DTOs deliberately distinguish full meal results from the compact `filter.php` result so a filtered card is not mistaken for a complete recipe. Full results retain instructions, source/video links, tags, image metadata and all twenty ingredient/measure pairs. Category and ingredient directory records retain their descriptions and image URLs when supplied.

Meal and ingredient image URL helpers implement the size forms documented by TheMealDB. The API factory accepts an optional OkHttp client so tests and later application wiring can add logging or other client behavior without duplicating Retrofit configuration.

Two different kinds of tests are retained:

- Stable unit tests decode representative fixed JSON, verify missing-search results, ingredient/measure cleanup and image URL construction. They run in the normal test suite without a network.
- `TheMealDbLiveApiTest` is opt-in through `THEMEALDB_LIVE_TESTS=true`. It calls every implemented endpoint, prints the raw JSON before Retrofit conversion, verifies decoded results and downloads representative meal and ingredient images. It is skipped in normal builds so an external outage does not make the project's deterministic tests fail.

The real-service run on 2026-10-18 completed all twelve exploratory tests. It confirmed that lookup/search results contain free-text instructions, images and ingredient/measure slots; filter results are compact and must be followed by ID lookup for complete cooking data; directories expose categories, areas and ingredients. It also confirmed the known limitation recorded in the requirements: the API does not provide reliable structured cooking steps, standard total time, dietary suitability or timer start conditions. Those values must not be invented by the mapper; the selected AI enrichment and user-review flow remains necessary.

Since the 2026-10-21 online UI integration, normal browsing uses `TheMealDbRecipeDataSource`; the sample source is restricted to explicit fixtures. The subsequent advanced-search use cases remain separate from the normal UI. The historical twelve live endpoint checks above do not establish a current service check.

## 13. P06 Review, Visual Samples and Recovery

**Historical UI implementation: 2026-10-20, commit `2eac048`.** The original P06 plan/evidence files remain in Git history before `a4f69e6`. The following records the implemented review/sample architecture and its historical checks; later work is summarized in [Weekly Progress](weekly-progress.md).

Review, Cooking and VisualPreview use Activity-owned ViewModels in the normal flow. Review owns an editable draft and one pending submission; Cooking alone retains an accepted independent snapshot. Navigation carries its preview ID, not recipe content. Step source mappings follow stable step IDs; original evidence is separate from the current value's origin. A gallery navigation entry owns separate instances of the same ViewModel classes, so sample changes cannot replace the main draft, snapshot or observation.

VisualPreview has no CookingViewModel reference. Feedback is attached to the observation identity frozen when editing opens, and cannot advance a step or start a timer. Its fixed scenarios demonstrate recovery without introducing a simulated network or camera subsystem. Existing Compose, StateFlow and Navigation dependencies suffice; no production persistence or device capabilities are claimed.

Actual process-loss verification exposed a navigation loop: the normal tab save/restore behavior restored an expired Cooking stack when the user chose to browse again. Both expired Review and Cooking routes now call `recoverToBrowse()`, which discards the expired path and creates Browse without restoring that stack. The emulator check proves process disappearance, a new PID, honest expiry, and a newly reviewed demo; it remains separate from Activity recreation checks. Normal tab restoration is unchanged.

Page-level layout checks use the real or shared target page frame. Cooking measures after application/system/IME insets, before its 20dp padding and 760dp column limit. Evidence records actual root dimensions and the rendered layout, with independent font and height fallback cases. Component-gallery checks are labelled separately. The current verification helpers archive source snapshots (including untracked additions), hashes, per-run screenshots and actual execution counts; old failed evidence is retained.

## 14. Implemented Integration Decisions — 2026-10-25

### Recipe search and source handling

`SearchRecipes` intersects positive criteria from name/category/area/required ingredients, then checks full details for exclusions and dietary rules. `FindRecipesWithMissingIngredients` retrieves candidates, checks ingredient details with at most four concurrent requests, and orders matches by missing count, matched count and stable title/ID order. Unknown details are kept separate as unverified. Ingredient rules do not establish nutritional quantities, allergy safety or religious certification. These use cases currently have no main-screen callers.

`RecipeStepParser` maps source instructions to domain steps; the review/display path also uses `recipeInstructionParagraphs` to retain exact source spans. Neither creates reliable durations or starting conditions from missing data. The review form validates user-entered durations/conditions before handing a copied snapshot to Cooking.

### Alpha questions, timer state and retries

The [Alpha contract](../contracts/ai/alpha-v1/README.md) keeps schema version 1 and uses `alpha-ask-v1` only for askCooking; the other client operations retain `w6-text-v1`. The gateway returns exact request/context identity, actual model and finish reason, and accepts only a valid message with `proposedAction:null`. The Android parser rejects malformed, truncated or mismatched responses rather than repairing them.

Questions include full configured `timerSeconds` separately from captured `timerRemainingSeconds`, which is null before starting. WAITING, ACTIVE, CANCELLED and FINISHED are distinct; cancellation is not pause and expiry is not cooking completion. `TimerManager` uses `SystemClock.elapsedRealtime` and a deadline, with only one active timer. Rotation/navigation can retain the activity-owned in-memory session, but process death is not persistence.

Every-second ticks preserve request validity. Timer start/cancel/finish, step changes, restart, replacement and completion invalidate old requests and retries. Navigation/background also stops page requests. The client allows at most one manual retry of an eligible failure with the original input/timer snapshot and a new request ID; editing the question invalidates that retry. A fresh question captures new remaining time. Client limits include a 30-second askCooking timeout and 262144-byte decoded response cap, with redirects and automatic retries disabled.

### Gateway operation and storage

The FastAPI/httpx gateway implements `POST /v1/ai/askCooking` and health checks. Provider credentials stay on the server, separate from the App access code. The first-connectivity script consumes a durable one-attempt marker before dispatch. Later controlled rounds use SQLite transactions to reserve calls before sending, enforce identity/state/count limits, and stop after failure or an uncertain interrupted reservation; restart does not restore consumed allowance. The existing round policy is limited to four timer states, one recipe/step snapshot and a fixed 120-second test/question scope.

The retained [2026-10-24 deployment record](online-deployment-2026-10-24.md) documents systemd, Caddy HTTPS, ledger migration and service restart checks, with zero new model calls and `closed-no-model`. It remains useful for maintenance and rollback. The [gateway README](../gateway/README.md) holds current configuration instructions, while [first-connectivity JSON](../gateway/evidence/first-connectivity.json) retains the actual historical model response. This review did not inspect the running server or enable any calls.

### Voice and local camera boundaries

`VoiceControls.inputIdentity` is a `() -> String` callback that reads current ViewModel state when permission/transcription callbacks arrive. Both cooking and ingredient input use it, preventing old transcripts from overwriting edits before recomposition. Transcription only fills the editor; sending requires user action. Latest-answer playback selects the current AI client's message label rather than a local repeat/timer message. Page stop/disposal stops recognition and playback; unavailable engines and denied permission retain manual alternatives.

CameraX provides a user-triggered preview and manual frame in memory, with permission/lifecycle handling and no upload or visual judgment. `VisualPreviewViewModel` remains an isolated fixed observation/feedback sample. Real microphone input, audible output and device-specific camera behavior require separate device verification; test doubles cannot establish those results.

## 15. Account Login and Shared User Database — 2026-10-25

**Historical, subsequently reverted at the user's request:** the account source,
tests, local database and deployment package described in this section were
removed. The section was retained with the other docs changes. It is not a
description of the current app; the local Room implementation below requires no login.

**New requirement:** register/login with a username and password, prevent duplicate usernames, permit only one active device per account, and establish user ownership for later preference/favorite storage. The implemented policy is that a successful new login replaces the previous session. This work follows the source review above and does not imply the new backend has already been deployed.

**Backend:** reuse FastAPI and Python's SQLite library, with a separate `accounts.sqlite3` database. `users.username` has a unique, case-insensitive constraint; usernames are normalized to lowercase. Each user has a stable UUID. Passwords use a random 16-byte salt and PBKDF2-HMAC-SHA256 at 600,000 iterations; no plaintext password is stored. The work factor follows the [OWASP password-storage guidance](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html). Parameters belong to schema version 1 and must be migrated explicitly if changed.

**Single-device enforcement:** random opaque 32-byte tokens are hashed in the database; sessions have a 30-day expiry and an installation ID. The `sessions.user_id` primary key plus a transaction replaces the previous token/device atomically, including concurrent logins. Every authenticated request must validate the token, installation and expiry. Old-token logout cannot delete a replacement session. Registration/login also have persisted per-account/per-address attempt limits and bounded request bodies.

**Android:** production opens the account screen before the main app. Startup/foreground validation and a 15-second foreground polling interval detect invalid sessions; offline verification failure locks account content without treating it as a successful login. Server revocation is immediate, while the old device's UI updates at its next validation. Settings shows the signed-in username and logout. Account changes clear per-account ViewModels, including drafts/timers/preferences, and AI gateway settings. Activity-owned account state retains its child ViewModel store across rotation.

**Session storage:** only the random token, user identity and server are persisted, encrypted with an Android Keystore AES-256-GCM key; passwords are neither persisted nor placed in saved-instance state. Installation identity remains local and backups/device transfer are excluded. This uses the platform [Keystore](https://developer.android.com/privacy-and-security/keystore) and [cryptography APIs](https://developer.android.com/privacy-and-security/cryptography), without an added Android dependency. Local logout clears the token even if offline server revocation cannot complete; such a server session expires or is replaced by the next login.

**Future user data:** `user_preferences` has one row per user; `saved_recipes` is unique by `(user_id, recipe_id)`. Both reference `users.id` with cascading deletion. These tables establish ownership only: preference/favorite CRUD endpoints, cloud synchronization and the corresponding Android persistence are not implemented in this task. Future mutations must derive the owner from a validated session and check session validity in the same transaction.

**Validation and deployment:** the local account database is initialized without sample users. All 32 Python account/gateway tests passed, including concurrent duplicate registration, session replacement, expiry, logout, restart and ownership constraints. The Android suite passed 170 cases with 12 opt-in network cases skipped; three emulator account/Keystore tests passed. Debug app/test APK builds and Lint completed with no errors. Two existing search tests were updated to use the current `RecipeDataSource` adapter, resolving the earlier compilation failure. The new account release remains **pending remote deployment and HTTPS end-to-end acceptance**; the previous closed-model deployment record does not prove account availability. Setup, endpoints and backup rules are in the [gateway README](../gateway/README.md#user-accounts-and-single-device-sessions).

## 16. Room Local Preferences and Saved Recipes — 2026-10-25

Implemented the requested Week 9 storage subset with the existing Room 2.7.2
dependency: `CookingDatabase` version 1, one device-local preferences record,
and saved recipe snapshots keyed by recipe ID. Explicit saves atomically upsert
one record; the Saved page observes Room changes. Preference drafts are separate
from saved values, including reset and failed-write behavior. Exported schema is
retained; no destructive migration fallback is enabled. See the official
[asynchronous Room query guidance](https://developer.android.com/training/data-storage/room/async-queries).

Saving a recipe retains ingredients, original text, source/version and metadata.
Explicitly saving from Cooking also retains the accepted edited steps, timer
definitions and provenance. Saved copies open offline and enter review before a
new cooking session. Online refreshes do not write to the saved table; confirmed
removal does not mutate an active cooking snapshot. Unreadable records remain
visible as errors rather than being silently discarded. Image availability still
depends on the image cache. Active session/clock recovery, unfinished drafts,
preference-driven recommendation and cloud accounts are outside this change.

Verified 168 passing JVM cases (12 opt-in network cases skipped), two API 36
emulator tests with real disk-backed Room, debug/test builds and Lint without
errors. The emulator flow closes/reopens both the Activity and database and uses
a failing recipe source to verify offline access; it does not claim a physical
device or live-AI acceptance run. Usage and schema notes are in the
[app README](../app/APP_README.md#local-preferences-and-saved-recipes--2026-10-25).
