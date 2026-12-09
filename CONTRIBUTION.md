# Individual Contribution Report

## Team Information

- **Group Number:** 26
- **Project Name:** AI-Assisted Cooking
- **Repository Link:** [Group_26](https://github.com/COMP3011J-Android-2026/Group_26)

------------------------------------

# 🔵 Student 1

- **Name:** Zhang Bo
- **Student ID:** 24107701
- **GitHub Username:** BozLikesCats (commits use the author name BozLikeCats)

## Main Responsibilities

- Recipe API and data conversion, advanced search, local storage and timers; later, cooking-session AI memory and actions and local wake-word detection.

## Main Contributions

- Helped define the AI-assisted cooking direction and documented the principle that AI proposes actions while the app owns execution and state. [Technical direction](https://github.com/COMP3011J-Android-2026/Group_26/commit/1595a74).
- Implemented cooking-session memory for dialogue, verified notes and actions. Requests include the current recipe, step and timer with up to six recent turns/4,000 characters, 12 notes, 20 earlier user turns/2,500 characters and eight recent actions. Restarting creates a separate session. [Session memory](https://github.com/COMP3011J-Android-2026/Group_26/commit/c560c5a).
- Added JSON action parsing for step changes and timer start, pause, resume and cancellation. The app checks type, parameters and context before applying controls; explicit English commands can also be recognized locally. [Structured actions](https://github.com/COMP3011J-Android-2026/Group_26/commit/b136ec4), [Additional commands](https://github.com/COMP3011J-Android-2026/Group_26/commit/b3de56b), [Local commands](https://github.com/COMP3011J-Android-2026/Group_26/commit/40e0740).
- Built the timer model and countdown manager, then added a one-time expiry sound and background delivery through AlarmManager, a receiver and notifications. Handled permissions, cancellation, foreground/background transitions and consecutive alerts. [Timer model](https://github.com/COMP3011J-Android-2026/Group_26/commit/c066cdb), [Alert sound](https://github.com/COMP3011J-Android-2026/Group_26/commit/fdd5df9), [Background reminders](https://github.com/COMP3011J-Android-2026/Group_26/commit/34f282b).
- Integrated local Hey Cookie detection and microphone capture with the existing speech input while cooking is foregrounded; detection pauses during recognition or playback. [Wake-word integration](https://github.com/COMP3011J-Android-2026/Group_26/commit/1ba5f4a).
- Added Room entities, DAOs and Flow-backed repositories for complete favourite recipe snapshots and saved preferences. [Room storage](https://github.com/COMP3011J-Android-2026/Group_26/commit/467cfcc).
- Connected TheMealDB, paired ingredient and measure fields, skipped empty ingredients and parsed varied instruction formats into steps while preserving the original text. The frontend member built the step-card display. [API integration](https://github.com/COMP3011J-Android-2026/Group_26/commit/90a18d0), [Mapping](https://github.com/COMP3011J-Android-2026/Group_26/commit/83426e2), [Step parsing](https://github.com/COMP3011J-Android-2026/Group_26/commit/bb38de9).
- Implemented multi-ingredient, area, exclusion, missing-ingredient and combined searches with dietary checks. Candidate sets are combined before checking details; uncertain evidence remains unverified, and protein-source detection is not a verified high-protein nutrition claim. [Multiple ingredients](https://github.com/COMP3011J-Android-2026/Group_26/commit/0bb8fab), [Area/exclusions](https://github.com/COMP3011J-Android-2026/Group_26/commit/c7cad00), [Combined search](https://github.com/COMP3011J-Android-2026/Group_26/commit/cc062c0), [Missing ingredients](https://github.com/COMP3011J-Android-2026/Group_26/commit/789d3f2), [Dietary checks](https://github.com/COMP3011J-Android-2026/Group_26/commit/9411935).
- **Technical challenges and solutions:**
  - Stateless AI requests lose earlier constraints, while full history grows without bound. I selected recent turns, older user statements, notes and actions separately, with limits.
  - Model output can contain false memories or arrive after the cooking context has changed. I checked remembered quotes against the latest user question and rejected stale replies that no longer match the current session or step.
  - AI cannot call app functions directly, and a natural-language reply may omit the requested operation. I defined a JSON action format, then made the app parse and validate the action type, parameters and current cooking context before invoking step or timer controls and applying required confirmations. Explicit English commands also have local parsing.
  - TheMealDB uses separate ingredient/measure fields and inconsistent instruction layouts. I mapped and parsed them independently, kept the original text and stored complete favourite snapshots.
  - The free API cannot evaluate every combined search. I intersected candidate IDs, then checked details; ambiguous or missing data remains unverified.
  - Wake-word detection, recognition and TTS need coordinated resource cleanup. Background reminders require an alarm handover, cancellation and permissions; they do not recover a cooking session after process death or reboot.
- **Learning outcomes:** I learned to bound AI context and keep app-owned execution separate from AI proposals; handle Kotlin data, serialisation and stale asynchronous results; use Room, DAOs, repositories and Flow; integrate AudioRecord, native models, alarms and notifications; and test uncertain search results and timer behaviour.

## Important Commits / Pull Requests

- [Project decisions](https://github.com/COMP3011J-Android-2026/Group_26/commit/1595a74), [TheMealDB API](https://github.com/COMP3011J-Android-2026/Group_26/commit/90a18d0), [Advanced search](https://github.com/COMP3011J-Android-2026/Group_26/commit/cc062c0), [Room storage](https://github.com/COMP3011J-Android-2026/Group_26/commit/467cfcc).
- [Session memory](https://github.com/COMP3011J-Android-2026/Group_26/commit/c560c5a), [AI actions](https://github.com/COMP3011J-Android-2026/Group_26/commit/b136ec4), [Hey Cookie](https://github.com/COMP3011J-Android-2026/Group_26/commit/1ba5f4a), [Timer alerts](https://github.com/COMP3011J-Android-2026/Group_26/commit/34f282b).

------------------------------------

# 🔵 Student 2

- **Name:** Cao Xiang
- **Student ID:** 24107712
- **GitHub Username:** xc927-code

## Main Responsibilities

- AI dialogue and voice, including model connection, prompts and structured parsing; later, preparation, recipe discovery, Shopping, bilingual support and recommendations.

## Main Contributions

- Built the early AI gateway and direct model client with prompts, response parsing, cancellation, timeouts, bounded retry and stale-result checks. [Gateway](https://github.com/COMP3011J-Android-2026/Group_26/commit/b501d56), [Direct client](https://github.com/COMP3011J-Android-2026/Group_26/commit/94ce617).
- Added authenticated account AI endpoints, server-held credentials, usage limits, duplicate-request handling and service-status feedback. [Account AI](https://github.com/COMP3011J-Android-2026/Group_26/commit/5c8595e), [Cutoff](https://github.com/COMP3011J-Android-2026/Group_26/commit/76fe8a0), [Status](https://github.com/COMP3011J-Android-2026/Group_26/commit/c8716b6).
- Connected Android speech recognition, text-to-speech and microphone permissions to cooking, with callback and lifecycle handling and manual controls. [Voice](https://github.com/COMP3011J-Android-2026/Group_26/commit/e855dcb), [Callbacks](https://github.com/COMP3011J-Android-2026/Group_26/commit/05586c5).
- Added natural-language ingredient extraction and multi-turn Cookie search for ingredients, cuisine, time, difficulty, flavour and diet. [Extraction](https://github.com/COMP3011J-Android-2026/Group_26/commit/4dc8b21), [Multi-turn search](https://github.com/COMP3011J-Android-2026/Group_26/commit/ed06700).
- Implemented editable AI preparation and equipment suggestions and connected selected missing ingredients to Shopping. [Preparation](https://github.com/COMP3011J-Android-2026/Group_26/commit/f5c0e95), [Shopping handoff](https://github.com/COMP3011J-Android-2026/Group_26/commit/1c8edfe), [Suggestions panel](https://github.com/COMP3011J-Android-2026/Group_26/commit/612cf33).
- Implemented AI step organisation, draft review against original instructions, step editing and timing validation. [Organisation](https://github.com/COMP3011J-Android-2026/Group_26/commit/62406f6), [Editor](https://github.com/COMP3011J-Android-2026/Group_26/commit/14cc4f4), [Timer validation](https://github.com/COMP3011J-Android-2026/Group_26/commit/1179371).
- Added persistent Shopping with editing, purchased state, grouping and duplicate handling, preserving manual edits on refresh. [Shopping](https://github.com/COMP3011J-Android-2026/Group_26/commit/cec6012), [Editing](https://github.com/COMP3011J-Android-2026/Group_26/commit/191d17c), [Preserve edits](https://github.com/COMP3011J-Android-2026/Group_26/commit/75d06aa).
- Extended bilingual resources into language switching, translated catalogue content, AI replies, search and speech. [Bilingual app](https://github.com/COMP3011J-Android-2026/Group_26/commit/5257967), [Search/voice](https://github.com/COMP3011J-Android-2026/Group_26/commit/572b8d0), [Translations](https://github.com/COMP3011J-Android-2026/Group_26/commit/c44068a).
- Added preference handling, startup suggestions and personalised ranking using favourites, history and temporary search conditions. [Preferences](https://github.com/COMP3011J-Android-2026/Group_26/commit/58460a3), [Startup](https://github.com/COMP3011J-Android-2026/Group_26/commit/5205324), [Ranking](https://github.com/COMP3011J-Android-2026/Group_26/commit/4b00d7a), [Search feedback](https://github.com/COMP3011J-Android-2026/Group_26/commit/24f36cf).
- Added model and endpoint tests and maintained project contribution and technical-decision records. [Client tests](https://github.com/COMP3011J-Android-2026/Group_26/commit/94ce617), [Endpoint tests](https://github.com/COMP3011J-Android-2026/Group_26/commit/5c8595e), [Project records](https://github.com/COMP3011J-Android-2026/Group_26/commit/a8edd79).
- Integrated CameraX local preview and single-frame capture with permissions and resource cleanup. [CameraX](https://github.com/COMP3011J-Android-2026/Group_26/commit/5fc6481).
- **Technical challenges:** I defined task-specific contracts and source checks for uncertain model output; cancelled requests and rejected delayed replies after context changes; coordinated speech language and lifecycle cleanup; separated temporary search criteria from saved preferences; and protected manual Shopping edits when ingredients or amounts were refreshed.
- **Learning outcomes:** I learned to validate AI contracts on the client and server, pair coroutine cancellation with context checks, coordinate Android speech and localisation, use Room and source identities for persistent data, and distinguish fixed-data tests from live model and device acceptance. Camera preview work also applied lifecycle-aware capture and cleanup.

## Important Commits / Pull Requests

- [AI gateway](https://github.com/COMP3011J-Android-2026/Group_26/commit/b501d56), [Account AI](https://github.com/COMP3011J-Android-2026/Group_26/commit/5c8595e), [Native voice](https://github.com/COMP3011J-Android-2026/Group_26/commit/e855dcb), [Cookie search](https://github.com/COMP3011J-Android-2026/Group_26/commit/ed06700).
- [Preparation](https://github.com/COMP3011J-Android-2026/Group_26/commit/f5c0e95), [Step organisation](https://github.com/COMP3011J-Android-2026/Group_26/commit/62406f6), [Shopping](https://github.com/COMP3011J-Android-2026/Group_26/commit/cec6012), [Bilingual support](https://github.com/COMP3011J-Android-2026/Group_26/commit/5257967), [Recommendations](https://github.com/COMP3011J-Android-2026/Group_26/commit/4b00d7a), [CameraX](https://github.com/COMP3011J-Android-2026/Group_26/commit/5fc6481).

------------------------------------

# 🔵 Student 3

- **Name:** Hu Zhuoxu
- **Student ID:** 24107721
- **GitHub Username:** 24372224

## Main Responsibilities

- Compose screens, navigation and user interactions; later, accounts and sync, personal recipes, meal planning and voice-interface improvements.

## Main Contributions

- Built the screen and navigation foundation, shared UI components and recipe entry flow. [Structure](https://github.com/COMP3011J-Android-2026/Group_26/commit/3649cd9), [Main screens](https://github.com/COMP3011J-Android-2026/Group_26/commit/2eac048), [Recipe UI](https://github.com/COMP3011J-Android-2026/Group_26/commit/ff7dcc6).
- Improved original-instruction display, review, cooking controls and visible step/timer interactions. [Recipe UI](https://github.com/COMP3011J-Android-2026/Group_26/commit/2f8cd74), [Cooking controls](https://github.com/COMP3011J-Android-2026/Group_26/commit/268d619).
- Integrated preferences, saved-versus-draft choices and save/discard interactions into Browse and Ingredients. [Cuisine](https://github.com/COMP3011J-Android-2026/Group_26/commit/e1c711c), [Preferences](https://github.com/COMP3011J-Android-2026/Group_26/commit/3ea5bca), [Save flow](https://github.com/COMP3011J-Android-2026/Group_26/commit/ac7ea9a).
- Improved favourite actions, recipe previews, image viewing and saved-recipe interactions. [Menu](https://github.com/COMP3011J-Android-2026/Group_26/commit/de80ea2), [Saving](https://github.com/COMP3011J-Android-2026/Group_26/commit/355481f).
- Added account registration/sign-in, offline sync and personal recipes. [Accounts/sync](https://github.com/COMP3011J-Android-2026/Group_26/commit/aec4dc4), [Personal recipes](https://github.com/COMP3011J-Android-2026/Group_26/commit/9ff24bc), [Preference filtering](https://github.com/COMP3011J-Android-2026/Group_26/commit/b0b3186).
- Added weekly meal planning and grocery aggregation. [Weekly plans](https://github.com/COMP3011J-Android-2026/Group_26/commit/0df94a6).
- Connected Cookie dialogue and ingredient voice input to the UI and refined the Beta cooking flow. [Cookie input](https://github.com/COMP3011J-Android-2026/Group_26/commit/41dab89), [Beta flow](https://github.com/COMP3011J-Android-2026/Group_26/commit/7612d53).
- Improved recording across speech pauses and wake-word handling, with test fixtures. [Segmented recording](https://github.com/COMP3011J-Android-2026/Group_26/commit/e71bf27), [Wake reliability](https://github.com/COMP3011J-Android-2026/Group_26/commit/09bd6d4).
- **Learning outcomes:** Compose navigation and state/event flow; separating original recipe data from editable drafts; observing Room/Flow updates while protecting unsaved choices; and checking UI and navigation behaviour on an emulator.

## Important Commits / Pull Requests

- [Initial UI](https://github.com/COMP3011J-Android-2026/Group_26/commit/3649cd9), [Preferences](https://github.com/COMP3011J-Android-2026/Group_26/commit/3ea5bca), [Saved UI](https://github.com/COMP3011J-Android-2026/Group_26/commit/355481f).
- [Accounts/sync](https://github.com/COMP3011J-Android-2026/Group_26/commit/aec4dc4), [Personal recipes](https://github.com/COMP3011J-Android-2026/Group_26/commit/9ff24bc), [Weekly plans](https://github.com/COMP3011J-Android-2026/Group_26/commit/0df94a6).
- [Beta UI](https://github.com/COMP3011J-Android-2026/Group_26/commit/7612d53), [Speech segments](https://github.com/COMP3011J-Android-2026/Group_26/commit/e71bf27), [Wake reliability](https://github.com/COMP3011J-Android-2026/Group_26/commit/09bd6d4).

------------------------------------

# Final Contribution Summary

| Student | Main Contribution | Contribution Level |
|---|---|---|
| Zhang Bo | Recipe data/search, Room storage, cooking AI memory/actions, wake word and timers | |
| Cao Xiang | AI service/voice, preparation, Shopping, localisation and recommendations | |
| Hu Zhuoxu | UI/navigation, accounts/sync, personal recipes, meal planning and speech interaction | |

------------------------------------

# Team Comments

**How were responsibilities divided among the team?**

- Zhang Bo focused on recipe data/search, storage and timer state, then added AI memory/actions and wake-word detection. Cao Xiang focused on model and voice integration, preparation, Shopping, bilingual behaviour and recommendations. Hu Zhuoxu focused on UI/navigation, then integrated accounts/sync, personal recipes, meal planning and speech interactions.

**Any additional comments about teamwork or individual contribution?**

- Contribution levels require agreement by the team; this document does not assign percentages or grades. Each member should be able to explain the linked work.
