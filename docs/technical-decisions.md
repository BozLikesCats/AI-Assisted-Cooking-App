# Technical Decisions

## Project and Current Baseline

- **Group:** 26
- **Application:** AI-Assisted Cooking
- **Last reviewed:** 2026-11-08
- **Source baseline:** `436b6b3`, with the documentation reconciliation in this revision. Application behaviour is distinguished from proposed extensions below.

This document records current choices, their reasons and their limits. Earlier plans are summarized under Decision History rather than presented as current implementation. Product scope is in [Project Outline](project-outline.md); dated results and remaining work are in [Weekly Progress](weekly-progress.md).

## 1. Architecture and Dependency Boundaries

**Decision:** Keep a single-activity Kotlin/Compose application with Navigation Compose, screen ViewModels, immutable UI state, explicit events and lifecycle-aware StateFlow collection.

**Reason:** Recipe discovery, storage, AI and device operations have different failure/lifecycle behaviour. Explicit boundaries allow each to be tested without making a screen depend on a live provider.

The production composition root is [AppDependencies](../app/app/src/main/java/com/group26/aicooking/AppDependencies.kt). It selects:

- `CatalogRecipeDataSource` for the packaged recipe catalogue.
- `DirectModelAiClient` with shared in-memory `ModelApiSettings`.
- Room repositories for preferences, favorites and Shopping.
- Native Android voice and camera controllers.

Fixed dependencies use demo recipes, synthetic AI responses, memory stores and device substitutes. `IsolatedTestRunner` installs these before an Activity starts. The developer gallery is a separate demonstration context; success there is not evidence that a real model, microphone or camera analysis works.

ViewModels coordinate screen state and asynchronous work. Cooking state and timer rules remain application-owned; neither a Compose screen nor an AI answer is an independent authority for advancing a recipe.

The three candidate repositories in the Alpha report are learning/design references: Food-Recipes-App informed browsing/search/details/saving, SpeechAndText informed native speech integration, and openai-kotlin informed asynchronous API-client organisation. Their source code and assets were not integrated according to the project's attribution record. The Model Studio client is independently implemented; openai-kotlin is not a Gradle dependency. TheMealDB supplies recipe content, not the application's codebase.

## 2. Recipe Catalogue, Metadata and Matching

**Decision:** Search a dated local catalogue rather than depend on a live recipe lookup for each normal search.

**Reason:** Local search is predictable and available without a network. The tradeoff is that new or changed upstream recipes require an explicit snapshot update.

The production resource is `app/app/src/main/resources/themealdb/catalog.json`: 793 TheMealDB records captured on 2026-10-30. Original instructions, ingredient rows and source/image URLs are preserved. Image binaries are not bundled. Recheck catalogue reevaluates the saved snapshot; it does not refresh TheMealDB.

The source supports 64 cuisine choices. Time, flavour and difficulty enrichment is distinct from publisher-verified facts. The verified fact table covers 20 recipes, including 17 total times, eight complete per-serving nutrition records and five explicit flavour records. Content fingerprints prevent facts being attached to a changed recipe merely because its ID matches.

The domain query can combine areas, required/excluded ingredients and 11 rule-based special requirements, intersecting single-condition candidates where needed. The Alpha interface exposes only some query options. Ingredient results are ranked first by missing-name count; this does not establish available quantities or nutritional suitability.

Filtering follows the stored choices:

- Selected cuisines and difficulty levels each match any selected value.
- A recipe must satisfy at least one selected flavour and all selected dietary requirements.
- Missing nutrition and ambiguous ingredients remain unverified. Halal-friendly is a limited ingredient rule, not a certification.
- Ingredients matching compares names and reviewed aliases, not available quantities; results retain available/missing ingredient information.
- Full catalogue evaluation proceeds in batches of 20 without the legacy first-60 limit.

For an intentional catalogue update, run from `app/` with a new output directory:

```powershell
.\tools\fetch_recipe_catalog.ps1 -OutputDirectory '.\app\build\reports\catalog-enrichment-YYYYMMDD'
node .\tools\package_recipe_catalog.cjs .\app\build\reports\catalog-enrichment-YYYYMMDD
.\gradlew.bat :app:testDebugUnitTest --tests "*CatalogRecipeDataSourceTest"
```

Review the changed snapshot, source facts and generated report before adopting it. Update catalogue expectations and dates deliberately if the catalogue changes. The current attribute export is under `app/app/build/reports/catalog-enrichment-20261030/attributes.json`; generated reports are not duplicated in docs.

### Startup Recipe Selection

**Decision:** Offer one randomly selected local recipe at launch using time and recipe categories/tags, independently of saved preferences and AI.

**Reason:** This gives users a quick entry into a recipe without requiring model configuration or a live search. It is a simple discovery shortcut, not a personalised dietary recommendation.

| Local time | Candidate rule |
| --- | --- |
| 06:00-09:59 | Category or tag is Breakfast. |
| 00:00-05:59, 15:00-16:59, 21:00-23:59 | Category is Dessert, or tags include Dessert / the catalogue's historical spelling Desert. |
| Other hours | Exclude breakfast recipes; desserts are not additionally excluded. |

[StartupRecommendationViewModel](../app/app/src/main/java/com/group26/aicooking/ui/startup/StartupRecommendationViewModel.kt) captures the launch time, deduplicates by recipe ID, filters the candidates and selects one with `randomOrNull`. If no candidate is available or loading fails, the suggestion ends without inventing a fallback recipe. Loading happens once after preference loading succeeds, but does not use the preference values. Rotation retains the Activity-owned ViewModel; repeated resumes do not rerun selection. Users may open the recipe or dismiss the suggestion, and consumption before navigation prevents duplicate opening.

## 3. Persistence and Recovery

**Decision:** Use Room v3 for user-owned persistent data, while keeping the active cooking session and temporary credentials in memory.

**Reason:** Preferences, favorite snapshots and Shopping should survive normal relaunches. Restoring an active cooking process requires stronger rules than restoring a screen and is not silently approximated.

| Data | Retention and update behaviour |
| --- | --- |
| Preferences | Load before recipe queries. Failed reads offer retry without substituting defaults. Save publishes applied choices only after a successful write; failed writes retain the draft. |
| Favorites | Persist complete original snapshots and source metadata. Removal/undo preserves saved identity and timestamp; remote recipe changes do not silently replace the stored recipe. |
| Shopping | Persist groups and source entries, amounts, edits and purchased state. Transactional writes and identity-based duplicate handling protect the list during retries. |
| Reviewed/preparation/cooking state | Activity-owned memory; relevant state can survive Activity recreation. Process loss requires honest recovery/reselection rather than assuming the cooking session survived. |
| Model configuration | Process memory only; a new process requires a new configuration. No persistent API-key store is implemented. |

[AppDatabase](../app/app/src/main/java/com/group26/aicooking/data/local/AppDatabase.kt) exports its schemas. Migration 1→2 adds difficulty selections; 2→3 adds Shopping groups/entries and their relation. Existing preferences and favorite snapshots must be retained during upgrades. Database reopen/migration tests are distinct from a real Android process-death test.

No account system or cloud synchronization is implemented. Android backup is disabled in the manifest.

## 4. Recipe Review, Preparation and Shopping

**Decision:** Freeze a reviewed submission before preparation and cooking, preserving the original recipe separately.

**Reason:** User edits, later AI responses or changed search results must not silently alter an already accepted cooking snapshot.

The main flow is Recipe details → Recipe check → Preparation checklist → Cooking. Preparation initially lists the reviewed ingredient rows and amounts. Entering it does not cancel the old cooking timer or replace its accepted session.

The optional `prepareChecklist` operation uses prompt version `prep-checklist-v1`. Input contains the recipe title, identified ingredient rows, reviewed steps and submission/version identity. Removed steps, unrelated chat history and Shopping contents are not included.

Output contains only `tasks`, with up to 30 suggestions. Each task has a group, an allowed action, text, ingredient references and exact quotes from supplied steps. Allowed actions are WASH, PEEL, CUT, GRATE, MEASURE and READY_TOOL. Tool tasks belong to EQUIPMENT; other actions belong to PREPARATION and reference ingredients. The prompt excludes cooking/heating and waiting instructions; structural validation does not prove every suggestion is semantically correct, so the checklist remains editable.

Requests are tied to the reviewed snapshot and configuration revision. A snapshot gets one automatic attempt and at most one explicit reissue; local configuration rejection does not consume a send. Late results must not overwrite the user's checks and edits. Starting cooking cancels pending preparation work; incomplete checks require confirmation.

Selected missing ingredients can be added to Shopping. Existing/checked ingredients cannot be selected through that flow. Source-row identities preserve same-name rows and original quantities; repeated additions do not reset user edits or duplicate the same recipe requirement.

## 5. Direct AI Connection and Credentials

**Decision:** The Android app calls the official Beijing Model Studio Chat Completions endpoint directly using a temporary key. The historical Python gateway is not on the production request path.

**Reason:** This removes the self-hosted gateway from the current app setup. It also makes temporary credential entry, expiry and provider availability visible responsibilities of the client.

Settings contains the official HTTPS base URL, model, temporary `st-` key and `expires_at` in Unix seconds. The code defaults to `qwen3.8-flash`; account access and model availability are not established by that default. The client accepts the standard Beijing endpoint or the supported official workspace hostname pattern.

Validation requires a nonempty printable ASCII temporary key and expiry in the next 30 minutes. Saving validates format, not connectivity. Credentials remain in memory, are masked in display/log representations, and are not renewed automatically. Permanent keys stay outside the app and repository.

The `askCooking` prompt version is `alpha-direct-ask-v1`. A request captures the recipe/source, current step, session/context identity, timer snapshot and the latest six messages. The model returns a concise English answer in a strict JSON object containing `message` and `proposedAction:null`.

The current cooking UI keeps at most 20 messages and sends up to six prior messages per request. Confirming next/previous clears that message list in [CookingViewModel](../app/app/src/main/java/com/group26/aicooking/ui/cooking/CookingViewModel.kt). Recent-turn context therefore exists within a step, but session-long conversational continuity across steps is not implemented. The plan in section 11 addresses this explicit gap; the existing history field is not evidence of complete session memory.

**Superseded design:** The 2026-10-15 proposal allowed AI suggestions such as START_TIMER/NEXT_STEP. The current direct client rejects non-null actions. Local command parsing and explicit UI/voice confirmation govern progress instead.

Transport and state boundaries include:

- A maximum 30-second deadline and 256 KiB request/response bounds; oversized data is rejected rather than silently truncated.
- No automatic retries, redirects or HTTP replay; one-shot POST bodies also prevent the 503/Retry-After replay case.
- At most one eligible manual question retry with its original input/timer snapshot.
- Configuration, page, session and step changes invalidate stale results. Natural timer ticks do not change the captured request identity.
- Strict parsing of finish status, content and reported usage. Missing usage stays unknown; provider errors and credentials are not shown verbatim.
- A warning that usage may have occurred after dispatch even if a request fails or is cancelled.

The direct client implements cooking questions and preparation suggestions. `extractIngredients` and `prepareRecipe` still fail locally as unavailable; they do not return synthetic production answers. See the [direct contract](../contracts/ai/alpha-direct-v1/README.md) and client implementation for the precise wire format.

## 6. Voice, Confirmation and Timers

**Decision:** Keep local voice intents and application-controlled confirmation separate from model-generated answers.

Native Android speech recognition and TTS are connected through voice controllers. A valid final utterance is consumed once. Local intents include Next step, Previous step, I'm done and Repeat this step; Explain this step and questions use the configured AI path. Step-changing intents require confirmation. Recording, playback and pending callbacks are invalidated when their session or lifecycle context is no longer valid.

Accepted voice-question answers can be spoken once. Typed questions and Explain step answers remain available for manual playback. Buttons and text remain the fallback when permission, recognition, playback or provider calls fail. Device-substitute tests do not establish real ASR/TTS quality.

**Timer implementation:** `TimerManager` uses a coroutine scope and `SystemClock.elapsedRealtime` to track one active countdown. Confirmation supplies the reviewed duration/start condition. Duplicate confirmation cannot create multiple timers. Completion updates local timer/chat state without advancing the step.

The current timer does not schedule AlarmManager alarms, a foreground service or persistent notifications. It does not implement the earlier proposal for persisted TIMER_EXPIRED events, guaranteed lock-screen speech, automatic expiry-to-model requests, reboot recovery or process-death restoration. Speech support elsewhere in the app must not be presented as proof of background timer announcements.

## 7. UI, Brand and Device Boundaries

The Compose theme uses pale yellow fills with dark text: primary container `#FFF0B8`, background `#FFFBEB` and main foreground `#342E1F`. The app name is AI-Assisted Cooking and the selected chef-hat artwork is used for launcher/app identity. Difficulty badges retain their separate light-green, green, yellow and red colours and text labels.

Browse, Ingredients, Saved and Shopping are the main tabs. Shared review/details components retain access to original source information. Error states offer explicit recovery rather than replacing failed services with misleading successful results.

Responsive layouts account for screen size, font scale and keyboard visibility. Accessibility remains a validation activity, not a completed certification. Camera capture is implemented; the isolated VisualPreview samples are fixed demonstrations, not real image/video interpretation.

English and Chinese resource entries were expanded through `436b6b3` on 7 November. Many visible strings and the current English recognition/model-answer policy still need coordinated wiring. Resource additions alone do not establish a fully bilingual application. Voice input currently starts through the microphone controls; wake-word activation remains planned.

## 8. Build and Dependency Decisions

| Component | Current declaration / observation |
| --- | --- |
| Android / JVM | minSdk 26; compile/targetSdk 36; JDK 17; Gradle 8.13; AGP 8.11.1 |
| Kotlin / UI | Kotlin 2.1.20; Compose BOM 2025.04.01; Activity 1.10.1; Lifecycle/Navigation 2.9.0 |
| Data / network | Coroutines 1.10.2; Retrofit 3.0.0; kotlinx.serialization 1.8.1; Coil 3.2.0 |
| Device integration | CameraX 1.5.3 and native Android speech/TTS |
| Room processing | Compiler and Gradle plugin declared at 2.7.2; KSP 2.1.20-1.0.32 |
| Room runtime | Runtime/KTX resolve to 2.8.5 on debugRuntimeClasspath, checked on 2026-11-05 |

The version catalogue declares both `room = 2.7.2` and `roomKtx = 2.8.5`, and the application references both KTX aliases. Gradle conflict resolution selects runtime/KTX 2.8.5. The old statement that 2.8.5 was entirely removed is therefore no longer accurate. The earlier schema-processor compatibility failure remains historical; dependency alignment needs a separate code review before any upgrade or removal. This documentation revision does not change dependencies.

To reproduce the read-only dependency check, run from `app/`:

```powershell
.\gradlew.bat --offline :app:dependencyInsight --dependency androidx.room --configuration debugRuntimeClasspath
```

Versions and declarations live in [the version catalogue](../app/gradle/libs.versions.toml) and [module configuration](../app/app/build.gradle.kts). Existing attribution is in [THIRD_PARTY.md](../app/THIRD_PARTY.md); dependency/data/asset notices should be reconciled with the actual final distribution.

## 9. AI-Assisted Development and Review

Codex has supported requirements analysis, documentation, scaffolding, UI/state work, integration, debugging, tests and asset selection. The recent assistance is broader than the initial Week 06 prototype and must not be described as only that first task.

The team's maintenance summary, supplied for the 8 November contribution update, lists refactoring code, optimising structure, correcting syntax and removing redundant parts. These maintenance activities are recorded alongside the broader development assistance above. [Individual Contributions and Learning](../CONTRIBUTION.md) selects four commit-supported contribution areas and four code-review areas per member; equal summary length does not allocate equal effort or certify reviews were completed.

AI assistance does not establish each member's authorship, understanding or review. Members must verify their contribution records, explain relevant code and demonstrate failure handling. Repository traces and recorded checks support that review; they do not replace it. The candidate application repositories remain references rather than integrated source code according to the existing attribution record.

## 10. Validation and Known Limitations

The retained suite has 15 of the former 76 automated test files: 11 JVM and four device files. Shared runners/actions/fixtures are excluded from the count. It prioritizes model boundaries, recipe/preference logic, preparation, favorites/Shopping, timers, main UI flows and Room integrity. Reducing the suite reduces regression coverage.

The latest recorded cleanup validation on 2026-11-05 reports:

- 116 JVM tests passed, with no failures or skips.
- Debug application and test APKs built; Lint completed with no errors, with warnings still present.
- Across the original device run and targeted reruns: 61 distinct device cases passed, one failed and one opt-in case was skipped.
- `PrototypeUiTest#preferencesIngredientsAndErrorRecovery` still times out waiting for Browse after returning from Ingredients.
- `onlineRecipesSearchCategoryDetailsAndCooking` is the remaining opt-in device case and was not executed against the real service.
- An earlier visual-feedback test locator was corrected; its targeted rerun passed. A stalled run was interrupted, so these are aggregate final outcomes, not a claim that one full run passed.

Commands, evidence locations and the proposed follow-up are in [Weekly Progress](weekly-progress.md) and the [app guide](../app/APP_README.md). Real microphone/TTS, provider availability and reliable background delivery remain separate acceptance questions.

On 8 November, a fresh JDK 17 offline check of `436b6b3` passed `testDebugUnitTest`, `assembleDebug`, `assembleDebugAndroidTest` and `lintDebug`. Fresh XML reports contain 116 tests in 11 classes, with zero failures/errors/skips. Lint contains zero errors, 572 warnings and two hints. Instrumented tests were built but not run, so the historical navigation failure is not marked resolved. No live-model calls were made. See [the dated progress entry](weekly-progress.md#current-validation) for the command and output locations.

The old `repository-cleanup-20261105` report folder is absent in this checkout. Before the rerun, the unit-test directory contained stale results for retired classes; those files must not be combined into a new validation claim. The earlier device counts above remain recorded historical outcomes, not a newly reproduced full-suite result.

## 11. Agreed Development Plan

The final Alpha report, updated presentation and team directions reviewed on 8 November establish the following plan. All entries in this section are proposed work, not newly completed code. The report's first priority is cooking-session conversation memory; slide order in a workstream overview does not change that priority.

### First Priority Cooking Session Memory

**Decision:** Extend the existing cooking-session state to retain relevant user questions, accepted answers and user-confirmed adjustments across step changes. Keep different recipe sessions separate.

**Reason:** Clearing all messages on a step transition prevents follow-up questions from referring to earlier explanations. Keeping the current-step context and request invalidation rules separate from retained conversational history supports continuity without accepting an answer for an outdated step.

The proposed implementation should use the existing session identity rather than introduce an unrelated account or cloud-memory service. It should retain bounded session history, choose relevant context for each request, and clear or isolate history when a session is replaced or restarted. The current six-message wire limit and request-size limits remain in force until an explicit contract change is reviewed. Persistence across process death is a separate recovery task, not a promised side effect of in-memory conversation memory. Model replies must continue to return no executable step/timer actions.

Acceptance requires multi-turn scenarios that refer back to an earlier answer after next/previous, retain a confirmed user adjustment, reject a delayed reply after context changes, and switch between recipe sessions without leaking the earlier conversation. A new session must start with its own context; a successful single question is insufficient evidence of continuity.

### Remaining Work and Acceptance

| Workstream | Agreed direction | Evidence required before calling it complete |
| --- | --- | --- |
| AI connection and core reliability | Improve configuration/connection feedback, expired-credential/network errors and real-model/device use. Investigate the navigation timeout and review Room version alignment. | Actual failure/retry/device outcomes, a passing rerun of the affected navigation flow, and relevant dependency/build/storage checks. |
| Preparation and Shopping | Combine reviewed ingredients with user-confirmed readiness; improve optional AI tasks and missing-item handoff. | Readiness is confirmed by the user, unfinished work stays visible, and repeated additions preserve Shopping edits. AI suggestions do not verify physical supplies. |
| Natural-language ingredients and recipe drafts | Convert ingredient text into an editable list and organise original instructions into reviewed draft steps. These production operations currently return unavailable. | Real-model scenarios, editable results, preserved source instructions and explicit approval before applying a draft. |
| Serving-size conversion | Scale identifiable ingredient quantities for the selected servings and connect results to Shopping. | Numeric/unit cases, unchanged vague amounts, and separate treatment of cooking time. |
| Personal recipe variants | Save user-edited ingredients, quantities and steps as a reusable personal version. | Original source/provenance stays available and the saved version can be reopened without altering the original recipe. Current working-step drafts and favorite snapshots do not provide this feature. |
| Weekly meal planning | Plan breakfast, lunch and dinner by date, then generate Shopping requirements for selected dates. | Date/meal edits and supported quantity aggregation are reproducible; incompatible or vague units are not silently summed. |
| Ingredient substitutions | Offer supported alternatives with applicable situations, quantities and flavour effects. | Explain the basis and uncertainty, retain the original ingredient and require user confirmation. |
| UI and bilingual interaction | Improve navigation, controls, text size and screen adaptation; align Chinese/English UI, recognition, TTS and AI answers. | Language-switching/layout and actual voice/model scenarios agree on recipe terms. String-resource coverage alone is insufficient. |
| Timer reminders and recovery | Add alerts, sound/vibration for background and lock-screen use; restore appropriate step/checklist/timer state after reopening or process loss. | Device tests for foreground/background/lock screen/restart and explicit expired/cancelled/recovered states. No automatic recipe advancement is implied. |
| Ingredient photos and visual cooking advice | Later connect captured images to visual AI, first for ingredient candidates and then current-step suggestions. | Varied food/lighting cases, correction of uncertain names, controlled image sharing and user approval. Existing camera capture and fixed examples are not recognition evidence. |
| Wake-word interaction | Later allow a wake word to start voice input so users can ask cooking questions without touching the screen. | False-trigger, microphone-permission and operating-state checks, with manual controls and step confirmation retained. Current microphone input is not wake-word detection. |

Existing data, AI/voice and UI responsibilities remain as recorded in [Team Members](team-members.md). Detailed task ownership and release dates require team agreement; this documentation update does not assign new personal contributions or assert teaching-team approval of every extension.

## 12. Decision History

### Historical local W6 implementation note

**W6 AI/device note, 2026-10-21:** Earlier local notes described a configurable HTTPS client, ingredient extraction/review/Q&A integration and foreground voice/camera adapters associated with Cao Xiang's AI/device work. The separate execution-note files are no longer in this repository, so they are not linked as current evidence. The [W6 draft contract](../contracts/ai/w6-v0/README.md) is retained as history; current production operations and their limits are described in sections 4-6 and the [direct contract](../contracts/ai/alpha-direct-v1/README.md). Fixed demonstrations and earlier plans do not establish real-model/device acceptance or implementation of the currently unavailable ingredient/draft operations.

| Period | Decision / historical assumption | Current disposition |
| --- | --- | --- |
| 2026-10-13 | Compose prototype with fixed recipes and in-memory choices. | Retained for isolated demos; replaced by production catalogue, Room and native/AI dependencies in normal use. |
| 2026-10-15 | AI-proposed operations, persisted expiry events and a larger orchestration design. | Non-null model actions are rejected. Persistent background timer/event work remains unimplemented. |
| 2026-10-16 to 2026-10-20 | Retrofit/Room setup and an early checkout where database classes were absent. | Database classes and schemas now exist; the old “missing database” observation does not describe this checkout. |
| 2026-10-23 to 2026-10-24 | Historical Python gateway and deployment workflow. | Preserved under gateway for history/maintenance; production Android AI uses direct requests. |
| 2026-10-28 to 2026-10-31 | Direct AI, voice interaction, persistence, catalogue enrichment and preference integration. | Current production capabilities with the limits documented above. |
| 2026-11-03 to 2026-11-05 | Difficulty, favorites, recipe interactions, startup recommendation, Shopping and preparation. | Current connected flows; storage has progressed to schema v3. |
| 2026-11-05 to 2026-11-06 | Branding, test/document cleanup and documentation consolidation. | Local changes; old stage reports, screenshots and duplicate test data are not current evidence. Essential explanations are consolidated here. |
| 2026-11-06 to 2026-11-08 | Language-resource additions, final Alpha material review and repository-document reconciliation. | Reviewed code is `436b6b3`; startup rules and current history reset are explicit. Session memory is the first planned extension, with the remaining Alpha plans and acceptance criteria retained in section 11. |
