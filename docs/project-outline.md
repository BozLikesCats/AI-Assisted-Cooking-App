# Project Outline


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

3. Connect recipe review, preparation, shopping, confirmed step control and local storage in a usable Android workflow.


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

The app searches a packaged snapshot of 793 TheMealDB recipes dated 2026-10-30. Local matching and filtering use recipe models and saved preferences; available quantities are not checked. The startup suggestion first filters by the account's saved preferences, then prioritises time of day and recipe categories or tags. If the time slot has no match, it selects from the other preference-matched recipes; if the full preference pool is empty, it offers a gentle invitation to adjust preferences. Remote images still need their service.


## Feature 2

Description:

Review original instructions, edit working steps, check preparation tasks, add needed ingredients to Shopping and follow a confirmed cooking session with one timer.

Technical implementation approach:

Preserve the original recipe separately from an accepted review snapshot. Preparation begins with ingredient rows and supports editable tasks plus optional AI suggestions. Room stores Shopping items; the active cooking session and timer remain in memory. Step changes and starting a reviewed timer require confirmation. Background alarms, guaranteed lock-screen reminders and process-death recovery are not implemented.


## Feature 3

Description:

Ask questions about the current cooking step using text or voice, hear available spoken answers, and save preferences and favorite recipes for later use.

Technical implementation approach:

The direct model request includes recipe/source information, the current step, timer state and recent messages. Model answers cannot directly operate app functions. Android speech recognition and text-to-speech support voice interaction, with manual alternatives. Room persists committed preferences and original favorite snapshots. Longer conversation history and real-device voice testing are planned.


---

# 5. Application Design Approach


## Data Input

Description:

Users enter preferences, available ingredients, reviewed steps, preparation checks, Shopping edits and cooking questions. They select recipes and confirm controls. The app also uses native speech recognition, camera capture, the packaged TheMealDB catalogue and optional model requests. Camera capture does not currently perform automatic visual recognition.


---

## Data Processing

Description:

The app maps recipe-source data into models, parses free-text instructions into reviewable steps, filters and ranks local recipe candidates, identifies available/missing ingredient names, validates preparation tasks, builds contextual AI requests, deduplicates Shopping entries and manages confirmed step/timer transitions. Estimates and model suggestions are distinguished from source-verified facts.


---

## Data Storage

Description:

Room, with database schema version 3, stores preferences, favorite recipe snapshots and Shopping groups/entries. The recipe catalogue is a packaged snapshot. Cooking sessions, review/preparation drafts and temporary model credentials remain in memory; process-death recovery is not implemented.


---

## Data Output / User Interface

Description:

Compose presents Browse, Ingredients, Saved, Shopping, Preferences, Settings, recipe details, review, preparation and cooking screens. Users see lists, source information, available/missing ingredients, error/retry states, timer status and text answers; spoken output is available through Android text-to-speech. Reliable background notifications are future work.


---

# 6. Open Source Code, Libraries, APIs, and Tools


| Resource | Purpose | Link | License |
|---|---|---|---|
| TheMealDB | Source of the dated recipe snapshot, source links and remote image URLs. | https://www.themealdb.com/api.php | To confirm. |
| Alibaba Cloud Model Studio | Direct model connection for cooking questions and preparation suggestions. | — | To confirm. |
| Kotlin, Jetpack Compose, Material 3, AndroidX Navigation/ViewModel | Android UI, navigation and state architecture. | — | To confirm. |
| Room, Coroutines/Flow | Persistent data and asynchronous/observable state. | — | To confirm. |
| Retrofit, OkHttp, kotlinx.serialization, Coil, CameraX | Network/structured data, remote images and camera capture. | — | To confirm. |
| Android speech recognition and text-to-speech | Native voice input and spoken output. | Android platform APIs. | To confirm. |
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

Room over SQLite for preferences, favorites and Shopping; a packaged recipe catalogue; in-memory cooking state, drafts and temporary model credentials.


## APIs / External Services

TheMealDB recipe content and remote images; Alibaba Cloud Model Studio Chat Completions for optional cooking questions and preparation suggestions; Android speech recognition and text-to-speech. Normal recipe search uses the packaged snapshot rather than a live lookup.


## Libraries / Frameworks

Jetpack Compose, Material 3, AndroidX Navigation/ViewModel/StateFlow, Room, Coroutines/Flow, Retrofit, OkHttp, kotlinx.serialization, Coil and CameraX.


---

# 8. Development Timeline


| Week | Planned Work | Expected Outcome |
|---|---|---|
| Weeks 6–7 (2026-10-12 to 2026-10-25) | Establish the Android project and the recipe/cooking foundations. | Kotlin/Compose screens and navigation, recipe mapping/search, reviewed steps, app-controlled timer and early AI workflow. |
| Weeks 8–9 (2026-10-26 to 2026-11-08) | Integrate the Alpha features. | Direct AI/voice, Room preferences/favorites/Shopping, local catalogue, preparation and Alpha submission. In-person feedback follows in Week 11. |
| Weeks 10–11 (2026-11-09 to 2026-11-22) | Update the GitHub/Alpha documentation, prepare the English demonstration and review known reliability issues. Attend the Group 26 feedback slot on 2026-11-17, 14:20-14:30. | Keep implementation, checks and plans distinct; record actual feedback after the meeting and confirm the next development sequence. |
| Weeks 12–13 (2026-11-23 to 2026-12-06) | Use Week 11 feedback to refine cooking-session conversation memory, the first new feature priority, and continue navigation, model/voice and preparation reliability work. | Preserve cross-step context within one recipe session and separate recipe sessions, subject to agreed scope and recorded acceptance checks. |
| Weeks 14–15 (2026-12-07 to 2026-12-20) | Continue the agreed feature scope, reliability/accessibility work, attribution review and demonstration preparation. | Prepare code, evidence, documentation and contributions against the current official submission instructions once confirmed. |

Current priorities and feature boundaries are recorded in [Future Improvements](technical-decisions.md#9-future-improvements) and [Weekly Progress](weekly-progress.md). Conversation memory is planned; it is not supplied by the current recent-message context.

**Historical planning dates:** Beta `2026-11-16` and Final `2027-01-10` appeared in earlier team plans. They have not been verified against the latest official notices and are retained here only as historical targets, not current official deadlines. Confirm the official Beta/Final dates before scheduling submission.


---

# 9. Expected Challenges


Challenge 1:

TheMealDB metadata is incomplete, and instructions are free text rather than ready-to-use cooking steps.

Possible solution:

Preserve source text and source links, map valid ingredient rows, parse likely steps for user review, label estimates and avoid treating missing nutrition or ambiguous ingredients as verified facts.


Challenge 2:

Voice/model replies and timer events may arrive after navigation or a step change; background delivery and recovery are not yet guaranteed.

Possible solution:

Check session/request identity, reject stale results, require confirmation for step/timer actions, keep text/buttons available, and separately design and validate any future background reminder or process-recovery feature.


---

# 10. Project Changes


Date:

2026-10-28 to 2026-10-30.

Change:

The current production flow uses a direct model connection, native voice interaction, Room persistence and a dated local recipe catalogue in place of several earlier prototype or gateway assumptions.

Reason:

Local search works predictably without a network, and a direct model connection removes the self-hosted gateway from the current app setup. Persisted user-owned data survives normal relaunches. These changes require catalogue updates, temporary credential handling and separate process-recovery work.


## Clarification of the Original Reference Plan

Documentation updated: 2026-11-13.

The original overview proposed evaluating Food-Recipes-App as a candidate foundation and reusing suitable components. The Alpha attribution record describes the actual outcome: an independent Kotlin/Compose application, with the three repositories used as references and no code or assets copied from them. The original proposal is therefore not evidence that the candidate application or client library was integrated. This clarification records how the implemented Alpha differs from the candidate-foundation proposal. The current features and their limits are compared in [Technical Decisions](technical-decisions.md#reference-baseline-and-team-additions).
