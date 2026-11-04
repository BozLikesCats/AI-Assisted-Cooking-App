# Biweekly Progress Report

## Team Information

- **Group Number:** 26
- **Project Name:** AI-assisted Cooking App

## Planning Basis

The P06 schedule superseded the 2026-10-13 schedule. Hu Zhuoxu's expanded W6 plan was authorized for implementation on 2026-10-20. P06 Beta is plan week 13. On 2026-10-20 the user confirmed calendar deadlines, including years: Alpha 2026-10-26, Beta 2026-11-16, Final 2027-01-10. Exact cutoff times were not provided; the assistant has not read the Moodle notice. The user reported no additional naming, size or submission-owner requirements and confirmed R1/R2 reviews remain pending. The older plan and completed-work entries below remain historical and do not prove this revision complete.

This report records the actual Week 06 UI work prepared with Codex assistance at Hu Zhuoxu's request. Other members' service tasks and future-week outcomes are not marked complete.

## Initial Development Plan

### Recipe card interaction update — 2026-11-04

Recipe images open a fitted, zoomable image viewer. Tapping the remaining card area opens the shared information preview; View recipe confirms navigation to the full recipe. Browse, Ingredients and Saved share the interaction, including original saved snapshots. Implementation and verification are recorded in [the card interaction report](recipe-interactions-2026-11-04.md).

Browse cards and the startup recommendation now expose the shared favorite heart directly. Saves load complete snapshots, state stays synchronized with Saved/details, and the recommendation dialog supports visible Undo/Retry feedback. The same report records the additional 30 JVM tests, phone UI regression and large-text/tablet checks.

### Recipe image preview update — 2026-11-03

Browse, Ingredients and Saved open a shared information preview when the user taps a recipe image. Native close/Back controls, touch scrolling and a View recipe action support phone use. Card text still opens details, and saved previews retain their original snapshots. Phone, tablet, large-text, error/retry and regression checks are recorded in [the image preview report](recipe-preview-2026-11-03.md).

### Recipe difficulty update — 2026-11-03

All 793 catalogue recipes now have estimated Beginner/Easy/Medium/Hard difficulty. Preferences support selecting difficulty levels; Browse and Ingredients apply them after saving. Recipe information shows distinct light green, green, yellow and red badges. Room migration 1→2 preserves existing preferences and favorites while adding difficulty selections. Rules, coverage and actual test results are recorded in [the difficulty integration report](recipe-difficulty-2026-11-03.md).

### Favorites integration update — 2026-11-03

The existing Room favorites foundation from commit `467cfcc` is now connected to recipe details, Saved, and the cooking completion screen. Favorites retain original recipe snapshots, support removal/undo, and remain visible when preferences change. Source metadata is backward-compatible JSON in the existing version-1 database. Implementation and verification, including limitations and separate process-restart evidence, are recorded in [the favorites integration report](favorites-integration-2026-11-03.md). This work was implemented with Codex at the user's request; human review and individual contribution assessment are not implied.

Historical 2026-10-13 outline (current scope is in P06):

1. **Week 6:** Engineering/UI skeleton, shared contracts and separate API/AI/voice feasibility tasks. The current implementation covers the UI task and its minimum scaffolding.
2. **Week 7:** Connect real recipes and structured AI preparation, then add the recipe review/edit workflow.

------------------------------------

# 🔵 Week 6–7 Progress

## Overall Progress

**Tasks Completed:**
- Created the native Compose project, six screens in five feature packages, navigation, shared components and replaceable fixed recipe data.
- Implemented UI-only search/filtering, ingredient chips, session-only preferences and confirmed cooking/timer-preview interactions.
- Built the debug APK, ran lint and 12 state tests, and validated phone/tablet navigation, confirmation, rotation and input flows. The separate Week 06 UI Design evidence document is no longer stored in this repository.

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
- **Name:** Hu Zhuoxu
- **GitHub Username:** 24372224
- **Work Completed:** Week 06 UI prototype and documentation, implemented with Codex assistance at the user's request. Includes minimum build/model/fixture support needed to run the screens. Human review and understanding are still to be recorded by the member.
- **Related Commits / Pull Requests:** Current working-tree changes; no commit or PR created in this task.

## Challenges

- The repository initially contained no Android project, so a minimal runnable scaffold was required for the UI task.
- Initial lint failures (an API-27-only style on minSdk 26 and Windows property escaping) were fixed. Emulator screenshot export was adapted because Gradle connected tests remove the app after testing.
- Real APIs, Room, AI enrichment, voice and actual timers remain unimplemented; prototype labels and handoff documentation make this explicit.

## Plan for Weeks 8–9

1. In week 8, integrate recipe selection, contextual voice guidance, user-confirmed step control, and recipe-based timers into the core Alpha cooking workflow.
2. Conduct initial tests of the connected workflow, including the requirement that timers start after the user confirms the starting condition and that step progression remains subject to user confirmation.
3. In week 9, connect preferences/favorites persistence, combined filtering and metadata provenance as specified by the approved plan.

------------------------------------

# 🔵 Week 8–9 Progress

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
