# Project Outline

## 1. Application Information

### Application Name

AI-assisted Cooking App

### Application Category

Food & Drink

## 2. About the Application

### Project Idea Description

We plan to develop an Android application for students and young adults who are learning to cook independently. The app will help users discover recipes based on their preferences and available ingredients, then provide voice-based AI guidance using the selected recipe and current cooking step.

Users with limited cooking experience may be unsure what to cook or how to follow unfamiliar instructions. Repeatedly checking a screen can also interrupt their cooking. Our app aims to reduce these interruptions by allowing users to ask questions about the current step, report their progress, and hear guidance and reminders.

The planned workflow connects preference and ingredient input, recipe recommendations, recipe selection, interactive cooking guidance, and step timers. Users retain control of their cooking progress through explicit confirmation and can use buttons when voice interaction is unavailable or inconvenient.

### Main Objectives

1. Help users select suitable recipes by combining available ingredients with cooking time, flavor, dietary preferences, and preferred cuisines.
2. Provide conversational cooking guidance that understands the selected recipe and current step, supports follow-up questions, and reduces repeated screen interaction.
3. Integrate user-confirmed step control, recipe-based timers, spoken reminders, and local storage into a coherent and usable Android application.

## 3. Similar / Related Applications

The following comparison reflects the analysis in the team's project PDF and presentation. The improvement opportunities describe our proposed focus; they do not claim that the reference applications lack every related capability.

| Application Name | Description | Similar Features | Limitations / Improvement Opportunities | Link |
|---|---|---|---|---|
| Allrecipes | Recipe discovery with search, categories, ratings, reviews, and saved recipes. | Recipe browsing, search, and saved recipes. | Our project focuses on combining available ingredients and several user preferences to provide more tailored recipe suggestions. | Not specified in the supplied outline; source code listed as unavailable. |
| Tasty | Recipe discovery through cooking videos and step-by-step instructions. | Recipe discovery and presentation of cooking steps. | Our project focuses on voice questions and explanations connected to the user's current cooking step. | Not specified in the supplied outline; source code listed as unavailable. |
| SideChef | Guided cooking, voice commands, dietary and ingredient filters, meal planning, and shopping features. | Guided steps, voice interaction, and preference-based recipe discovery. | Our proposed focus is contextual AI dialogue and follow-up questions without losing cooking progress, connected to user-confirmed step control and recipe timers. | Not specified in the supplied outline; source code listed as unavailable. |
| Food-Recipes-App | A candidate open-source Android foundation, described in our outline as using Kotlin, MVVM, Retrofit, Room, and TheMealDB, with browsing, search, categories, favorites, and offline access. | Recipe data access, browsing, search, categories, and favorites. | Evaluate suitable components, then add combined preference recommendations, ingredient matching, contextual voice guidance, and timer integration. | [Reference repository](https://github.com/samehesmael277/Food-Recipes-App) |

### Analysis of Existing Applications

Recipe search, saved recipes, and step-by-step instructions are established features. SideChef also provides guided cooking and voice commands, so voice control alone is not our proposed distinction.

Our main contribution will be the connection between personalized recipe discovery and conversational support during cooking. After choosing a recipe, a user should be able to ask what an instruction means, ask a follow-up question, or report progress while the app retains the selected recipe and current step. The app will link confirmed progress to recipe-based timers and spoken reminders.

Food-Recipes-App is a candidate foundation rather than a confirmed implementation choice. Its license, compatibility, and suitability will be evaluated before reuse. The candidate's offline capabilities do not establish a commitment to fully offline speech recognition or AI assistance in our app.

## 4. Proposed Features

The descriptions and implementation approaches below retain the proposed scope. Dated implementation notes record only what is present at `bb38de9` on 2026-10-25; they do not mark the whole feature complete. Verification results and limits are recorded in [Weekly Progress](weekly-progress.md).

### Feature 1: Recipe Browsing, Search, and Favorites

**Implemented as of 2026-10-25:** Production Browse uses TheMealDB for name/category searches, categories, images and recipe details. Users can review/edit instructions and confirm a snapshot for cooking. Saved remains an empty navigation screen; Room-backed favorites are not implemented.

**Description:** Users will browse and search recipes, explore categories, view recipe details and ingredients, save favorites, and select a dish to cook. These provide the foundation for the proposed enhancements.

**Technical implementation approach:** Use Retrofit to access recipe data from TheMealDB, Jetpack Compose to present recipes and details, and Room to store saved recipes. Evaluate relevant Food-Recipes-App components before reuse. Selecting a recipe will pass its information into the cooking-assistance workflow.

### Feature 2: Personalized Recommendations and Combined Filters

**Implemented as of 2026-10-25:** Data/domain use cases combine name, category, area, required/excluded ingredients and ingredient-based dietary rules. Missing or ambiguous evidence can remain unverified. These use cases are not yet connected to the main screens; preference choices are session-only and do not drive personalized recommendations. Time/flavor/nutrition-based recommendation behavior is not claimed complete.

**Description:** Recommend recipes using available cooking time, flavor preferences, dietary preferences, and preferred cuisines. Dietary examples in the outline include vegetarian, halal-friendly, high-protein, and low-calorie options.

**Technical implementation approach:** Collect preferences through the UI, retrieve candidate recipes, and combine filtering and recommendation logic with appropriate AI assistance. Store user preferences locally with Room. Verify support for the required recipe attributes before finalizing the matching logic; the source materials do not establish that every desired attribute is available directly from TheMealDB.

### Feature 3: “What Can I Cook?” Ingredient Matching

**Implemented as of 2026-10-25:** The screen supports editable ingredient chips and matches against recipes already loaded in the session. Separate use cases implement multi-ingredient intersection and missing-ingredient search/ranking. The client has editable AI extraction candidates and speech transcription, but the gateway has no `extractIngredients` route; full remote ingredient discovery is not connected to this screen.

**Description:** Users will enter the ingredients they have through text or voice. The app will compare those ingredients with candidate recipes and suggest dishes that also take account of the user's preferences.

**Technical implementation approach:** Use Android speech recognition for spoken input and an LLM API to help identify ingredients from natural-language text. Match the identified ingredients to candidate recipe information, then present suitable suggestions. Choosing a suggestion will lead into guidance for that recipe. Missing-ingredient details are optional in the presentation prototype.

### Feature 4: Context-Aware AI Voice Assistance

**Implemented as of 2026-10-25:** `askCooking` sends the accepted recipe, current step, captured timer state and recent conversation through a validated HTTPS gateway. Button-triggered English speech recognition fills editable input, and TTS reads the current step or latest AI answer on demand. The repository retains a real-model capture and a closed-mode deployment record; neither establishes current general-chat availability or completed physical-device voice acceptance.

**Description:** Users will ask questions, request explanations, and report progress while cooking. The assistant will use the selected recipe and current cooking step to provide relevant answers and support follow-up questions.

**Technical implementation approach:** Connect speech-to-text, intent processing, recipe and step context, the LLM API, and Android Text-to-Speech. Present responses as both text and speech. Questions and explanations must preserve the current cooking progress. The presentation's planned speech and AI workflow is illustrated on slide 8.

### Feature 5: Interactive Cooking-Step Control

**Implemented as of 2026-10-25:** Cooking uses an independent reviewed snapshot, repeat/explain controls and explicit confirmation for previous/next/final-step changes. Changing steps or sessions invalidates old AI answers. AI responses do not execute actions; speech transcription itself does not advance a step.

**Description:** Users will be able to repeat or explain the current instruction, return to a previous step, and move to the next step after confirmation. Buttons will provide an alternative to voice commands.

**Technical implementation approach:** Keep the selected recipe and current step in application state, and distinguish requests for information from confirmed progress reports. Only an appropriate user confirmation will advance the step. Voice and button actions should follow the same step-control rules.

### Feature 6: Recipe-Based Step Timers and Spoken Reminders

**Implemented as of 2026-10-25:** `TimerManager` runs a real countdown from a monotonic deadline after confirmation of a valid duration and starting condition. Duplicate starts are rejected; cancel/restart and local completion are handled without automatically advancing the step. This is in-process timing; persisted alarms, background/lock-screen notifications and automatic spoken completion reminders are not implemented.

**Description:** For timed steps, the countdown will start only after the user confirms that the required starting condition has been met. The app will announce a reminder and the next instruction when the timer finishes; step progression will remain subject to user confirmation.

**Technical implementation approach:** Associate each timed instruction with its recipe step, starting condition, and duration. The app will manage the countdown and timer state, while TTS will speak the reminder. Displaying or reading an instruction must not start its timer automatically. Repeated input must not cause unintended duplicate timers or step changes.

**Example from the presentation:** The app asks the user to bring soup to a simmer. Asking “What is simmering?” produces an explanation without changing the step. When the user reports “It is simmering now,” the app starts the example recipe's five-minute timer. At completion, it says “Five minutes are up. Turn off the heat.” This announcement does not itself confirm that the user has completed the next action. Five minutes is specific to this example, not a fixed duration for every recipe.

### Planned Contributions Beyond the Candidate Foundation

Our work will focus on combined preference recommendations, ingredient-to-recipe matching, conversational ingredient input, and the integration of speech recognition, contextual AI guidance, and TTS. Further contributions will include user-confirmed step control, step timers and reminders, and interfaces connecting recipe discovery to cooking assistance with button alternatives. Reused components and our additions will be identified in the project documentation and commit history.

## 5. Application Design Approach

### Data Input

The app will obtain input through ingredient text, spoken ingredient descriptions, preference selections, recipe selection, cooking questions, progress reports, and step-control buttons. TheMealDB will supply external recipe information. Input handling will account for empty or invalid input, failed speech recognition, and unavailable permissions or services, with opportunities to correct input or use an alternative interaction method.

### Data Processing

Processing will include ingredient matching, combined filtering, personalized recommendations, natural-language interpretation, contextual cooking answers, step control, and timing. The recipe and current step will connect the conversation to the task the user is performing. The app will manage step and timer state, while AI will help interpret input and explain instructions. This provides value beyond storing preferences or displaying recipe data.

### Data Storage

Room is planned for local storage of user preferences, saved recipes, and relevant application data. The detailed Android schema and retention rules will be decided during architecture design. Recipe information obtained from an external service will be distinguished from locally saved information. Account login was added by the explicit 2026-10-25 requirement below; preference/favorite synchronization remains unimplemented.

**Current storage boundary (2026-10-25):** Room dependencies are declared, but no application database, entities or DAOs exist in the current source. Preferences, gateway settings and cooking snapshots remain in process memory. The Python gateway's SQLite database persists request allowances and attempts only; it is not the planned Android user-data store.

### Data Output / User Interface

Jetpack Compose will be used to build recipe lists and details, preference controls, recommendation results, and the cooking-assistance interface. The cooking interface will show instructions, conversation responses, listening feedback, and timer information, with TTS output for guidance and reminders.

The hand-drawn prototypes on slides 10–11 of `Outline.pptx` provide the starting point: recipe browsing with search and filters, favorites, preference selection, cooking dialogue, and ingredient-based meal suggestions. The design will follow the course's emphasis on clear navigation, consistent layout, appropriate Material Design principles, accessibility, and different screen configurations. Loading, empty, and error states will be included where relevant.

The four aspects will form one workflow: input preferences and ingredients, process recipe suggestions, retain preferences and saved recipes, present results, and continue into cooking guidance with user feedback.

## 6. Open Source Code, Libraries, APIs, and Tools

The resources below are identified in the supplied PDF and presentation. License and service terms are not specified there and must be checked before reuse or integration.

| Resource | Purpose | Link | License |
|---|---|---|---|
| Food-Recipes-App | Candidate foundation for recipe data access and basic recipe features. | [Repository](https://github.com/samehesmael277/Food-Recipes-App) | To be verified before reuse. |
| SpeechAndText | Reference for Android speech input and output. | [Repository](https://github.com/ndenicolais/SpeechAndText) | To be verified before reuse. |
| openai-kotlin | Candidate client for communicating with an LLM API. | [Repository](https://github.com/aallam/openai-kotlin) | To be verified for the selected version. |
| TheMealDB API | Planned source of recipes, ingredients, categories, cuisines, instructions, and images. | [Service website](https://www.themealdb.com/) | API and content usage terms to be verified. |

The recipe foundation would let us concentrate on our proposed recommendation and cooking-assistance contributions. The speech reference would support the input/output integration, while an LLM client would support ingredient interpretation and recipe-context questions. TheMealDB would supply candidate recipes and recipe details for these interactions.

Additional planned technologies are Kotlin, Jetpack Compose, Retrofit, Room, Coroutines/Flow, Android speech recognition and TTS, Android Studio, and Git/GitHub. Their purposes are listed below. Exact dependency versions and applicable terms will be recorded when selected.

Any reused code or design assets will be acknowledged, with the team's modifications identified. AI-assisted or reused code must be understood, tested, and validated before submission, as required by the teaching materials.

## 7. Technology Stack

### Programming Language

Kotlin will be the primary programming language.

### Development Environment

Android Studio will be used to build the Android application. Git and GitHub will support version control, collaboration, and progress tracking.

### Database / Storage

Room will store user preferences, saved recipes, and relevant application data locally.

### APIs / External Services

- **TheMealDB API:** Recipe information, ingredients, categories, cuisines, cooking instructions, and images.
- **Android Speech Recognition API:** Voice input for recipe discovery and cooking assistance.
- **Android Text-to-Speech API:** Spoken AI responses, instructions, and timer reminders.
- **LLM API:** The askCooking gateway is implemented for Alibaba Model Studio, Beijing `qwen3.8-flash`, with provider credentials confined to the server. The retained 2026-10-24 deployment record reports `closed-no-model`; recipe preparation, ingredient extraction and general recommendation service support remain incomplete.

### Libraries / Frameworks

- **Jetpack Compose:** User interface.
- **Retrofit:** Communication with TheMealDB and other appropriate web APIs.
- **Room:** Local persistence.
- **Coroutines/Flow:** Asynchronous operations and reactive data handling.
- **openai-kotlin:** Candidate LLM client, subject to evaluation.

The application uses Compose + ViewModel/StateFlow with Navigation Compose, minSdk 26 and compile/targetSdk 36. Production dependencies select TheMealDB, the HTTPS AI client, Android speech/TTS and CameraX; explicit tests/prototype scenarios retain fixed substitutes. Recipe review and in-process cooking/timer control are implemented. Persistent user data and background reminders remain planned. See [Technical Decisions](technical-decisions.md) for versions and implementation boundaries.

## 8. Development Timeline

The recorded team schedule is P06 (2026-10-19). Its former files under `docs_we_add/` were removed in `a4f69e6` and remain available in earlier Git history. P06 places Alpha in plan week 8 and Beta in plan week 13. On 2026-10-20 the user confirmed deadlines and years: Alpha 2026-10-26, Beta 2026-11-16, Final 2027-01-10. No exact time of day or additional naming, size or submission-owner requirements were supplied; original teacher material requirements remain applicable. This records the user's information, not an assistant inspection of Moodle. Weekly capacity is committed from actual availability, with integration/checking reserves, rather than a fixed 8–10 hour promise.

The following table preserves the superseded 2026-10-13 schedule for traceability only. It must not drive current implementation.

| Week | Planned work | Expected outcome |
|---|---|---|
| 6 | Engineering/UI skeleton, contracts and service feasibility | Runnable UI plus separate API/AI/voice proofs; only UI is implemented in the current task. |
| 7 | Real recipe browsing and AI recipe preparation | Inspectable, editable structured recipes. |
| 8 | Contextual cooking and confirmed step/timer flow | Alpha. |
| 9 | Preferences, favorites and trustworthy metadata | Persistent choices and combined preference logic. |
| 10 | Ingredient input and candidate recommendations | Connected What Can I Cook workflow. |
| 11 | Background timer notifications and spoken reminders | Feature-complete build. |
| 12 | Lifecycle, failures and integrated validation | Beta validation. |
| 13 | Feedback and multi-turn stability | Reliable main workflows. |
| 14 | Accessibility, performance and delivery rehearsal | Refined application and submission materials. |
| 15 | Final tests, documentation and demonstration | Final delivery. |

That historical revision changed the original week-5 start and week-13 Beta plan. It has since been superseded by P06. None of these team schedules implies teacher approval or a calendar deadline.

## 9. Expected Challenges

The following planning considerations follow from the proposed features and the teacher's requirements for robust input, processing, storage, and output. The responses are proposed implementation approaches, not completed solutions or additional confirmed technology choices.

### Challenge 1: Supporting the Required Recipe Attributes

Combined preferences and timers require usable recipe attributes, structured steps, and step durations. The supplied outline does not establish whether the recipe source contains every field needed for time, flavor, dietary, or nutrition-related preferences.

**Possible solution:** Validate sample recipe data during the planned data-support assessment. Decide how required attributes and timed steps will be represented and how missing information will be handled. Verify the data needed by recommendations instead of treating an AI inference as an established source fact.

### Challenge 2: Preserving Context During Voice Interaction

The assistant must distinguish a question or explanation request from a progress report. Misunderstood input could otherwise change a step or start a timer unexpectedly.

**Possible solution:** Keep explicit recipe and step context, apply user-confirmation rules to state changes, and provide visible responses and button alternatives. Verify that questions, repeated instructions, previous-step actions, and progress reports have the intended effects.

### Challenge 3: Coordinating Timers and Step Progress

The timer must start at the correct cooking condition, and announcing the next instruction must not imply that the user has completed it. Repeated commands and interrupted interaction also need consistent handling.

**Possible solution:** Let the app manage timer and step state, associate timing with the relevant recipe step, and separate timer completion from confirmed progression. Define lifecycle and recovery behavior during technical design and test the agreed behavior.

### Challenge 4: External Services and Component Integration

The project depends on recipe, speech, and LLM components working together. Service failures, response delays, permissions, incompatible dependencies, or unsuitable reuse terms could affect the workflow.

**Possible solution:** Evaluate the candidate resources and AI service during planning, use asynchronous operations for service calls, provide understandable loading and error feedback, and retain the documented text/button alternatives. Record compatibility, credential protection, and failure-handling decisions before relying on an integration.

## 10. Project Changes

### Update: 2026-10-25 — implementation status reconciled with source

Reviewed the current source, callers, Git history and retained gateway evidence. Added completed work and explicit integration limits without changing the proposed features or future schedule. TheMealDB browsing, recipe review, confirmed in-process timers and the AI/voice client are implemented; advanced search is currently a data/domain capability. Storage, background reminders and missing AI server operations remain pending. The current unit-test run stopped at a test compilation error, as detailed in [Weekly Progress](weekly-progress.md).

### Update: 2026-10-25 — requested account login

**Historical rollback:** this account implementation was subsequently removed at
the user's request; its documentation was retained. It is not present in the current app.

The user subsequently requested username/password accounts, duplicate-name prevention and one active device per account, with database ownership for later preferences and saved recipes. Implemented registration/login/logout, encrypted local session storage, server session validation/replacement, and a shared SQLite account database. New logins invalidate previous tokens; the App checks on foreground entry and periodically while active. Preference/favorite tables now reference the stable user ID, but their save/load features remain future work. Local backend, Android unit and emulator checks passed; deployment of this account-enabled backend and real HTTPS device acceptance remain pending. The earlier unit-test compilation blocker was corrected in the test adapters. See [Technical Decisions, section 15](technical-decisions.md#15-account-login-and-shared-user-database--2026-10-25).

### Update: 2026-10-25 — local Room storage after account rollback

Implemented device-local preference saving/reset, saved-recipe lists and removal,
offline recipe details, and explicit saving of accepted edited recipe snapshots.
Room stores original text, ingredients, source/version and optional reviewed steps;
online refreshes do not overwrite saved copies. Verified database/Activity reopen
and offline navigation with real Room and fixed service inputs. The current app
requires no account. Preference-driven filtering, visual correction and active
cooking-session persistence remain incomplete. See
[Technical Decisions, section 16](technical-decisions.md#16-room-local-preferences-and-saved-recipes--2026-10-25).

### Update: 2026-10-20 — P06 implementation baseline

The user approved the complete W6 UI plan, including recipe review snapshots, visual observation/feedback samples, P06 navigation and layout verification. Visual observation is an adopted team feature (P06 F16), not a mandatory teacher feature. Real AI/camera/voice, storage and timers retained their original owners. This entry describes the historical UI-sample task; subsequent completed work and checks are recorded in [Weekly Progress](weekly-progress.md). P06 superseded the older schedule and numbering; that task sent no teaching-team message or course submission.

**Date:** 2026-10-13

**Change:** Populated the repository outline from the existing project PDF and presentation. The original application idea, planned feature scope, and team timeline are retained. The Beta schedule difference and unresolved technical/resource choices are explicitly recorded.

**Reason:** Establish a consistent repository description for subsequent development and documentation. This entry records documentation work, not a completed implementation or an approved change to course deadlines.

Any later major change to the project idea or plan should be recorded here with its date, reason, and effect on the proposed work, and communicated to the teaching team as required.

### Update: 2026-10-13 — approved implementation plan

The user confirmed Zhang Bo for API/data, Cao Xiang for AI/voice and Hu Zhuoxu for UI, a week 6–15 schedule, English-first interaction, AI-generated recipe enrichment with review, and background/lock-screen spoken reminders. The core application purpose and features remain as described above.

The user then authorized Hu Zhuoxu's Week 06 UI work. The task includes the minimum engineering/data-fixture support needed to run those screens; it does not mark the other members' real service tasks complete. No message has been sent to the teaching team by the assistant.

### Source References

- Team project PDF, `Project_Overview.pdf`, pages 1–3: application idea, related applications, contributions, tools, and timeline.
- Team presentation, `Outline.pptx`, slides 2–12: scenario, comparisons, feature and integration plans, cooking example, UI prototypes, and milestones.
- Teacher's outline guidelines and exemplar: required outline content and distinction between reused features and proposed contributions.
- Teacher's four-aspect requirements and outline evaluation rubric: input, processing, storage, output, robustness, and UI/design expectations.
- Teacher's general project guidelines, page 16: approximate submission windows.

The original requirements transcription was stored in `docs_we_add/project-requirements.md` before its removal in `a4f69e6`. The repository's [README](../README.md) retains the teacher's required documentation list and four application-development aspects.
