# Project Outline

Group 26 Beta scope reflects the [7 December 2026 source snapshot](https://github.com/COMP3011J-Android-2026/Group_26/commit/09bd6d4). See [Weekly Progress](weekly-progress.md) for milestones and [Technical Decisions](technical-decisions.md) for architecture and verification.


## 1. Application Information


### Application Name

AI-Assisted Cooking.


### Application Category

Food & Drink (Other).


---

# 2. About the Application


## Project Idea Description

AI-Assisted Cooking helps students and young adults learning to cook independently. Users can find recipes using available ingredients and preferences, check the original instructions, prepare ingredients and equipment, and ask questions about the current cooking step. Voice input and spoken guidance reduce repeated screen interaction while text and buttons remain available when voice or network access fails. The application keeps cooking progress and timers under app control rather than letting an AI answer change them directly.


## Main Objectives

1. Help users find suitable recipes using ingredients, time, flavour, diet, cuisine and difficulty.

2. Provide contextual questions and explanations tied to the reviewed recipe, current step and recent conversation.

3. Connect recipe review, preparation, shopping and app-controlled cooking, with account-scoped storage for saved work.

4. Let users keep personal recipe versions, schedule meals and continue supported tasks offline.


---

# 3. Similar / Related Applications


| Application Name | Description | Similar Features | Limitations / Improvement Opportunities | Link |
|---|---|---|---|---|
| Allrecipes | Recipe platform. | Recipe and ingredient search, ratings, reviews and saved recipes. | Connect recipe discovery with reviewed cooking steps and contextual questions in our app. | https://www.allrecipes.com/ |
| Tasty | Recipe and cooking-guidance application. | Videos, step-by-step cooking, saved recipes, filters, time-based suggestions and an AI assistant described in its iOS listing. | Connect preparation, current-step context and explicit confirmation in one Android flow. | https://play.google.com/store/apps/details?id=com.buzzfeed.tasty ; https://apps.apple.com/us/app/tasty-recipes-cooking-videos/id1217456898 |
| SideChef | Guided cooking application. | Photos, videos, voice commands, preference filters, meal planning and shopping lists. | Preserve reviewed instructions and cooking state during questions, retries and interruptions. | https://www.sidechef.com/download/ |


## Analysis of Existing Applications

Related applications offer recipe discovery, saved recipes, step guidance, voice control, shopping lists and AI assistance. Our project connects local recipe matching, review of original instructions, preparation suggestions, missing-ingredient shopping and contextual voice/text questions with application-controlled steps and timers.


---

# 4. Proposed Features


## Feature 1

Description:

Discover recipes through name/category search, preferences and available ingredients. Show ingredients that are available or missing, and offer one local time-of-day recipe suggestion.

Technical implementation approach:

The app searches a packaged snapshot of 793 TheMealDB recipes dated 2026-10-30. Users can enter ingredients manually or use Cookie to gather ingredients, cuisine, time, difficulty, flavour and diet over several turns. The app applies these conditions to the local catalogue, reports available and missing ingredient names, and shows when evidence is insufficient. Quantities are available in recipe details and Shopping. The startup suggestion uses saved preferences, time of day, favourites and recommendation feedback. Ingredient search uses additional signals from browsing and cooking history. The app explains its recommendations, and recipe images load from the image service.


## Feature 2

Description:

Review original instructions, edit working steps, check preparation tasks, add needed ingredients to Shopping and follow a confirmed cooking session with one timer.

Technical implementation approach:

Preserve the original recipe separately from an accepted review snapshot. For supported catalogue recipes, users can organise steps with AI, check them against the source, and adopt a draft. Preparation starts with the reviewed ingredients and supports editable tasks, equipment suggestions and adding selected missing ingredients to Shopping. Users can edit and reorder steps, and set timers, heat settings and completion cues in personal versions. Actions that would cancel an active timer or end a cooking session require confirmation. Android can deliver expiry reminders in the background when exact alarms and timer notifications are enabled. The active session and countdown state are held in memory.


## Feature 3

Description:

Ask questions about the current cooking step using text or voice, hear available spoken answers, and save preferences and favorite recipes for later use.

Technical implementation approach:

Signed-in cooking questions use the account AI service. A request includes the reviewed recipe, current step, timer and selected conversation history from the current cooking session. The app validates proposed actions and applies its own step and timer rules. Android speech recognition and text-to-speech support English and Simplified Chinese, with manual alternatives. The local Hey Cookie wake word opens voice input while the cooking screen is active and idle. The cooking screen also supports local camera preview and a temporary still frame.

## Additional Beta Features

- Email registration, verification and password reset, with account-scoped Room storage and queued synchronization for offline writes.
- Saved recipes and editable My Recipes versions that retain their original source. Cooking uses its own snapshot.
- Weekly meal planning for breakfast, lunch and dinner, with a grocery view that aggregates scheduled ingredients.
- English and Simplified Chinese interface resources, recipe catalogue search, and compatible AI and voice responses.


---

# 5. Application Design Approach


## Data Input

Description:

Users enter preferences, available ingredients, reviewed steps, preparation checks, Shopping edits and cooking questions. They select recipes and confirm controls. The app also uses native speech recognition, camera capture, the packaged TheMealDB catalogue and optional model requests. Camera capture does not currently perform automatic visual recognition.


---

## Data Processing

Description:

The app maps source data into recipe models, parses instructions into reviewable steps, filters and ranks local recipes, and identifies available or missing ingredient names. It validates optional AI drafts and preparation suggestions, deduplicates Shopping entries, aggregates planned meals and applies the cooking step and timer rules. Users can inspect the original instructions and see which timing details are estimates.


---

## Data Storage

Description:

Room schema version 5 stores account-scoped preferences, favourite snapshots, personal recipes, Shopping, meal plans, recommendation data and pending sync operations. An authenticated FastAPI/SQLite service synchronizes supported records. An unexpired account session permits offline work. Cooking sessions, conversation history and review/preparation drafts remain in memory. The bundled recipe catalogue can be searched locally.


---

## Data Output / User Interface

Description:

Compose presents Browse, Ingredients, Saved, My Recipes, Shopping, weekly meal planning, Preferences, Settings, recipe review, preparation and cooking. Users can check their source recipe, see available and missing ingredients, hear spoken guidance, monitor timers and receive an expiry notification when the platform permits it.


---

# 6. Open Source Code, Libraries, APIs, and Tools


| Resource | Purpose | Link | License |
|---|---|---|---|
| TheMealDB | Source of the dated recipe snapshot, source links and remote image URLs. | https://www.themealdb.com/api.php | To confirm. |
| Alibaba Cloud Model Studio | Optional account-backed cooking questions, ingredient and search interpretation, recipe-step organisation and preparation suggestions. | [Account AI setup](../backend/README.md#account-ai) | Service terms apply. |
| Kotlin, Jetpack Compose, Material 3, AndroidX Navigation/ViewModel | Android UI, navigation and state architecture. | — | To confirm. |
| Room, Coroutines/Flow | Persistent data and asynchronous/observable state. | — | To confirm. |
| Retrofit, OkHttp, kotlinx.serialization, Coil, CameraX | Network/structured data, remote images and camera capture. | — | To confirm. |
| Android speech recognition and text-to-speech | Native voice input and spoken output. | Android platform APIs. | To confirm. |
| WorkManager and sherpa-onnx | Network-constrained sync and local Hey Cookie keyword detection. | [Android dependency notes](../app/THIRD_PARTY.md), [Wake-word setup](../app/WAKE_WORD_SETUP.md) | See dependency notes. |
| Food-Recipes-App, SpeechAndText, openai-kotlin | Open-source projects studied during development; no code or assets copied. | https://github.com/samehesmael277/Food-Recipes-App ; https://github.com/ndenicolais/SpeechAndText ; https://github.com/aallam/openai-kotlin | To confirm. |

These resources support recipe data, Android UI and storage, model assistance, images and native device interaction. The three GitHub repositories were studied as references; the project uses its own implementation.


## Open Source Reference Capabilities

The original planning documents, `Project_Overview.pdf` (pp. 1-3) and `Outline.pptx` (slide 6), identified one candidate recipe application and two component references. Their roles and the current implementation are:

| Reference and type | Existing capabilities described by the reference | How Group 26 used it |
|---|---|---|
| [Food-Recipes-App](https://github.com/samehesmael277/Food-Recipes-App/blob/master/README.md) - recipe application and original candidate foundation | Recipe browsing, categories, cooking instructions and country information; YouTube links; favourites that can be viewed offline. The project uses Kotlin/MVVM, Retrofit, Room and TheMealDB. | A reference for recipe discovery, data access and favourites. Our Compose UI, data mapping, packaged catalogue and Room repositories are independently implemented. Combined preference/ingredient matching, startup suggestions and the review-to-cooking workflow are documented as our additions below. No source or assets were ported from this application. |
| [SpeechAndText](https://github.com/ndenicolais/SpeechAndText/blob/master/README.md) - speech example application | Speech-to-text capture/display and saved text files; text-to-speech for typed/imported text, with voice pitch/rate controls. | A reference for Android speech input/output. Our controllers connect speech to recipe questions, spoken answers and confirmed local step commands. Its file-management screens and code were not incorporated. |
| [openai-kotlin](https://github.com/aallam/openai-kotlin/blob/main/README.md) - API client library, not a recipe application | A Kotlin API client with coroutine and multiplatform support for model requests. | A reference for asynchronous client design. Our direct Alibaba Cloud Model Studio client uses Retrofit/OkHttp and is independent; openai-kotlin is not a project dependency. Recipe/step/timer context, response validation and request identities are implemented in our app. |

Reference README descriptions were checked on 2026-11-13. Basic recipe browsing, favourites and generic speech input/output are existing capabilities that we implemented independently. Our feature additions are the project-specific combinations and workflows detailed in [Reference Baseline and Team Additions](technical-decisions.md#reference-baseline-and-team-additions), with links to the current code. They are not claims that those reference repositories were modified or that these capabilities are unique among all cooking apps.



---

# 7. Technology Stack


## Programming Language

Kotlin.


## Development Environment

Android Studio, Gradle and JDK 17, with minimum API 26 and target/compile API 36.


## Database / Storage

Room over SQLite for account-owned data and the sync queue. FastAPI and SQLite provide authenticated server-side sync. The catalogue ships as a local snapshot, and the active cooking session and drafts stay in memory.


## APIs / External Services

TheMealDB provides the source recipe content and remote images. The account service uses Alibaba Cloud Model Studio Chat Completions for optional AI workflows and SMTP for email verification. Android provides speech recognition, text-to-speech and timer notifications. Normal recipe searches run on the packaged catalogue.


## Libraries / Frameworks

Jetpack Compose, Material 3, AndroidX Navigation and ViewModel, Room, WorkManager, Kotlin coroutines and Flow, Retrofit, OkHttp, kotlinx.serialization, Coil, CameraX and sherpa-onnx.


---

# 8. Development Timeline


| Week | Development and submission progress | Evidence |
|---|---|---|
| Weeks 6–7 (2026-10-12 to 2026-10-25) | Established Kotlin/Compose navigation, recipe mapping and search, step review, an app-controlled timer and an early AI workflow. | [Weeks 6–7](weekly-progress.md#-week-67-progress) |
| Weeks 8–9 (2026-10-26 to 2026-11-08) | Integrated direct AI and native voice, Room, the bundled catalogue, preparation and Shopping. Submitted Alpha materials. | [Weeks 8–9](weekly-progress.md#-week-89-progress) |
| Weeks 10–11 (2026-11-09 to 2026-11-22) | Reviewed the Alpha evidence, added accounts and offline sync, moved signed-in AI to the account service, and implemented personal recipe versions, bilingual interaction and cooking-session memory. | [Weeks 10–11](weekly-progress.md#-week-1011-progress) |
| Weeks 12–13 (2026-11-23 to 2026-12-06) | Added weekly meals, local wake-word activation, personalised recipe discovery and background timer reminders. Improved AI step organisation, preparation and the Beta editing flow. | [Weeks 12–13](weekly-progress.md#-week-1213-progress) |
| Week 14, Beta checkpoint (2026-12-07 onward) | Improved segmented speech and wake-word handling. The team recorded the demonstration, combined the three individual reports and submitted the ZIP to CS Moodle. | [Beta checkpoint](weekly-progress.md#beta-checkpoint) |

Current verification and follow-up work are recorded in [Future Improvements](technical-decisions.md#9-future-improvements).

**Historical planning dates:** Beta `2026-11-16` and Final `2027-01-10` appeared in earlier team plans. They have not been verified against the latest official notices and are retained here only as historical targets, not current official deadlines. Confirm the official Beta/Final dates before scheduling submission.


---

# 9. Expected Challenges


Challenge 1:

TheMealDB metadata is incomplete, and instructions are free text rather than ready-to-use cooking steps.

Possible solution:

Preserve source text and source links, map valid ingredient rows, parse likely steps for user review, label estimates and avoid treating missing nutrition or ambiguous ingredients as verified facts.


Challenge 2:

Voice and model replies may arrive after navigation or a step change. A timer may also expire while the app is in the background.

Possible solution:

Check session and request identity, reject stale results, validate proposed actions and retain text and buttons. Schedule background expiry through Android's alarm and notification services and check the required permissions. Treat process recovery as a separate design decision.


---

# 10. Project Changes


Date:

2026-10-28 to 2026-10-30.

Change:

The Alpha flow moved from the early gateway to a direct model connection, native voice interaction, Room persistence and a dated local recipe catalogue.

Reason:

Local search works without a network and persisted user data survives normal relaunches. The direct client gave the team a bounded model path for Alpha and remains available for isolated testing.

### Account-backed Beta flow

From 17 November through the Beta checkpoint, signed-in workflows moved to account-backed AI and owner-scoped offline sync. This centralised AI credentials and quotas and kept pending writes with the correct account. Personal recipe versions and meal plans use separate snapshots, and cooking-session memory stays within the current recipe run. Background reminders, local wake-word activation and bilingual interaction extend the cooking flow while preserving manual controls.


## Clarification of the Original Reference Plan

Documentation updated: 2026-11-13.

The original overview proposed evaluating Food-Recipes-App as a candidate foundation and reusing suitable components. The Alpha attribution record describes the actual outcome: an independent Kotlin/Compose application, with the three repositories used as references and no code or assets copied from them. The original proposal is therefore not evidence that the candidate application or client library was integrated. This clarification records how the implemented Alpha differs from the candidate-foundation proposal. The current features and their limits are compared in [Technical Decisions](technical-decisions.md#reference-baseline-and-team-additions).
