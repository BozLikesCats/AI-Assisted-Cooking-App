# Biweekly Progress Report

## Team and Reporting Basis

- **Group:** 26
- **Application:** AI-Assisted Cooking
- **Report updated:** 2026-11-06
- **Source reviewed:** `1c8edfe` plus current local changes.

This report uses dated periods because the old week-based plans conflicted. The recorded target dates are Alpha 2026-10-26, Beta 2026-11-16 and Final 2027-01-10, supplied by the user on 2026-10-20. Actual submission receipts, cutoff times and the mapping to course week numbers still need team confirmation. No submission or teaching-team approval is inferred from a Git commit.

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

**Status:** In progress. Implementation and test results below cover the work reviewed on 2026-11-05; documentation consolidation continued on 2026-11-06.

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

Local results are under `app/app/build/test-results/testDebugUnitTest/`, `app/app/build/reports/lint-results-debug.html` and `app/app/build/reports/repository-cleanup-20261105/`. The latter contains the original instrumentation log, targeted rerun logs and cleanup manifest. These are ignored build outputs, not permanently committed evidence.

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

## 3. Proposed Work: 2026-11-06 to Beta on 2026-11-16

| Priority | Task | Completion evidence |
| --- | --- | --- |
| 1 | Diagnose the remaining navigation failure and rerun the affected flow. | Passing result tied to the tested source; retain the failure history. |
| 2 | Review Room declarations and runtime/compiler alignment. | Agreed dependency choice plus relevant build and migration checks if code changes. |
| 3 | Validate real-device voice and the optional model paths. | Record device/service/configuration boundaries, failure handling and actual outcomes. |
| 4 | Rehearse the main flow from preferences/ingredients to cooking and Shopping. | Runnable demonstration with source/estimate distinctions and manual fallback. |
| 5 | Confirm contributions, notices, outstanding scope and submission details. | Member-reviewed records and an actual Beta submission/demonstration receipt. |

Task leads should be confirmed under the existing data, AI/voice and UI responsibilities. Beta is the recorded 2026-11-16 target; the earlier week-12/week-13 contradiction is not carried forward.

## 4. Planned Follow-up: After Beta to Final on 2027-01-10

No completed results are recorded for future periods.

- Review the actual Beta feedback and record agreed actions.
- Decide the final scope of AI ingredient extraction, AI recipe rewriting, persistent/background timer reminders and visual recognition. These remain unimplemented or incomplete; do not silently mark them finished or dropped.
- Complete agreed reliability, accessibility and interaction improvements, then validate the affected paths.
- Prepare final source, application, documentation, attribution and demonstration; each member records and explains their actual work.
- Confirm official deadline/cutoff details and the submission owner before delivery.

## 5. Current Overall Status

The app has a connected recipe, preparation, shopping and cooking workflow with local persistence and optional model/voice assistance. Acceptance is incomplete: one retained device regression is unresolved, one live-service case was skipped, device/audio coverage is limited, and background/process-recovery promises from earlier plans are not implemented.

The four project documents were updated on 2026-11-06 to reflect this state. Teacher feedback was not edited. Actual milestone acceptance, member sign-off and final individual contribution assessment remain to be recorded.
