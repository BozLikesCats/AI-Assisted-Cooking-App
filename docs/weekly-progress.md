# Biweekly Progress Report

## Team Information

- **Group Number:** 26
- **Project Name:** AI-Assisted Cooking

------------------------------------

# 🔵 Week 6–7 Progress

## Overall Progress

**Tasks Completed:**
- Established the Kotlin/Compose Android project, navigation, shared screens, state/event contracts and fixed recipe demonstrations during Weeks 6–7 (2026-10-12 to 2026-10-25).
- Added recipe mapping, ingredient/cuisine/diet search, source-preserving step review, confirmed cooking handoff, an application-controlled timer and an early AI gateway/configuration workflow. Prototype navigation, confirmation, rotation and layout were exercised for those versions.

## Individual Contributions

### Student 1
- **Name:** Zhang Bo
- **GitHub Username:** BozLikesCats
- **Work Completed:** Implemented timer logic, multi-ingredient search, area and excluded-ingredient filters, and recipe step conversion.
- **Related Commits / Pull Requests:** `c066cdb`, `0bb8fab`, `c7cad00`, `bb38de9`.

### Student 2
- **Name:** Cao Xiang
- **GitHub Username:** xc927-code
- **Work Completed:** Integrated the early AI network/gateway and configuration workflow.
- **Related Commits / Pull Requests:** `b501d56`, `202301f`.

### Student 3
- **Name:** Hu Zhuoxu
- **GitHub Username:** 24372224
- **Work Completed:** Built the initial main screens, navigation and recipe UI integration.
- **Related Commits / Pull Requests:** `2eac048`, `ff7dcc6`.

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

## Individual Contributions

### Student 1
- **Name:** Zhang Bo
- **GitHub Username:** BozLikesCats
- **Work Completed:** Implemented Room storage for favorites and preferences and added English/Chinese string resources.
- **Related Commits / Pull Requests:** `467cfcc`, `0539283`, `9a7cb62`, `75b4af9`, `849c252`, `436b6b3`.

### Student 2
- **Name:** Cao Xiang
- **GitHub Username:** xc927-code
- **Work Completed:** Integrated direct AI and voice interaction, the startup recipe suggestion, Shopping and preparation.
- **Related Commits / Pull Requests:** `94ce617`, `8b45ffe`, `e855dcb`, `5205324`, `cec6012`, `191d17c`, `f5c0e95`, `1c8edfe`.

### Student 3
- **Name:** Hu Zhuoxu
- **GitHub Username:** 24372224
- **Work Completed:** Developed the preference UI, saving interactions and recipe screen components and connected them to the app flow.
- **Related Commits / Pull Requests:** `3ea5bca`, `ac7ea9a`, `355481f`, `ed44b9f`.

## Challenges

- `PrototypeUiTest#preferencesIngredientsAndErrorRecovery` still times out waiting for Browse after returning from Ingredients. One online recipe/image service case was skipped, and real microphone/TTS and model availability remain separate checks.
- Room runtime/KTX resolved to 2.8.5 while the compiler/plugin were declared at 2.7.2; the team still needs to align these versions.
- The production model connection replaced the earlier gateway, while temporary key expiry and direct-provider error handling became client responsibilities. Background/lock-screen timer delivery was not implemented.

## Plan for Weeks 10–11

1. Diagnose the navigation failure, rerun the affected flow and review Room declaration/runtime alignment.
2. Validate real-device voice and optional model paths, including permission and error handling; rehearse the connected recipe-to-cooking and Shopping demonstration.
3. Receive the Week 11 in-person Alpha feedback, record the outcomes and prepare for the planned Beta on 2026-11-16.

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

1.
2.
3.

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

1.
2.
3.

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