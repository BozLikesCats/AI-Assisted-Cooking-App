# Technical Decisions

## Team Information

- **Group Number:** 26
- **Project Name:** AI-assisted Cooking App

## Initial UI implementation (2026-10-13)

On 2026-10-13, the user authorized implementation of Hu Zhuoxu's Week 06 UI tasks. A runnable native Android UI prototype now exists under the repository's `app/` directory. It uses original fixed recipe fixtures, preset responses and in-memory choices. Real recipe/LLM services, Room, speech and actual timers are not yet integrated.

The entries below retain the implementation decisions made at the stated dates. Current application behaviour and verification commands are in the [Android app guide](../app/APP_README.md).

## 1. Application Architecture

**Selected UI architecture:** Single-activity Compose UI, Navigation Compose, screen-specific ViewModels, immutable UiState and explicit UiEvent types, exposed through StateFlow and collected with lifecycle awareness.

**Reason:** Screens can be demonstrated independently of remote services, while data and AI integrations can replace clear boundaries. A single activity owns the prototype ViewModels, retaining choices during navigation and rotation.

- `ui/home`, `ui/recipe`, `ui/cooking`, `ui/preferences`, `ui/whatcanicook` contain screens and relevant state/event handling.
- `domain/model` contains minimal Recipe, Ingredient and Step contracts; `domain/repository/RecipeDataSource` is replaceable.
- `data/demo/DemoRecipeDataSource` supplies four original fixtures. Screens never perform HTTP calls.
- `ai`, `voice` and `util` retain documented integration boundaries; runtime implementations are pending.
- CookingViewModel models UI confirmations only. It does not replace the future production cooking state machine or schedule real alarms.
- The implementation references F01–F09 for UI/input/control behavior. F10 persistence remains planned.

## 2. Programming Language and Development Environment

### Programming Language

**Selection:** Kotlin, as specified in the project PDF.

**Reason:** Kotlin is the team's planned primary language for the Android application and is also used by the candidate recipe foundation. It will be used to implement the proposed recipe, speech, AI, storage, and cooking-control features.

### Development Tools

**Tools Used / Planned:**

| Tool | Planned Purpose | Status |
|---|---|---|
| Android Studio | Develop and build the Android application. | Installed locally; the Week 06 project builds using the versions below. |
| Git / GitHub | Version control, collaboration, progress tracking, and contribution records. | Used to inspect and maintain the working tree. No commit or push was performed by this implementation task. |

The package/application ID is `com.group26.aicooking`; minSdk is 26, compileSdk/targetSdk are 36. The Android project root is `app/`, with application module `app/app/`.

Pinned build choices: JDK 17, Gradle 8.13, AGP 8.11.1, Kotlin/Compose compiler plugin 2.1.20, Compose BOM 2025.04.01, Activity Compose 1.10.1, Lifecycle 2.9.0, Navigation Compose 2.9.0 and Coroutines 1.10.2. Exact dependencies are recorded in the version catalog. Newer-version lint advisories are retained; they are not build failures.

The generated Gradle Wrapper uses the official distribution URL. Its URL-validation probe failed on this machine, so generation used the installed Gradle distribution with URL validation disabled; actual project builds succeeded. Build/cache directories and machine-specific SDK paths are ignored. No machine-specific JDK path is committed.

Follow-up diagnosis on 2026-10-13: Android Studio had opened `Group_26/` as an ordinary Java module with no linked Gradle project, leaving Run unavailable. The correct project root is `Group_26/app/`; its ignored local IDE configuration now links Gradle and selects the installed JDK 17. The debug APK rebuilt successfully and a direct launch on the API 36 phone emulator returned `Status: ok`. The repository and app READMEs now explain the two directory levels and the import/sync steps.

References: [AGP compatibility](https://developer.android.com/build/releases/agp-8-11-0-release-notes), [Compose setup](https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler).

## 3. Data Storage Decisions

### Storage Technology

**Technology Used / Planned:** Room for local persistence.

**Reason for Selection:** The project PDF explicitly assigns Room to user preferences, saved recipes, and application data. Local persistence supports retaining these user choices between application sessions and reusing them in recipe discovery.

### Data Stored

| Data | Planned Use | Detail Still to Be Decided |
|---|---|---|
| User preferences | Cooking-time, flavor, dietary, and cuisine preferences used in filtering and recommendations. | Fields, permitted values, defaults, and update rules. |
| Saved recipes / favorites | Recipes selected for later access through the favorites interface. | Stored recipe fields and refresh behavior. |
| Relevant application data | Data needed to support the agreed recipe and cooking workflow. | Exact retention scope, including whether and how cooking-session state is persisted. |

The database schema and data-update behavior have not been finalized. Remote recipe information and locally saved information will be distinguished. User accounts, cloud synchronization, and complete offline AI operation are not part of the current outline.

## 4. External APIs and Services

| API / Service | Purpose | Link |
|---|---|---|
| TheMealDB API | Planned source of recipe information, ingredients, categories, cuisines, cooking instructions, and images. | [Service website](https://www.themealdb.com/) |
| Android Speech Recognition API | Convert spoken ingredient descriptions, questions, and progress reports to text. | [SpeechAndText reference repository](https://github.com/ndenicolais/SpeechAndText), supplied in the project PDF. |
| Android Text-to-Speech API | Read AI responses, cooking instructions, and timer reminders aloud. | [SpeechAndText reference repository](https://github.com/ndenicolais/SpeechAndText), supplied in the project PDF. |
| LLM API | Interpret questions and ingredient input, support recommendations, and explain cooking steps using recipe context. | Provider to be confirmed; [openai-kotlin](https://github.com/aallam/openai-kotlin) is the candidate client reference. |

### Justification

TheMealDB is the proposed recipe-data source for browsing, matching, recommendations, and the selected cooking instructions. The team must verify whether its data supports all proposed preference attributes and structured timer information before relying on those fields.

Speech recognition will let users provide input while cooking. TTS will deliver instructions and reminders audibly, supporting the project's aim of reducing repeated screen interaction. Text and button alternatives are part of the planned workflow.

The LLM API will support natural-language understanding and explanations tied to the selected recipe and current step. The app will remain responsible for cooking progress and actual countdowns. The LLM provider, model, access arrangement, service limits, and credential handling are still to be selected.

API failures, unavailable speech services, and missing data will need understandable feedback and appropriate fallback behavior. Those behaviors and the actual integration results will be documented during development.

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

AndroidX, Kotlin, Coroutines, Navigation and standard test libraries are declared in the Gradle version catalog. Dependency source/license references are collected in `app/THIRD_PARTY.md`. Retrofit and Room will be added with their actual integration tasks.

The planned additions to any suitable reused foundation are combined preference recommendations, ingredient matching, conversational ingredient input, contextual voice assistance, user-confirmed step control, recipe-based timers, and improvements to the connected UI workflow. Actual reused code, modifications, attribution, and validation results will be recorded when implemented.

## 6. AI Tools Usage

### Tool Used

Codex has been used to organize the supplied materials, populate documentation and implement the explicitly authorized Week 06 UI prototype. The app's planned LLM API is a separate runtime feature; its provider and model remain unconfirmed.

### Purpose

Assistance covers requirements extraction, planning, Android scaffolding, Compose components, state/event logic, tests, debugging and documentation. This is AI-assisted work prepared at Hu Zhuoxu's request, not evidence that every member has individually authored or reviewed the code.

### How It Was Used

The supplied materials were read and compared with the repository templates. Drafted content was checked against the project requirements, with unconfirmed choices and planned work identified explicitly. Markdown changes are reviewed through file readback and Git diff checks.

The generated implementation was compiled and linted, state behavior was unit-tested, and connected-device UI checks ran on existing phone/tablet emulators. Initial lint configuration problems and screenshot-export issues were corrected. Detailed outcomes and remaining limits are recorded in the Week 06 UI document. No real API, speech, persistent storage or background-timer capability is represented as tested. The teaching requirements remain that the team understands, tests, and validates generated or reused code and can explain the submitted implementation.

## 7. Important Technical Decisions

### Decision 1: Preserve Recipe and Step Context in Voice Guidance

**Status:** Planned behavior specified in the PDF and presentation.

**Problem:** A cooking assistant must answer questions about the dish and step the user is actually following, while allowing explanations and follow-up questions without losing progress.

**Chosen Solution:** Connect speech-to-text, intent processing, selected-recipe and current-step context, the LLM API, and TTS. Keep progress under application control. Support repeat, explain, previous-step, and confirmed next-step actions, with button alternatives.

**Reason:** This supports the project's proposed contribution of contextual cooking dialogue and a connected flow from recipe selection to practical cooking assistance.

### Decision 2: Start Timers Only After User Confirmation

**Status:** Planned behavior explicitly specified in the project PDF.

**Problem:** Reading an instruction does not mean the user has completed its prerequisite action. Starting a countdown too early or advancing after a reminder could lose track of actual cooking progress.

**Chosen Solution:** Start a recipe-based timer only after the user confirms the relevant starting condition. Let the app run the countdown, then speak the reminder and next instruction when it finishes. Keep step progression subject to user confirmation. Questions and repeated instructions must not change the current step.

**Reason:** The timing and step state should follow the user's actual progress. The presentation's five-minute simmering example illustrates this rule; its duration is specific to that example recipe.

### Decisions Still Pending

- Production data/AI repository implementations and the shared cooking state machine; the UI architecture and build versions are already selected.
- Evaluation of candidate repositories and permission to reuse their code or assets.
- LLM provider, model, access design, and credential protection.
- Implementation of AI recipe enrichment with provenance, estimated/unknown values, user review and cooking snapshots. This strategy has been selected, but is not yet connected.
- Database schema, retained application data, and update rules.
- English-first, button-triggered speech implementation, engine availability and failure handling.
- Implementing one active timer with background/lock-screen speech, persisted session state, permissions and real-device verification; forced-stop/reboot recovery is outside this iteration.

## 8. Security and Privacy Considerations

The following requirements come from the teaching materials and will guide implementation:

| Area | Planned Approach | Status |
|---|---|---|
| User data | Store only information needed for the agreed features and define access, retention, and update behavior. | Preferences and saved recipes are planned; detailed rules remain to be designed. |
| Authentication | Introduce account handling only if it becomes part of an agreed requirement. If passwords are introduced, they must not be stored as plain text. | Registration and login are not specified in the current outline. |
| Permissions | Request permissions appropriate to the selected features, explain their purpose, and handle denial with relevant alternative controls. | Exact permissions and runtime behavior remain to be defined. |
| API credentials | Protect private credentials and exclude secrets from the repository, shared documentation, and submission materials. | The API access and credential-handling design is pending. |
| External data transfer | Consider what recipe, preference, and conversation data must be sent to services, use secure transmission, and avoid exposing unnecessary personal information. | Service selection and data-handling details remain to be evaluated. |
| Validation | Check error handling, permission behavior, persistence, and service interactions as they are implemented. | Build/lint, unit and emulator UI checks are recorded; these are not a security audit or validation of unimplemented services. |

## 9. Future Improvements

No implemented feature has yet been recorded as omitted because of time limits, while the implementation remains at the Week 06 UI stage.

The presentation identifies missing-ingredient details as an optional enhancement to meal suggestions. Its scope can be considered after the core recommendation and cooking-assistance workflow is established.

Further improvements should be recorded from actual testing and feedback, with a clear reason for deferral. The core features already promised in the outline remain planned scope and should not be relabeled as optional improvements without an explicit project change.

## Source References

- `Project_Overview.pdf`, pages 1–3: candidate foundation, planned contributions, cooking-control rules, APIs, tools, and planning stage.
- `Outline.pptx`, slides 6–11: candidate components, data and voice workflows, timer example, and UI prototypes.
- Teacher's four-aspect requirements, particularly external-service handling, data storage, privacy, and AI-assisted development.
- The development status confirmed on 2026-10-13 and the documentation work performed in this chat.

Product scope and source references are recorded in [Project Outline](project-outline.md).

## 10. AI Action, Timer Event and Cooking Context Design

**Decision date:** 2026-10-15

**Status:** Design confirmed by the user; implementation and service-specific validation remain pending.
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

**Current-state correction (2026-10-20):** the present checkout has Retrofit definitions and declared Room dependencies, but no `data/local/AppDatabase`, `FavoriteEntity`, `FavoriteDao` or exported schema files were found. The historical statements below are not evidence that those structures exist now. This UI task does not recreate the data owner's storage module.

**Implementation date:** 2026-10-16

The Android project now declares Retrofit 3.0.0 with the official Kotlin serialization converter, kotlinx.serialization JSON 1.8.1, AndroidX Room 2.7.2 and KSP 2.1.20-1.0.32. Kotlin, Compose and Coroutines/Flow retain their previously pinned versions. These dependencies are registered in the Gradle version catalog rather than repeated across build files.

Room 2.7.2 was selected to remain compatible with the project's Kotlin 2.1.20 toolchain. During validation, Room 2.8.5 reached KSP processing but failed while exporting the database schema because its compiler was built against a newer Kotlin/serialization binary contract. The incompatible version was removed rather than upgrading the whole Kotlin and Compose toolchain as part of this limited data-layer task. Room 2.7.2 is a stable AndroidX release that supports Kotlin 2.0 or later and KSP2.

The following reusable minimum structures now exist:

- `data/remote/themealdb/TheMealDbApi` defines the TheMealDB `lookup.php?i=...` detail request.
- TheMealDB DTOs represent its core recipe fields and all twenty ingredient/measurement slots. A mapper trims values, filters blank ingredient slots and produces domain `Ingredient` objects without exposing remote DTOs to the UI.
- `data/local/AppDatabase`, `FavoriteEntity` and `FavoriteDao` define the first Room schema for persistent favorites. DAO reads use Flow and writes use suspend functions.
- Room schema version 1 is exported under the application module's `schemas` directory for later migration verification.
- The manifest declares Internet access for future HTTPS API calls.

These are data-layer foundations only. The UI still uses `DemoRecipeDataSource`; no live TheMealDB request is made by the application, no favorite screen is connected to Room, and no production repository or dependency-injection wiring has been added. A later integration task must add error mapping, repository boundaries, real endpoint verification and UI state handling before those features are reported as complete.

Validation completed on 2026-10-16 using JDK 17 and Gradle 8.13:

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

The current UI still uses `DemoRecipeDataSource`. This endpoint work validates and exposes the remote data only; repository error handling, domain mapping and UI integration remain separate tasks.

## 13. P06 Review, Visual Samples and Recovery

**Implementation in progress: 2026-10-20.** The approved W6 plan governed the UI prototype. This historical entry does not establish completion or acceptance of the current application.

Review, Cooking and VisualPreview use Activity-owned ViewModels in the normal flow. Review owns an editable draft and one pending submission; Cooking alone retains an accepted independent snapshot. Navigation carries its preview ID, not recipe content. Step source mappings follow stable step IDs; original evidence is separate from the current value's origin. A gallery navigation entry owns separate instances of the same ViewModel classes, so sample changes cannot replace the main draft, snapshot or observation.

VisualPreview has no CookingViewModel reference. Feedback is attached to the observation identity frozen when editing opens, and cannot advance a step or start a timer. Its fixed scenarios demonstrate recovery without introducing a simulated network or camera subsystem. Existing Compose, StateFlow and Navigation dependencies suffice; no production persistence or device capabilities are claimed.

Actual process-loss verification exposed a navigation loop: the normal tab save/restore behavior restored an expired Cooking stack when the user chose to browse again. Both expired Review and Cooking routes now call `recoverToBrowse()`, which discards the expired path and creates Browse without restoring that stack. The emulator check proves process disappearance, a new PID, honest expiry, and a newly reviewed demo; it remains separate from Activity recreation checks. Normal tab restoration is unchanged.

Page-level layout checks use the real or shared target page frame. Cooking measures after application/system/IME insets, before its 20dp padding and 760dp column limit. Evidence records actual root dimensions and the rendered layout, with independent font and height fallback cases. Component-gallery checks are labelled separately. The current verification helpers archive source snapshots (including untracked additions), hashes, per-run screenshots and actual execution counts; old failed evidence is retained.


## Preference persistence integration (2026-10-30)

The Preferences page now receives an explicit `UserPreferencesRepository`. Production creates the existing Room repository with application context; fixed dependencies and isolated scenarios receive separate memory repositories. The database remains version 1 and existing favourites are unaffected.

The Activity-owned preferences ViewModel reads once. The app defers recipe ViewModel creation until that read succeeds, seeding Browse and Ingredients with the restored choices. Failed reads offer explicit retry without resetting data or querying with defaults. The page is the sole production preferences writer; this phase does not add cross-process live synchronization.

Edits and Clear selections change only a draft. Save disables edits, performs one asynchronous upsert and publishes the new applied preferences only after success. Failed saves preserve the draft and prior applied value. Saving merges the four page fields into the loaded object, retaining other existing fields and avoiding derived query rules. Unsaved drafts survive navigation and recreation, while a new process restores only committed data.

This change does not implement favourites UI, new recommendation rules/data, AI extraction or recommendation, cooking-session recovery, or persistent API credentials. Verification is recorded separately in the stage-one preference persistence record.


## Preference data coverage expansion (2026-10-30)

The existing source-bound fact table now covers 20 recipes (the original five plus 15 additions): 17 publisher total times, eight complete per-serving nutrition records and five explicit flavour records. Source review records correspondences and withheld fields; similar names or cooking methods alone do not establish matching nutritional amounts. Timing retains the publisher's stated starting conditions, including cooked chicken or cooked leftovers where required.

The fingerprint algorithm and adapter paths are unchanged. New facts are only attached after full-detail identity/content verification. Supplement version 2026-10-30.1 invalidates older supplemental facts without rewriting Room data or changing snapshot decoding. Filter thresholds, ordering, query limits and saved-preference propagation are unchanged.

Exact reviewed ingredient names extend the existing classifier. Pasta names retain possible egg content; ambiguous carriers/mixtures remain unverified. Halal-friendly remains a limited ingredient rule, not a certification. The source list includes Indian while its filter currently returns no candidates; no alternate area mapping is introduced.

The 20-record JSON fixture is shared with instrumented test assets, not the production APK. The separate RECIPE_COVERAGE_LIVE_TESTS gate controls a serial 28-request acceptance run with a hard cap of 32 and cached-detail reuse. The existing combined suite retains its own 12-request limit. Coverage evidence, explicit gaps and actual verification results are recorded in the stage-two preference coverage record.
