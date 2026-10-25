# Biweekly Progress Report

## Team Information

- **Group Number:** 26
- **Project Name:** AI-assisted Cooking App

## Planning Basis

The recorded P06 schedule supersedes the 2026-10-13 schedule and places Beta in plan week 13. On 2026-10-20 the user confirmed calendar deadlines, including years: Alpha 2026-10-26, Beta 2026-11-16, Final 2027-01-10. Exact cutoff times were not provided; the assistant has not read the Moodle notice. The user reported no additional naming, size or submission-owner requirements and confirmed R1/R2 reviews remain pending. The former `docs_we_add/` planning/evidence directory was removed in commit `a4f69e6`; its historical contents remain in Git history. The [Project Outline](project-outline.md) retains the recorded plan.

This report covers source changes through `bb38de9` (2026-10-25), including all three members' recorded contributions, followed by the explicitly requested account implementation in the current working tree. Dated implementation, historical verification and this review's checks are distinguished below. Future-week plans and empty progress sections remain unchanged.

## Initial Development Plan

Historical 2026-10-13 outline (current scope is in P06):

1. **Week 6:** Engineering/UI skeleton, shared contracts and separate API/AI/voice feasibility tasks. The initial implementation covered the UI task and its minimum scaffolding.
2. **Week 7:** Connect real recipes and structured AI preparation, then add the recipe review/edit workflow.

------------------------------------

# 🔵 Week 6–7 Progress

## Overall Progress

**Tasks Completed:**
- Created the native Compose project, six screens in five feature packages, navigation, shared components and replaceable fixed recipe data.
- Implemented UI-only search/filtering, ingredient chips, session-only preferences and confirmed cooking/timer-preview interactions.
- The initial UI work recorded a successful debug build, lint, 12 state tests and phone/tablet interaction checks. Original Week 06 evidence is retained in Git history before `a4f69e6`; these are historical results, not a pass for the current revision.

### Completed implementation update — 2026-10-25

- Connected production Browse to TheMealDB for name/category searches, categories, images and lazy detail lookup, with loading/error/retry handling and cancellation of superseded searches. Original instructions remain available for manual review.
- Added data/domain search operations and unit-test sources for multiple required ingredients, area, exclusions, combined criteria, bounded missing ingredients and dietary ingredient rules. Added instruction-to-step parsing. These advanced use cases are not called by the current Browse or What Can I Cook screens; the latter still matches recipes loaded in the session.
- Implemented editable recipe review, source provenance, validation, replacement confirmation and an independent cooking snapshot. Updated recipe and cooking layouts and isolated prototype scenarios.
- Connected real in-process countdowns to user-confirmed start conditions. Start, cancel, finish, step changes and session replacement invalidate obsolete AI context; timer expiry keeps the current step unchanged. Countdown ticks alone do not invalidate a request.
- Added HTTPS AI requests, strict response validation, cancellation, stale-response rejection and at most one manual retry. `askCooking` uses the Alpha contract. Client flows for `prepareRecipe` and `extractIngredients` exist, but the gateway implements only `askCooking`.
- Implemented button-triggered English speech recognition, editable transcription and manual TTS, plus permission/lifecycle fallback handling. Fixed old transcription overwriting edited input and latest-answer playback selecting local messages. Added local CameraX preview/manual-frame capture; no visual AI analysis is implemented.
- Implemented the Python gateway and persistent SQLite call ledger. Deployed a systemd/Caddy HTTPS service on 2026-10-24 in `closed-no-model` mode, as recorded in the [deployment record](online-deployment-2026-10-24.md).

### Verification and evidence

| Date / scope | Recorded result | Limit |
|---|---|---|
| 2026-10-23 first live connectivity | [Sanitized capture](../gateway/evidence/first-connectivity.json): one synthetic WAITING request through a local HTTP gateway to Beijing `qwen3.8-flash`; HTTP 200, `finishReason=stop`, 603 input / 56 output tokens, 2250 ms. | Fixed input, not an Android session. Billing remains unverified; the one-attempt allowance was consumed. `AlphaAiContractTest` retains offline replay of the response. |
| 2026-10-23 client handoff | The historical `b501d56` handoff recorded 109 JVM cases (97 passed, 12 live-API cases skipped), lint with no errors, APK builds and 10 emulator regressions passing. | These results describe that earlier workspace. Voice/camera and the joint recipe-flow AI response used test doubles; they are not physical-device voice acceptance or current-revision results. |
| 2026-10-24 deployment | [Verification JSON](../gateway/evidence/online-deployment-20261024/verification.json): 26 gateway offline tests passed on the server; public HTTPS health/auth checks and service restart passed; ledger unchanged; zero new model calls. | The migrated earlier round is recorded as COMPLETE, used 4/4; this summary does not contain its individual response/semantic acceptance evidence. The new URL was not accepted end-to-end in the formal Android client, and physical-device voice was not tested. This review did not recheck the live server. |
| 2026-10-25 documentation review at `bb38de9` | Source, callers, commits and retained evidence inspected. Ran `:app:testDebugUnitTest` with JDK 17, `--offline --no-daemon`, and `THEMEALDB_LIVE_TESTS=false`. | **Blocked at test compilation:** `TheMealDbRecipeSearchDataSourceTest.kt:86,109` supplies `TheMealDbRecipeSearchDataSource` where the use cases require `RecipeDataSource`. No test cases executed in this run; earlier XML reports are not current passes. No AI or live-recipe call was made. |

### Subsequent account implementation — 2026-10-25

**Historical rollback:** the user subsequently requested removal of this
implementation while retaining docs. The account code/database/package are no
longer present; the results below describe only that reverted implementation.

At the user's explicit request, added account/password registration and login, case-insensitive username uniqueness, transactional replacement of the single active device session, logout and server-side session validation. Implemented the Android sign-in/registration gate, Settings account controls, Keystore-encrypted session persistence and per-account UI state cleanup. Initialized a separate local SQLite account database with no sample users and user-owned preference/favorite tables; their save/load UI and APIs remain unimplemented. These are current working-tree changes prepared with Codex assistance, not new attributed team commits.

Verification: **32/32 Python tests passed; Android JVM: 182 cases, 170 passed and 12 opt-in network cases skipped; three emulator account/Keystore tests passed; debug app/test APKs and Lint passed with no errors.** The earlier search-test compile failure was resolved by updating its two calls to the current production `RecipeDataSource` adapter. Emulator evidence uses a fake account server and does not establish remote HTTPS acceptance. Screenshots are retained locally under `app/app/build/account-verification/`.

The account-enabled release has **not been deployed to the remote server**. Remote access information and subsequent HTTPS/device acceptance are still required. AI calls remain closed; no model request or account creation on the live server was performed.

## Individual Contributions

### Student 1
- **Name:** Zhang Bo
- **GitHub Username:** BozLikesCats
- **Work Completed:** TheMealDB API/DTO/mapping implementation, cooking models, timer manager, advanced recipe-search use cases, dietary ingredient rules and instruction-to-step parsing, with unit-test sources. Advanced search remains a data/domain implementation rather than a connected UI feature.
- **Related Commits / Pull Requests:** `90a18d0`, `251bcb4`, `83426e2`, `c066cdb`, `0bb8fab`, `c7cad00`, `cc062c0`, `789d3f2`, `9411935`, `384a95d`, `bb38de9`.

### Student 2
- **Name:** Cao Xiang
- **GitHub Username:** xc927-code
- **Work Completed:** AI contracts/client/parsing and request handling, speech/TTS and local camera interfaces, cooking countdown integration, Alpha context/voice fixes, askCooking gateway, persistent call ledger and closed-mode HTTPS deployment.
- **Related Commits / Pull Requests:** `5fc6481`, `fba8176`, `b501d56`, `f080070`, `202301f`.

### Student 3
- **Name:** Hu Zhuoxu
- **GitHub Username:** 24372224
- **Work Completed:** Compose project/navigation, review/editing and cooking snapshot flow, prototype/visual scenarios and UI verification tools, Preferences/Settings layouts, online browsing/detail/photo integration and cooking-screen refinements. The initial UI work was prepared with Codex assistance; individual review and understanding are not inferred from commits.
- **Related Commits / Pull Requests:** `3649cd9`, `2eac048`, `68b20ea`, `fb151ba`, `ff7dcc6`, `2f8cd74`.

## Challenges

- The repository initially contained no Android project, so a minimal runnable scaffold was required for the UI task.
- Initial lint failures (an API-27-only style on minSdk 26 and Windows property escaping) were fixed. Emulator screenshot export was adapted because Gradle connected tests remove the app after testing.
- Room-backed favorites/preferences and cooking-session persistence remain unimplemented. The gateway's SQLite budget ledger does not provide Android user-data storage.
- Advanced-search UI integration, live recipe-preparation/ingredient-extraction routes, automatic background/lock-screen reminders and physical-device voice acceptance remain incomplete. The deployed service was recorded with model calls closed.
- The earlier documentation review left the search-test compile error unchanged. The subsequent account task corrected the two outdated test-adapter calls and completed the JVM suite as recorded above; this did not change recipe-search production behavior.

## Plan for Weeks 8–9

1. In week 8, integrate recipe selection, contextual voice guidance, user-confirmed step control, and recipe-based timers into the core Alpha cooking workflow.
2. Conduct initial tests of the connected workflow, including the requirement that timers start after the user confirms the starting condition and that step progression remains subject to user confirmation.
3. In week 9, connect preferences/favorites persistence, combined filtering and metadata provenance as specified by the approved plan.

------------------------------------

# 🔵 Week 8–9 Progress

## Overall Progress

**Tasks Completed:**
- Implemented the requested Week 9 local-storage subset with Room: persist/reset preferences, save and remove recipe snapshots, list and open Saved recipes offline, and explicitly retain accepted edited steps and timer definitions for future cooking sessions. Reads/writes have visible failure handling; removing a favorite does not change the active cooking snapshot. This does not complete preference-aware filtering, visual correction, cloud accounts or active-session persistence.
- Validation on 2026-10-25: 168 JVM cases passed and 12 opt-in network cases skipped; two API 36 emulator tests passed using a real disk-backed Room database and fixed recipe/device inputs. Verified database/Activity reopen, deduplication, offline access, edited-step restoration and removal; debug/test APKs and Lint passed. Screenshots/logs are local build artifacts under `app/app/build/room-verification/`. The two obsolete search-test adapter calls were corrected for this run.

## Individual Contributions

### Student 1
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

### Student 2
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

### Student 3
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

## Challenges

-

## Plan for Weeks 10–11

1. In week 10, implement ingredient extraction, candidate retrieval, preference-aware ranking and the connected recommendation UI.
2. In week 11, connect persisted timer scheduling, lock-screen notifications and direct speech reminders, including permission and notification-return flows.
3. Reach the feature-complete target for week 12 Beta validation; official submission dates remain subject to course notices.

------------------------------------

# 🔵 Week 10–11 Progress

## Overall Progress

**Tasks Completed:**
-
-

## Individual Contributions

### Student 1
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

### Student 2
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

### Student 3
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

## Challenges

-

## Plan for Weeks 12–13

1. Complete Beta lifecycle/error/integration validation in week 12, following the feature-complete week 11 target.
2. Use week 13 for feedback, multi-turn stability and regression fixes. Official deadlines remain subject to the course notice.
3. Validate recipe recommendations, contextual guidance, confirmed step control, timers and spoken reminders.

------------------------------------

# 🔵 Week 12–13 Progress

## Overall Progress

**Tasks Completed:**
-
-

## Individual Contributions

### Student 1
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

### Student 2
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

### Student 3
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

## Challenges

-

## Plan for Weeks 14–15

1. In week 14, refine the UI, improve usability, and address remaining interaction issues.
2. In week 15, complete final testing of the application and address the remaining issues identified by that testing.
3. Complete project documentation and demonstration preparation, and prepare the application, source code, and submission materials for the confirmed final deadline.

------------------------------------

# 🔵 Week 14–15 Progress

## Overall Progress

**Tasks Completed:**
-
-

## Individual Contributions

### Student 1
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

### Student 2
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

### Student 3
- **Name:**
- **GitHub Username:**
- **Work Completed:**
- **Related Commits / Pull Requests:**

## Challenges

-

## Final Project Status

-
