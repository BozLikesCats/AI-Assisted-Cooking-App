# Biweekly Progress Report

## Team Information

- **Group Number:** 26
- **Project Name:** AI-Assisted Cooking

This log records the original Alpha work and the subsequent Beta implementation. The [Beta checkpoint](#beta-checkpoint) identifies the source revision and the scope of the recorded checks.

------------------------------------

# 🔵 Week 6–7 Progress

## Overall Progress

**Tasks Completed:**
- Established the Kotlin/Compose Android project, navigation, shared screens, state/event contracts and fixed recipe demonstrations during Weeks 6–7 (2026-10-12 to 2026-10-25).
- Added recipe mapping, ingredient/cuisine/diet search, source-preserving step review, confirmed cooking handoff, an application-controlled timer and an early AI gateway/configuration workflow. Prototype navigation, confirmation, rotation and layout were exercised for those versions.

## Learning Outcomes

- **Project and UI foundation:** Building Compose screens and navigation taught us to separate displayed UI state, events and business transitions. ViewModels coordinate state; a screen should not independently advance cooking.
- **Recipe data and search:** Mapping empty ingredient/measure fields and parsing varied instructions taught us to distinguish source data from application models and keep original text available for correction. Combining search conditions requires explicit candidate and exclusion rules.
- **Cooking and network boundaries:** Timer/step confirmation and the early AI workflow taught us that a question or repeated callback must not directly change progress. Requests and device resources need lifecycle-aware cancellation and cleanup.

## Individual Contributions

### Student 1
- **Name:** Zhang Bo
- **GitHub Username:** BozLikesCats
- **Work Completed:** Implemented timer logic, multi-ingredient search, area and excluded-ingredient filters, and recipe step conversion.
- **Related Commits / Pull Requests:** `c066cdb`, `0bb8fab`, `c7cad00`, `bb38de9`.
- **Learning Outcomes:** Data mapping, multi-condition queries and timer state need clear rules. Ingredient names do not establish quantities, and timer expiry must remain separate from step advancement.

### Student 2
- **Name:** Cao Xiang
- **GitHub Username:** xc927-code
- **Work Completed:** Integrated the early AI network/gateway and configuration workflow.
- **Related Commits / Pull Requests:** `b501d56`, `202301f`.
- **Learning Outcomes:** Network integration requires configuration validation, structured responses and handling of delayed or failed requests. External answers must remain separate from app-controlled actions.

### Student 3
- **Name:** Hu Zhuoxu
- **GitHub Username:** 24372224
- **Work Completed:** Built the initial main screens, navigation and recipe UI integration.
- **Related Commits / Pull Requests:** `2eac048`, `ff7dcc6`.
- **Learning Outcomes:** Compose navigation and shared components need consistent state/event contracts. Original recipe information and editable working steps should be distinguishable in the interface.

## Challenges

- The initial UI task began without a complete Android project; the team added a runnable project and isolated fixtures.
- Recipe instructions were free text rather than accepted cooking steps, so the team preserved the source and added parsing, user review and explicit handoff.
- Repeated questions/commands could accidentally change cooking progress; state transitions and timer starts were kept under application control and confirmation.

## Plan for Weeks 8–9

1. Continue connecting recipe discovery, review, preparation and cooking.
2. Integrate direct AI and voice interaction, local recipe matching and Room persistence.
3. Prepare a runnable Alpha version and test the device- and service-dependent flows.

------------------------------------

# 🔵 Week 8–9 Progress

## Overall Progress

**Tasks Completed:**
- During 2026-10-26 to 2026-11-08, integrated direct model questions, native voice interaction, a dated 793-recipe local catalogue, preference/ingredient matching, Room favorites/preferences/Shopping, recipe review, preparation tasks and a time-of-day startup suggestion.
- Submitted the Alpha materials on 2026-11-08. The in-person demonstration and feedback are scheduled for Week 11.
- As of 2026-11-05, 116 JVM tests passed, the debug app and test APK built, and Lint reported no errors but some warnings. Device runs recorded 61 passed cases, one failed case and one skipped case.

## Learning Outcomes

- **Persistence:** Room entities, DAOs, migrations and Flow taught us how committed preferences, favorite snapshots and Shopping records survive relaunches. Activity recreation and process-death recovery are different from persistent storage.
- **AI and voice integration:** Current recipe/step identity, cancellation and confirmation are needed to reject outdated model or speech results. A valid answer should not directly operate a timer or change the step.
- **Review and preparation:** Free-text instructions and AI preparation tasks remain suggestions until reviewed. Preserving the original source and an accepted snapshot prevents later edits or replies from silently changing an active cooking session.
- **Resources and validation:** English/Chinese resources require complete interface and speech wiring. Passing JVM tests or building an APK does not prove real-device audio, live-model availability or reliable background reminders; failures and skipped cases remain recorded.

## Individual Contributions

### Student 1
- **Name:** Zhang Bo
- **GitHub Username:** BozLikesCats
- **Work Completed:** Implemented Room storage for favorites and preferences and added English/Chinese string resources.
- **Related Commits / Pull Requests:** `467cfcc`, `0539283`, `9a7cb62`, `75b4af9`, `849c252`, `436b6b3`.
- **Learning Outcomes:** Room separates persistent records from temporary state, while Flow keeps screens informed of stored changes. Locale resources support translation but do not alone complete bilingual behaviour.

### Student 2
- **Name:** Cao Xiang
- **GitHub Username:** xc927-code
- **Work Completed:** Integrated direct AI and voice interaction, the startup recipe suggestion, Shopping and preparation.
- **Related Commits / Pull Requests:** `94ce617`, `8b45ffe`, `e855dcb`, `5205324`, `cec6012`, `191d17c`, `f5c0e95`, `1c8edfe`.
- **Learning Outcomes:** Direct AI and speech require bounded requests, explicit error states and rejection of stale callbacks. Preparation suggestions need reviewed inputs and editable outputs; they do not verify the user's physical supplies.

### Student 3
- **Name:** Hu Zhuoxu
- **GitHub Username:** 24372224
- **Work Completed:** Developed the preference UI, saving interactions and recipe screen components and connected them to the app flow.
- **Related Commits / Pull Requests:** `3ea5bca`, `ac7ea9a`, `355481f`, `ed44b9f`.
- **Learning Outcomes:** Interfaces must distinguish applied preferences from unsaved drafts and expose save/retry feedback. Recipe previews, favorites and navigation need consistent source snapshots and observable state.

## Challenges

- `PrototypeUiTest#preferencesIngredientsAndErrorRecovery` still times out waiting for Browse after returning from Ingredients. One online recipe/image service case was skipped, and real microphone/TTS and model availability remain separate checks.
- Room runtime/KTX resolved to 2.8.5 while the compiler/plugin were declared at 2.7.2; the team still needs to align these versions.
- The production model connection replaced the earlier gateway, while temporary key expiry and direct-provider error handling became client responsibilities. Background/lock-screen timer delivery was not implemented.

## Plan for Weeks 10–11

1. Diagnose the navigation failure, rerun the affected flow and review Room declaration/runtime alignment.
2. Validate real-device voice and optional model paths, including permission and error handling; rehearse the connected recipe-to-cooking and Shopping demonstration.
3. Receive the Week 11 in-person Alpha feedback, record the outcomes and confirm the current official Beta/Final deadlines. The earlier Beta target of 2026-11-16 is a historical team plan, not a verified official deadline.

------------------------------------

# 🔵 Week 10–11 Progress

**Week 10 snapshot, 13 November 2026.** The following entries record the Alpha documentation review and preparations for the Week 11 meeting. Implementation through the end of Week 11 is summarised below.

## Overall Progress

**Tasks Completed:**
- Improved the presentation of GitHub project documentation and Alpha submission content, checking the progress report and PPT against the implemented workflow, challenges, course knowledge and future plans. The repository document structure was restored in `6157b01` on 2026-11-11.
- Added the required Learning Outcomes section to `technical-decisions.md` and corresponding reflections to the existing progress periods. The material now explains what was learned and how it informed the technical choices.
- Organised the Week 11 meeting requirements and discussion outline: existing reference features, team additions, each member's work, known limitations and the remaining development plan. Group 26 is scheduled for Tuesday 2026-11-17, 14:20–14:30; all members must attend.
- Audited the completed-feature statements against production code and commit references on 2026-11-13. A separate offline JDK 17 run passed all 116 JVM tests with zero failures/errors/skips and built the debug APK. Lint, device tests and live-model calls were not repeated; the known navigation failure remains unresolved.
- Repaired broken document links, restored the referenced catalogue/startup/model-configuration explanations, marked unverified Beta/Final dates as historical and aligned the next-feature priority around cooking-session conversation memory. No application feature was changed.
- Added the reference-to-implementation comparison from the original overview and outline: existing reference capabilities, independently implemented shared features, Group 26 additions, code entry points and remaining proposal gaps. This records existing Alpha work and changes in approach; no application feature was added.

## Learning Outcomes

- **Repository documentation:** We learned to preserve the required structure while making actual progress, commit evidence and learning easy to find. Heading changes require checking incoming links, and old planning dates must remain distinct from confirmed deadlines. Each member's commits support contribution discussions; a summary should not invent completed work or equal contribution percentages.
- **Alpha material improvement:** Comparing the report/PPT with the code taught us to keep completed features, partial validation and future work separate. A candidate foundation in an outline does not establish actual code reuse; existing reference capabilities, independent implementation and team additions need separate evidence. Recent-step questions are not full session memory, and camera capture is not visual AI recognition.
- **Meeting preparation:** A short feedback session needs a focused explanation of the working app, technical decisions and learning. Planning the English demonstration and sample data in advance leaves the slot available for progress and feedback.

## Individual Contributions

### Student 1
- **Name:** Zhang Bo
- **GitHub Username:** BozLikesCats
- **Work Completed:** Updated the repository's project outline, technical decisions and progress documentation while restoring their original format.
- **Related Commits / Pull Requests:** `6157b01`.
- **Learning Outcomes:** Consistent templates make implementation, commit evidence and technical reasons easier to inspect when progress and learning sections are kept current.
- **Week 11 Preparation:** Explain recipe data/search, persistence and timer choices under the existing API/data responsibilities.

### Student 2
- **Name:** Cao Xiang
- **GitHub Username:** xc927-code
- **Work Completed:** Prepared the Week 10 learning/progress update and consolidated code-audit findings, document-link repairs, date/plan alignment and reference-feature comparisons, using the original overview/outline, Alpha materials and meeting instructions to clarify work, limitations and preparation tasks.
- **Related Commits / Pull Requests:** `d486335`, `d695ebe`, `ef0046b`; the subsequent reference-comparison commit records this clarification.
- **Learning Outcomes:** Learning statements need to connect to implemented code and choices. Documentation must distinguish AI assistance, actual request/voice behaviour and future session-memory work.
- **Week 11 Preparation:** Explain the current AI/voice and preparation paths, confirmation rules and service/device limitations.

### Student 3
- **Name:** Hu Zhuoxu
- **GitHub Username:** 24372224
- **Work Completed:** Week 10 preparation is recorded at team level above; no separate new UI implementation is claimed here. The earlier UI/interaction contributions remain recorded in Weeks 6–9.
- **Related Commits / Pull Requests:** No additional Week 10 UI commit is recorded at this reporting point; earlier references remain `2eac048`, `ff7dcc6`, `3ea5bca`, `ac7ea9a` and `355481f`.
- **Learning Outcomes:** Explaining the UI requires distinguishing source instructions, editable drafts, applied preferences and visible error/retry states, together with the limits of existing UI tests.
- **Week 11 Preparation:** Prepare the English interface walkthrough for navigation, review/cooking, preferences and favorites under the existing UI responsibilities.

## Challenges

- Keep the GitHub records and Alpha explanations consistent while preserving the repository's original document format. The latest instructions require both an explicit technical Learning Outcomes section and learning linked to progress.
- The navigation timeout, Room version alignment and real-device/model checks remain outstanding; this documentation/material update is not evidence that those issues have been resolved.
- Repository updates are due Friday 2026-11-13 at 17:00 Beijing time. The meeting follows in Week 11, so feedback, attendance and a successful live demonstration must not be reported as completed Week 10 work.

## Week 11 Meeting Preparation

1. Attend the Group 26 slot on Tuesday 2026-11-17, 14:20–14:30, with all three members present.
2. Before the session, install and run the latest app on an emulator or physical phone, set its language to English and preload any sample data needed. Completion of this device preparation has not been verified by this documentation update.
3. Show the implemented recipe-to-cooking flow, explain the original reference basis and the team's additions, and have each member discuss the code and choices they worked on.
4. Discuss Alpha work, subsequent progress, known limitations and plans for the remaining weeks. Record the actual feedback and agreed actions after the meeting.

## Plan for Weeks 12–13

### Implementation update — 2026-11-17

- Implemented the subsequently approved account scope: verified email registration, login, reset, logout/switch, mandatory authentication and offline access for an existing session. Android stores encrypted tokens; the new backend stores password/session hashes and rate-limited verification challenges.
- Added Room v4 account records, per-account queues/cursors and a confirmed one-account import of legacy preferences, favorites and Shopping. Cloud sync uses server receipt order, durable deletion markers and idempotent retries. Account changes clear the cooking/draft/voice/timer ViewModel scope.
- Pre-publication local verification: 119 JVM cases passed; debug app/test APKs and Lint passed (warnings remain). On a new isolated API 36 emulator, all 19 account/storage device cases and four selected existing settings/review/voice/timer cases passed. The backend's 13 tests passed using temporary SQLite and an in-memory mailbox. The production login screen was also opened and visually checked. These selected device checks do not resolve or reclassify the previously recorded navigation timeout.
- For the requested `Log in` upload, all functionality is retained and three representative new test files are selected: `AccountStorageTest`, `AccountRuntimeTest` and `backend/test_service.py`, alongside updates to existing preference/migration tests. The local UI and ViewModel-scope test files are excluded; the published set therefore contains 118 JVM cases and 18 of the 19 account/storage device cases from the verification above.
- Prepared a separate systemd service, a path-only Caddy insertion, SMTP environment template and deployment/rollback instructions. The sender and test recipient have been confirmed. Live deployment and real Gmail delivery remain pending authorized SSH access and server-side SMTP credentials. No real verification email was sent.
- Follow-up optimization retains the 30-second foreground refresh, combines logout/switch into one action, and avoids redundant HTTP requests from concurrent or idle background sync jobs. Three targeted cases were added to the existing representative runtime test file. Local validation passed 119 JVM cases, 22 account/storage device cases, debug app/test builds and Lint (existing warnings remain). Concurrent callers used one push and one pull; late writes were delivered, and revoked sessions were still rejected.
- Deployment update, 2026-11-18: SSH access was established and the separate account service was installed on the existing Ubuntu host. All 13 backend tests passed there; public HTTPS health, 401 authentication rejection, the 2 MiB body limit, service restart and SQLite backup integrity passed. Existing root/health/AI route response hashes were unchanged. The site's global 8 KiB matcher was corrected to exclude the account route. Gmail STARTTLS connectivity passed, and a hidden-input SMTP configuration helper was installed. The application password has not been supplied; real mail delivery, registration and two-device cloud acceptance remain pending.
- Mail configuration update, 2026-11-18: the sender was changed to the owner's requested school Google mailbox, clearing the previous sender credentials. The owner entered the app password privately on the server. Service health reports SMTP configured, and one real registration-code request through the public HTTPS endpoint returned 200. Inbox receipt, real registration/login/reset and two-device cloud acceptance have not yet been confirmed.
- The owner subsequently confirmed receipt of that real registration-code email. App registration/login/reset and two-device cloud acceptance remain pending; no production verification bypass or pre-created account was used.
- Owner-requested form update, 2026-11-18: removed the introductory sign-in/offline paragraph and code-sent explanatory notice, and changed registration/reset passwords to 8–20 characters in Android and the live backend. Existing credentials remain valid for login. All 14 backend cases passed locally and on the server; 119 JVM cases, eight targeted UI/runtime device cases, debug builds and Lint passed. Device runs exposed test-fixture timing/cleanup races; those fixtures were corrected before the final successful run. The server update backed up the database and verified the existing account/password records unchanged. The updated app was installed on the user's selected emulator; real two-device acceptance is still pending.
- Learning: local persistence alone does not establish ownership. Binding repository instances and queued operations to a stable user ID prevents account-switch leakage; applying ACKs/cursors atomically prevents replay from losing pending edits. Simulated transport failures and real-device storage checks cover different boundaries from live infrastructure acceptance.

The three items below record the plan at the Week 10 reporting point.

1. Record the Week 11 feedback and confirm the next implementation sequence. The Alpha report identifies cooking-session conversation memory as the first feature priority, including cross-step follow-ups and separate recipe sessions.
2. Investigate the navigation regression, model configuration/error feedback and real-device voice/model behaviour; improve preparation readiness and its Shopping connection, then record the actual checks and learning.
3. Review the remaining Alpha plans with the team: serving-size conversion, personal recipe variants, weekly meals, substitutions, bilingual interaction, timer recovery/reminders and later visual/wake-word features. These remain planned work, with scope and sequencing to be agreed after feedback.

### Week 11 implementation summary

- **Hu Zhuoxu** implemented email accounts, offline sync and My Recipes, and made startup recommendations respect saved preferences. The account service recorded receipt of one real registration-code email. [Accounts and sync](https://github.com/COMP3011J-Android-2026/Group_26/commit/aec4dc4), [My Recipes](https://github.com/COMP3011J-Android-2026/Group_26/commit/9ff24bc), [Saved preference filtering](https://github.com/COMP3011J-Android-2026/Group_26/commit/b0b3186).
- **Cao Xiang** moved signed-in AI calls to the account service and added discovery, preparation and recipe organisation paths. He wired Simplified Chinese catalogue, AI and voice support and added service-status feedback. [Account AI](https://github.com/COMP3011J-Android-2026/Group_26/commit/5c8595e), [Recipe organisation](https://github.com/COMP3011J-Android-2026/Group_26/commit/62406f6), [Bilingual support](https://github.com/COMP3011J-Android-2026/Group_26/commit/5257967).
- **Zhang Bo** implemented cooking-session memory across steps, structured app-validated cooking actions and explicit local timer commands. [Session memory](https://github.com/COMP3011J-Android-2026/Group_26/commit/c560c5a), [Structured actions](https://github.com/COMP3011J-Android-2026/Group_26/commit/b136ec4), [Local command handling](https://github.com/COMP3011J-Android-2026/Group_26/commit/40e0740).

------------------------------------

# 🔵 Week 12–13 Progress

## Overall Progress

- Added weekly meal planning with recipe snapshots, a weekly grocery view and account synchronization.
- Added the foreground Hey Cookie wake word and permission-dependent background timer alerts. The app owns the countdown and step transitions.
- Added local recommendations based on account preferences and recipe history, multi-turn Cookie search conditions, temporary flavours, saved searches and recommendation feedback.
- Refined the detail, preparation and cooking flows. Users can check AI-organised steps against the original, edit them and adopt the draft. The app retains verified steps when conflicting timer metadata is removed and filters preparation suggestions that require cooked results.

## Learning Outcomes

- Network-constrained WorkManager jobs and exact timer deadlines serve different purposes. The account outbox can wait for a connection, while background timer expiry uses an Android alarm receiver and notification channel.
- Local search and ranking need to distinguish required conditions from preference signals. Temporary search input stays separate from saved preferences.
- App state can change while a model generates a draft. Context checks, source validation, editable drafts and explicit adoption protect the active workflow from delayed responses and conflicting suggestions.

## Individual Contributions

### Student 1
- **Name:** Zhang Bo
- **Git author:** `BozLikeCats`
- **Work completed:** Integrated the local wake-word detector and added timer sounds and AlarmManager notification delivery, with lifecycle and permission handling.
- **Related commits:** [Hey Cookie](https://github.com/COMP3011J-Android-2026/Group_26/commit/1ba5f4a), [Timer sound](https://github.com/COMP3011J-Android-2026/Group_26/commit/fdd5df9), [Background reminders](https://github.com/COMP3011J-Android-2026/Group_26/commit/34f282b).

### Student 2
- **Name:** Cao Xiang
- **GitHub username:** `xc927-code`
- **Work completed:** Implemented personalised ranking, temporary search conditions and multi-turn Cookie search. Refined recipe-step editing, draft review and advance-preparation validation.
- **Related commits:** [Personalisation](https://github.com/COMP3011J-Android-2026/Group_26/commit/4b00d7a), [Cookie conditions](https://github.com/COMP3011J-Android-2026/Group_26/commit/ed06700), [Step editor](https://github.com/COMP3011J-Android-2026/Group_26/commit/14cc4f4), [Timer validation](https://github.com/COMP3011J-Android-2026/Group_26/commit/1179371), [Preparation validation](https://github.com/COMP3011J-Android-2026/Group_26/commit/1beb639), [Review and preparation UI](https://github.com/COMP3011J-Android-2026/Group_26/commit/612cf33).

### Student 3
- **Name:** Hu Zhuoxu
- **GitHub username:** `24372224`
- **Work completed:** Added weekly meal planning and grocery aggregation, refined cooking confirmations and preparation navigation, and connected Cookie dialogue and ingredient voice input to the UI.
- **Related commits:** [Weekly plan](https://github.com/COMP3011J-Android-2026/Group_26/commit/0df94a6), [Cooking controls](https://github.com/COMP3011J-Android-2026/Group_26/commit/268d619), [Cookie input](https://github.com/COMP3011J-Android-2026/Group_26/commit/41dab89), [Beta flow and UI](https://github.com/COMP3011J-Android-2026/Group_26/commit/7612d53).

## Challenges

- Move between detail, preparation and cooking without replacing an active session by accident. The app confirms when replacing a session will affect progress or an active timer.
- Preserve original recipe amounts and instructions while checking model-generated steps. Invalid timing can be removed while verified steps remain available for review.
- Separate timer expiry delivery from the in-memory cooking session. Background delivery depends on exact-alarm and notification settings. Wake-word accuracy still needs checks on the target phone.

## Verification

- The [26 November recommendation checks](personalized-recommendations-verification-2026-11-26.md) record 35 targeted JVM cases, 58 backend cases and 30 representative API 36 emulator cases at that checkpoint, with six affected UI cases rerun after wording changes.
- The [temporary-flavour follow-up](temporary-flavors-verification-2026-11-26.md) records 42 targeted JVM cases, 60 backend cases with a mock model transport and eight Android UI cases. The checkpoints each have their own build and test environment.

## Plan for Weeks 14–15

1. Improve voice handoff, recording across pauses and wake-word detection, and record the validation scope.
2. Prepare the Beta video, combined individual reports and repository materials against the teacher's instructions.
3. Check the current build and continue target-device audio, notification and account-service acceptance.

------------------------------------

# 🔵 Week 14–15 Progress

## Overall Progress

**Tasks Completed:**
- **7 December source checkpoint.** Audio fixtures at different speeds and similar phrases supplement the model tests.
- **Delivery.** The team submitted the Beta MP4 and the combined six-page individual contribution report together in one ZIP through CS Moodle. The project outline, technical decisions and this progress record cover the Beta source through [09bd6d4](https://github.com/COMP3011J-Android-2026/Group_26/commit/09bd6d4). The group APK and individual GitHub contribution update are separate submission items.
- **Verification scope.** Source and checked-in tests cover paths for session memory, account data isolation, timer alerts and the speech lifecycle. Earlier mock-provider and fixed-data runs are described above and in the [backend guide](../backend/README.md).

## Individual Contributions

### Student 1
- **Name:** Zhang Bo
- **GitHub Username:** BozLikesCats
- **Work Completed:** Restored the required format of the contribution and weekly progress documents. Updated the contribution record to reflect the individual Beta report and linked major contributions to their GitHub commits.
- **Related Commits / Pull Requests:** [Documentation format and contribution update](https://github.com/COMP3011J-Android-2026/Group_26/commit/0eaabe4).

### Student 2
- **Name:** Cao Xiang
- **GitHub Username:** xc927-code
- **Work Completed:**
- **Related Commits / Pull Requests:**

### Student 3
- **Name:** Hu Zhuoxu
- **GitHub Username:** 24372224
- **Work Completed:** Hu Zhuoxu added segmented recording for supporting speech engines and improved wake-word handling and speech clarity.
- **Related Commits / Pull Requests:** [Segmented recording](https://github.com/COMP3011J-Android-2026/Group_26/commit/e71bf27), [Wake reliability and test fixtures](https://github.com/COMP3011J-Android-2026/Group_26/commit/09bd6d4).

## Challenges

- Brief pauses could end voice input before a user finished speaking, and Hey Cookie detection needed better reliability. Supporting speech engines now combine finalized segments within one recording session; wake-word handling was refined and audio fixtures were added for checks.

## Final Project Status

- Verify a fresh APK, document target-phone audio and timer behaviour, and complete live account and sync acceptance. See [Future Improvements](technical-decisions.md#9-future-improvements) for the remaining feature scope.
