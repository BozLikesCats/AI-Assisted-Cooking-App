# Weekly Progress Report

## Team and Reporting Basis

- **Group:** 26
- **Application:** AI-Assisted Cooking
- **Report updated:** 2026-11-08
- **Current source reviewed:** `436b6b3` (`Add strings`, 7 November), with the documentation changes described below. No application feature was added by this documentation revision.

Earlier entries are grouped into dated periods because the old week-based plans conflicted; the latest week has a separate update below. On 8 November, the project owner confirmed the Alpha deadline as **2026-11-09 00:00 Beijing time (Asia/Shanghai, UTC+08:00)**, meaning midnight at the end of 8 November. This replaces the old Alpha planning target of 2026-10-26. Beta 2026-11-16 and Final 2027-01-10 remain historical targets pending current course confirmation. The Alpha deadline is recorded from the owner's confirmation, not an independent Moodle inspection; no submission or teaching-team approval is inferred from a Git commit.

Completed work below distinguishes repository changes from validation and individual contribution assessment. The next periods are plans, not completed results. Scope is maintained in [Project Outline](project-outline.md), technical details in [Technical Decisions](technical-decisions.md), and agreed roles in [Team Members](team-members.md).

## 1. Reporting Period: 2026-10-13 to 2026-10-26

### Repository Progress

- Established the Kotlin/Compose project, navigation, shared screens, state/event contracts and fixed recipe demonstrations.
- Added recipe-source mapping, review/editing and confirmed handoff to an independent cooking snapshot.
- Added application-owned timer logic and ingredient/cuisine/diet search operations.
- Developed the earlier AI gateway/configuration workflow and UI integration.
- Exercised prototype navigation, confirmation, rotation and layout. Historical checks apply to those versions, not to the complete current application.

Representative commits include `2eac048` (Week 6 UI plan), `ff7dcc6` (main-screen/UI and online recipe integration), `c066cdb` (timer), `0bb8fab` (ingredient search), `c7cad00` (area/exclusion search), `b501d56` (AI network) and `202301f` (AI configuration).

The initial record described a minimal UI scaffold and twelve state tests. Later commits expanded the app; it is no longer accurate to describe all real APIs, storage, voice and timers as unimplemented.

### Challenges and Responses

| Challenge | Recorded response |
| --- | --- |
| No Android project at the beginning of the UI task | Added the minimum runnable project and isolated fixtures. |
| Recipe source provides free-text instructions rather than an accepted cooking state | Added mapping, source preservation, step review and explicit handoff. |
| Questions and repeated commands must not accidentally move cooking progress | Kept state transitions and timer confirmation under application control. |
| Early build/tooling and UI evidence problems | Corrected the initial lint issues and adapted screenshot export to the Android test lifecycle. |

### Contribution Evidence to Confirm

| Member in the team record | Repository traces for review | Confirmation needed |
| --- | --- | --- |
| Zhang Bo | Git author `BozLikeCats`: `c066cdb`, `0bb8fab`, `c7cad00`, `bb38de9` (step conversion). | Confirm authorship/collaboration and the account spelling against the recorded username `BozLikesCats`. |
| Cao Xiang | Git author `xc927-code`: `b501d56`, `202301f` and related AI/gateway integration commits. | Confirm work personally implemented, reviewed and understood, including AI assistance. |
| Hu Zhuoxu | Git author `24372224`: `2eac048`, `ff7dcc6` and related UI/navigation changes. Earlier documentation records Codex-assisted Week 06 work. | Confirm actual contribution, review, collaboration and learning. |

These are repository author traces, not verified effort totals or exclusive ownership. No PR, human sign-off or Alpha acceptance result is recorded here without supporting evidence.

## 2. Reporting Period: 2026-10-27 to 2026-11-09

**Historical review:** The implementation and test results in this subsection describe the 5 November review; documentation consolidation continued on 6 November. The latest source and delivery update appears in section 3.

### Repository Progress

| Area | Current result | Representative evidence |
| --- | --- | --- |
| Direct AI and voice | Direct model questions, configuration/error handling and native voice interaction are connected. The gateway is no longer the production path. | `94ce617` (AI API), `8b45ffe` (API connection), `e855dcb` (voice interaction). |
| Persistent data | Preferences and favorites use Room; saved preferences control recipe queries. | `467cfcc` (Room favorites/preferences), `3ea5bca` and `ac7ea9a` (preference interaction). |
| Catalogue and matching | Production uses the dated 793-recipe snapshot, combined preference evaluation and ingredient matching with available/missing information. | Current catalogue, enrichment, matching and preferences code; late-October integration commits. |
| Difficulty and favorites | Estimated difficulty filters/badges and favorites are connected to the main flows. Favorites retain original snapshots and support undo. | Current production code; `de80ea2` (menu work), `355481f` (saving-function update). |
| Recipe interactions and startup suggestion | Recipe-image viewing, information previews, quick favorites and local-time startup suggestions are integrated. | `5205324` (recommendation), `ed44b9f` and current shared recipe components. |
| Shopping | Persistent recipe/manual items, edits, purchased state and duplicate handling are available. | `cec6012`, `191d17c` and current Shopping/Room code. |
| Preparation | Reviewed ingredients and editable preparation/equipment tasks precede cooking; optional AI suggestions and Shopping handoff are connected. | `f5c0e95` (Check List), `1c8edfe` (Shopping connection). |
| Brand and maintenance | Local changes adopt the chef icon, AI-Assisted Cooking name and pale yellow theme; difficulty colours remain distinct. Documentation and tests were reduced, and the four project documents were consolidated. | Current working-tree changes; not recorded as a new commit or submission. |

The 2026-11-04 card interaction replaced the earlier 2026-11-03 image-tap preview behaviour: images now open a zoomable viewer, while card information opens a preview with View recipe. The early v1 persistence notes are also historical; the database is now v3.

### Member Contribution Review

| Member in the team record | Current-period repository traces | Still to be recorded by the member |
| --- | --- | --- |
| Zhang Bo | Author `BozLikeCats`: `467cfcc` (Room favorites/preferences), `0539283` (English/Chinese string resources). | Confirm account attribution, implemented/reviewed scope, collaboration and learning. |
| Cao Xiang | Author `xc927-code`: direct API/voice commits above, `5205324`, `cec6012`, `f5c0e95`, `1c8edfe`. | Confirm personal contribution versus assisted/generated work and any shared implementation. |
| Hu Zhuoxu | Author `24372224`: preference/UI changes including `3ea5bca`, `ac7ea9a`, `355481f`, `ed44b9f`. | Confirm review, integration, device work and learning; reconcile with `CONTRIBUTION.md`. |

Commit subjects are evidence locators, not a complete description of a person's work. The current documentation revision retains existing roles and does not assign contribution percentages.

### Verification Recorded on 2026-11-05

The following results belong to the cleanup validation of `1c8edfe` plus local changes. This documentation revision did not run another full test suite.

| Check | Recorded result | Limit |
| --- | --- | --- |
| JVM suite | 116 tests passed; zero failures/errors/skips. | Local data and synthetic model transport do not establish live-provider availability. |
| Build | Debug application APK and Android-test APK assembled successfully. | Building a test APK is not device execution. |
| Android Lint | Zero errors; warnings remain. | Not a claim of warning-free code or complete accessibility/security validation. |
| Device cases | 61 distinct cases passed, one failed, one skipped across the original run and targeted reruns. | The original run stalled and was interrupted; this is an aggregate result, not one clean full-suite run. |
| Failing case | `PrototypeUiTest#preferencesIngredientsAndErrorRecovery` timed out waiting for Browse after returning from Ingredients. | Root cause and a passing rerun are still required. |
| Skipped case | `PrototypeUiTest#onlineRecipesSearchCategoryDetailsAndCooking`. | Opt-in real recipe/image service check; skipped is not passed. |
| Corrected test | Visual-feedback restoration test now restores the lazy observation item before looking up its dialog; targeted rerun passed. | This was a test-navigation correction, not a new production feature. |
| Dependency inspection | Room runtime/KTX resolve to 2.8.5, while compiler/plugin are declared at 2.7.2. | Read-only Gradle inspection; alignment was not fixed in this documentation task. |

The retained automated suite has **15 of the former 76 test files (19.7%)**: 11 JVM and four device files, with 179 test methods in the current sources. The original count included two retired gateway test files; required helpers are excluded. The remaining opt-in device method is still present. Reduced coverage is a deliberate maintenance tradeoff, not proof that all removed tests were meaningless.

These are historical results recorded by the earlier documentation. The original `repository-cleanup-20261105` report directory is no longer present in this checkout. Before the 8 November rerun, the unit-test output directory also contained results for retired test classes, so summing that old directory did not reproduce the retained suite's 116-test record. Build outputs are ignored and can be replaced; use the dated fresh check in section 3 for the current JVM/build result. The unresolved device failure is retained until an actual device rerun resolves it.

From the Android project root `app/`, reproduce the standard checks with JDK 17:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
$runId = "offline-" + [guid]::NewGuid().ToString("N")
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.runId=$runId"
```

Use `--offline` only when Gradle dependencies are cached. Device tests require an emulator/device; substitute-based UI checks must not be presented as real microphone, TTS or supplier acceptance.

### Feedback Follow-up and Learning

The outline feedback dated 2026-10-13 was generated from a meeting recording and warns that details may be imperfect. The team should verify its interpretation; the original feedback file is unchanged.

| Feedback theme | Current response | Remaining evidence/work |
| --- | --- | --- |
| Prioritize interactive voice cooking | Current-step questions, local voice commands, confirmation and speech output are connected. | Demonstrate the flow on a real device, including recognition/playback failure and manual fallback. |
| Explain existing resources and new work | The outline distinguishes related products, candidate repositories, adopted dependencies and original integration. | Members verify reuse/attribution and can explain their changes. |
| Show a running app and next steps | App builds and connected workflow code exists; Beta priorities are listed below. | Record the actual presentation/submission outcome and a reproducible demonstration. |
| Consider practical use while cooking | Reachable voice/step controls and a phone-on-stand scenario guide the UI. | Validate with actual audio, a realistic viewing distance and large text. |
| Treat camera/video automation as later work | Capture and fixed visual samples are distinguished from automatic recognition. | Agree any future scope before claiming the recognition feature. |

Implementation lessons available for member reflection include: Activity recreation differs from process death; a valid model JSON response is not permission to change application state; recipe IDs alone do not validate nutritional facts; and declared dependency versions can differ from resolved versions. Each member still needs to record what they personally learned and can demonstrate.

## 3. Latest Weekly Update: 2026-11-02 to 2026-11-08

### Completed Work and Source Review

The current code review checked the production dependency wiring, startup selection, recipe matching, reviewed cooking state, preparation/Shopping connection, Room storage, direct AI requests and native speech controls. The final two-page Alpha progress report and 38-slide presentation were reviewed on 8 November. Their descriptions of future features are plans, not additional completed application features.

| Area | Work present by this review | Evidence and limits |
| --- | --- | --- |
| Startup suggestion | One local recipe is offered on initial entry. The user can open or dismiss it. | [Selection implementation](../app/app/src/main/java/com/group26/aicooking/ui/startup/StartupRecommendationViewModel.kt): breakfast at 06:00-09:59; desserts at 00:00-05:59, 15:00-16:59 and 21:00-23:59; non-breakfast recipes otherwise. Category/tags determine candidates; one is selected randomly. Saved preferences and AI are not applied. |
| Recipe discovery and saved data | Local catalogue search, preference filtering, missing-ingredient ranking, favorites and persistent Shopping are connected. | Production uses `CatalogRecipeDataSource` and Room repositories in [AppDependencies](../app/app/src/main/java/com/group26/aicooking/AppDependencies.kt). Ingredient matching checks names, not available quantities. |
| Review and preparation | Original instructions remain available; editable steps form a reviewed snapshot, followed by editable preparation/equipment tasks and selected missing-item handoff to Shopping. | AI preparation suggestions use reviewed input; they do not inspect the user's actual supplies. Cooking with unfinished checks requires confirmation. |
| Cooking questions, voice and timing | Native recognition/TTS, current-step questions, confirmed local commands and one in-memory timer are connected. | [CookingViewModel](../app/app/src/main/java/com/group26/aicooking/ui/cooking/CookingViewModel.kt) sends up to six prior messages, but clears the message list after a confirmed next/previous step. Full session-long conversation memory remains unfinished. Timer expiry leaves the current step unchanged. |
| Language resources | English and Chinese resource strings were expanded after the earlier review. | `9a7cb62` on 5 November, `75b4af9` on 6 November, and `849c252` / `436b6b3` on 7 November modify the two language resource files. Adding resources does not establish complete UI, recognition, TTS or AI-answer language coverage. |
| Alpha documentation | Updated progress, current decisions, planned scope, attribution and links to describe the production app rather than the old prototype. | Existing local historical notes were reconciled with current documents. Obsolete local-only links and retired-client instructions are not presented as current setup requirements. |

### Current Validation

On 8 November, the current application source at `436b6b3` was checked with JDK 17 using cached dependencies:

```powershell
.\gradlew.bat --offline --console=plain :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

| Check | Actual result | Boundary |
| --- | --- | --- |
| Retained JVM suite | 116 tests in 11 test classes; zero failures, errors or skips. | Fresh XML results were counted after this run. These tests use local data and synthetic transport, not a live provider. |
| Debug application | `assembleDebug` passed. | Produces an APK; it does not prove real-device runtime acceptance. |
| Instrumentation APK | `assembleDebugAndroidTest` passed. | Test APK built, but instrumented tests were not executed in this review. |
| Android Lint | Zero errors; 572 warnings and two hints in the XML report. | Warnings remain and must not be described as a clean or fully localised application. |
| Combined command | `BUILD SUCCESSFUL`; process exit code 0. | No application source changes were needed for these checks. |

The reproducible local outputs are `app/app/build/test-results/testDebugUnitTest/TEST-*.xml`, `app/app/build/reports/lint-results-debug.xml` and `.html`, and `app/app/build/outputs/apk/debug/app-debug.apk`. They remain ignored build outputs; this table records the date and limits rather than committing generated reports or APKs.

The 8 November checks do not execute instrumented tests or contact a model provider. The navigation timeout recorded above remains unresolved. Real microphone/TTS, live-model behaviour, reliable background/lock-screen reminders and process-death recovery require their own checks.

### Contributions, Learning and Review Scope

The agreed roles in [Team Members](team-members.md) are unchanged. [Individual Contributions and Learning](../CONTRIBUTION.md) now contains four selected contributions, four learning points and four code-based review areas per member. The summary uses published commits and current code, with learning topics connected to the Alpha report/presentation. Equal presentation length does not establish equal hours or exclusive ownership; review scopes are prepared checklists rather than completed-review sign-offs.

| Member / recorded account | Selected main contributions and evidence | Learning and review focus |
| --- | --- | --- |
| Zhang Bo / `BozLikesCats` (Git author `BozLikeCats`) | Recipe API/mapping (`90a18d0`, `83426e2`); advanced search (`789d3f2`, `9411935`); Room storage (`467cfcc`); timer foundations (`c066cdb`). | Data conversion and uncertain matches; entities/DAOs/Flow; stored versus temporary state; countdown rules. Four corresponding code-review areas are listed in the contribution record. |
| Cao Xiang / `xc927-code` | Direct AI (`94ce617`); asynchronous context/retry (`5fc6481`, `8b45ffe`); native voice (`e855dcb`); AI preparation tasks (`f5c0e95`). | Strict model output; cancellation/stale results; permissions and ASR/TTS cleanup; validated preparation input. Four corresponding code-review areas are listed in the contribution record. |
| Hu Zhuoxu / `24372224` | Compose/navigation (`3649cd9`, `2eac048`); recipe/cooking presentation (`2f8cd74`); preference interactions (`3ea5bca`, `ac7ea9a`); favorites/images (`355481f`). | State-driven UI; source-versus-draft presentation; applied preferences and error feedback; navigation/layout debugging. Four corresponding code-review areas are listed in the contribution record. |

The Alpha report connects lifecycle work to Lecture 03, Room/DAOs to Lecture 09, language resources to Lecture 08, and permissions/debugging to Lectures 13/14. Concrete lessons include separating source/domain/UI data, rejecting callbacks after navigation, distinguishing Activity recreation from process death, and keeping model answers separate from application actions. Individual learning summaries and review checklists are now written in the contribution record; each member still needs to confirm that they reflect their own learning and reviews actually performed.

The team's stated AI-assisted maintenance activities are code refactoring, structure optimisation, syntax correction and removal of redundant parts. The broader existing AI-assisted development record remains in [Technical Decisions](technical-decisions.md#9-ai-assisted-development-and-review). Additional commits are retained in history rather than reassigned to make the selected summaries equal.

### Alpha Delivery Requirements

The supplied Alpha-specific submission instructions take precedence over the older general project slides where package contents differ.

| Requirement | Status at this review |
| --- | --- |
| Alpha submission deadline | 2026-11-09 00:00 Beijing time (UTC+08:00), confirmed by the project owner on 8 November. This is the end of 8 November; the old 26 October target is superseded. |
| Moodle ZIP with an MP4 of at most five minutes, a 1-2 page PDF and updated PowerPoint slides | A two-page PDF and 38-slide deck were inspected. The video, final ZIP and Moodle upload receipt were not inspected. Missing video causes rejection under the supplied instructions. |
| Build on the previous presentation and explain completed work, contributions, implementation, challenges, learning and next steps | The deck retains the Outline section and adds the Alpha section. Old proposed automatic timers and the reused-components wording must be explained as historical proposal/reference material, not evidence of current implementation or copied code. |
| Keep current code on group GitHub; exclude source code from the Moodle ZIP | Reviewed application baseline is `436b6b3`. This revision updates repository documentation and does not submit anything to Moodle. |
| Maintain progress and technical decisions; avoid unnecessary large media where possible | These records are updated here. No new images, videos, APKs, credentials or historical evidence bundles are included in this documentation change. On 8 November, four unused icon candidates (4,755,837 bytes in total) were removed from the current repository version; the production icon remains in app resources and the generation prompts remain as a historical record. |
| Explain decisions and contributions at interview | Reasons and implementation boundaries are in [Technical Decisions](technical-decisions.md). Personal contribution confirmation and the actual submission owner/receipt remain team responsibilities. |

## 4. Agreed Next Work After Alpha

| Priority | Task | Completion evidence |
| --- | --- | --- |
| 1 | Implement cooking-session conversation memory, the first priority stated in the final Alpha report. | Relevant questions, accepted answers and user changes survive step transitions; multi-turn tests prove continuity and separation between recipe sessions. |
| Next | Improve model configuration, connection feedback, expired-key/network handling; investigate the navigation timeout and Room dependency alignment. | Record real-model/device outcomes and passing affected regressions; retain earlier failures and test boundaries. |
| Next | Improve preparation readiness and Shopping links; add reviewed natural-language ingredient input and AI recipe drafts. | Users can correct suggestions before applying them; uncertain readiness and unavailable model operations are not treated as verified success. |
| Planned extensions | Serving-size conversion, personal recipe variants, weekly breakfast/lunch/dinner planning and supported substitution cards. | Preserve vague amounts and provenance, treat cooking time separately, connect measurable shopping requirements, and require user confirmation. |
| Planned reliability/UI | Complete bilingual UI/recognition/TTS/AI responses; background and lock-screen reminders; recovery after process loss. | Record language consistency and device/background/restart tests rather than claiming them from resource files or a foreground countdown. |
| Later | Ingredient-photo recognition, current-step visual cooking assistance and wake-word interaction. | Review uncertain recognition, require user approval, and validate false triggers, permissions and operating states before claiming hands-free use. |

The implementation sequence and acceptance criteria are detailed in [Technical Decisions](technical-decisions.md#11-agreed-development-plan). Existing data, AI/voice and UI roles guide coordination; this plan does not assign new exclusive ownership or promise every extension by an unverified deadline. Conversation memory is first even though the presentation's overview lists several workstreams in a different order.

## 5. Follow-up After the Next Review

No completed results are recorded for future periods.

- Review the actual Beta feedback and record agreed actions.
- Use review feedback to confirm the feasible release scope and sequencing of the agreed extensions. AI ingredient extraction, recipe drafts, background reminders and visual recognition remain unimplemented or incomplete; record any scope change explicitly.
- Complete agreed reliability, accessibility and interaction improvements, then validate the affected paths.
- Prepare final source, application, documentation, attribution and demonstration; each member records and explains their actual work.
- Confirm the submission owner and actual upload receipt; verify current Beta/Final cutoff details when available. The Alpha deadline is recorded above from the project owner's confirmation.

## 6. Current Overall Status

The app has a connected recipe, preparation, shopping and cooking workflow with local persistence and optional model/voice assistance. Acceptance is incomplete: one retained device regression is unresolved, one live-service case was skipped, device/audio coverage is limited, and background/process-recovery promises from earlier plans are not implemented.

The 8 November revision aligns current progress, technical decisions, the project outline, current setup links and contribution evidence with the reviewed code and Alpha materials. Teacher feedback and the agreed member identities/roles are unchanged. Actual milestone acceptance, member sign-off and final individual contribution assessment remain to be recorded.
