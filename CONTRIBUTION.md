# Individual Contributions and Learning

## Reporting Basis

- **Group:** 26
- **Application:** AI-Assisted Cooking
- **Alpha record:** 2026-11-08
- **Repository:** [Group_26](https://github.com/COMP3011J-Android-2026/Group_26)
- **Evidence:** Published `main` commits and the reports for each milestone.

Member sections identify their reporting milestone. The original Alpha review scopes record the checks planned at that milestone. [Weekly Progress](docs/weekly-progress.md) records the team's work through Beta.

## Zhang Bo

- **Student ID:** 24107701
- **Recorded GitHub account:** BozLikesCats
- **Git author in the cited commits:** BozLikeCats
- **Primary responsibility:** Recipe data, search, local storage and timer foundations.

### Selected Contributions

| Area | Contribution supported by the commits | Representative commits |
| --- | --- | --- |
| Recipe API and data mapping | Added TheMealDB interfaces and mapped external ingredient, recipe and step data into application objects, handling empty source fields. | [90a18d0](https://github.com/COMP3011J-Android-2026/Group_26/commit/90a18d0), [83426e2](https://github.com/COMP3011J-Android-2026/Group_26/commit/83426e2), [6e451a5](https://github.com/COMP3011J-Android-2026/Group_26/commit/6e451a5) |
| Advanced recipe search | Added multi-ingredient, area/exclusion and dietary query support, including candidate intersection and missing-ingredient matching. | [0bb8fab](https://github.com/COMP3011J-Android-2026/Group_26/commit/0bb8fab), [c7cad00](https://github.com/COMP3011J-Android-2026/Group_26/commit/c7cad00), [789d3f2](https://github.com/COMP3011J-Android-2026/Group_26/commit/789d3f2), [9411935](https://github.com/COMP3011J-Android-2026/Group_26/commit/9411935) |
| Persistent favorites and preferences | Added Room entities, DAOs, repositories and recipe-snapshot storage for saved recipes and user preferences. | [467cfcc](https://github.com/COMP3011J-Android-2026/Group_26/commit/467cfcc) |
| Timer foundations | Added timer models, application-side countdown management and unit tests, forming the basis for the reviewed cooking timer. | [c066cdb](https://github.com/COMP3011J-Android-2026/Group_26/commit/c066cdb) |

### Learning Outcomes Linked to This Work

1. Separate external API DTOs, domain objects and UI data. Empty ingredient/measure fields need explicit mapping rules rather than direct display.
2. Combine search conditions through candidate sets and local checks. Missing quantities or uncertain dietary attributes must remain unknown rather than become verified matches.
3. Apply Room entities, DAOs and Flow from Lecture 09 to persistent user data, while distinguishing stored snapshots from temporary cooking state.
4. Connect coroutine timing and lifecycle/state concepts from Lecture 03 to one active countdown, explicit confirmation and predictable expiry behaviour.

### Review Scope

The following four areas define Zhang Bo's review checklist; completion is to be confirmed by the member.

| Area | Checks to perform and explain | Current code entry point |
| --- | --- | --- |
| API mapping | Check valid ingredient/measure pairing, empty-field handling and preservation of original recipe information. | [TheMealDbMappings](app/app/src/main/java/com/group26/aicooking/data/remote/themealdb/TheMealDbMappings.kt) |
| Search rules | Check combined conditions, excluded ingredients and missing-name ranking; keep quantity and uncertain-diet limits visible. | [SearchRecipes](app/app/src/main/java/com/group26/aicooking/domain/usecase/SearchRecipes.kt), [FindRecipesWithMissingIngredients](app/app/src/main/java/com/group26/aicooking/domain/usecase/FindRecipesWithMissingIngredients.kt) |
| Persistent data | Check favorite snapshots, preference writes and observable updates, including failed writes and reopening stored data. | [RoomFavoriteRepository](app/app/src/main/java/com/group26/aicooking/data/local/RoomFavoriteRepository.kt), [RoomUserPreferencesRepository](app/app/src/main/java/com/group26/aicooking/data/local/RoomUserPreferencesRepository.kt) |
| Timer state | Check start/cancel/expiry, duplicate starts and elapsed-time calculations; expiry must not advance the cooking step. | [TimerManager](app/app/src/main/java/com/group26/aicooking/domain/usecase/TimerManager.kt) |

## Cao Xiang

- **Student ID:** 24107712
- **GitHub account:** `xc927-code`
- **Reporting milestone:** Beta, 2026-12-09

### Implemented Features

| Area | My contribution | GitHub commit evidence |
| --- | --- | --- |
| AI connectivity and asynchronous requests | I built the early AI gateway and direct model client, including prompts and structured response parsing. I tied requests to recipe, step and input versions and added timeouts, cancellation, bounded manual retry and stale-result checks. | [Early gateway](https://github.com/COMP3011J-Android-2026/Group_26/commit/b501d56), [Request handling](https://github.com/COMP3011J-Android-2026/Group_26/commit/5fc6481), [Direct client](https://github.com/COMP3011J-Android-2026/Group_26/commit/94ce617) |
| Account-based AI service | I added model endpoints to the existing account backend. The service authenticates requests, holds model credentials, enforces quotas, detects repeated request IDs and handles timeouts. I added a configurable AI cutoff and service-status feedback. | [Account AI](https://github.com/COMP3011J-Android-2026/Group_26/commit/5c8595e), [Cutoff](https://github.com/COMP3011J-Android-2026/Group_26/commit/76fe8a0), [Service status](https://github.com/COMP3011J-Android-2026/Group_26/commit/c8716b6) |
| Native speech input and playback | I connected Android speech recognition, text-to-speech and microphone permission handling to cooking questions and step interactions. I coordinated callbacks, the page lifecycle and confirmation, with text and button controls available when speech is unavailable. | [Native voice integration](https://github.com/COMP3011J-Android-2026/Group_26/commit/e855dcb), [Voice interaction and callbacks](https://github.com/COMP3011J-Android-2026/Group_26/commit/05586c5) |
| Natural-language recipe discovery | I extracted ingredients and search conditions from user descriptions for local catalogue matching. I extended Cookie to collect ingredients, cuisine, time, difficulty, flavour and diet across turns. Fields the user leaves unmentioned retain their values, and the user can explicitly remove a restriction. | [Condition extraction](https://github.com/COMP3011J-Android-2026/Group_26/commit/4dc8b21), [Multi-turn Cookie search](https://github.com/COMP3011J-Android-2026/Group_26/commit/ed06700) |
| AI preparation and Shopping integration | I generated editable preparation and equipment suggestions from reviewed recipes, checked their content and source references, and handled late replies and existing edits. I connected selected missing ingredients to Shopping and added a dedicated preparation suggestions panel. | [Preparation checklist](https://github.com/COMP3011J-Android-2026/Group_26/commit/f5c0e95), [Shopping handoff](https://github.com/COMP3011J-Android-2026/Group_26/commit/1c8edfe), [Suggestions panel](https://github.com/COMP3011J-Android-2026/Group_26/commit/612cf33) |
| AI step organisation and editing | I implemented the step-organisation endpoint, draft mapping and review against source instructions, including timing and starting conditions. I added drag reordering, minute and second timer fields, heat settings and completion cues, with corresponding model, snapshot and validation changes. | [Step organisation](https://github.com/COMP3011J-Android-2026/Group_26/commit/62406f6), [Step editor](https://github.com/COMP3011J-Android-2026/Group_26/commit/14cc4f4), [Timer validation](https://github.com/COMP3011J-Android-2026/Group_26/commit/1179371) |
| Persistent Shopping list | I added the Shopping screen, state management, Room storage and manual entries. The list supports edits, purchased status, deletion, grouping and duplicate handling. Refreshing recipe amounts preserves manual edits and entries from unrelated sources. | [Shopping storage and screen](https://github.com/COMP3011J-Android-2026/Group_26/commit/cec6012), [List editing](https://github.com/COMP3011J-Android-2026/Group_26/commit/191d17c), [Preserve manual edits](https://github.com/COMP3011J-Android-2026/Group_26/commit/75d06aa) |
| Bilingual application support | I built on the existing string resources to add language switching, a Chinese offline catalogue, bilingual AI replies and localised screens. I adapted search, recognition and cooking interactions for Chinese and corrected catalogue translations. | [Bilingual app and catalogue](https://github.com/COMP3011J-Android-2026/Group_26/commit/5257967), [Localised search and speech](https://github.com/COMP3011J-Android-2026/Group_26/commit/572b8d0), [Translation corrections](https://github.com/COMP3011J-Android-2026/Group_26/commit/c44068a) |
| Preferences and personalised recommendations | I fixed preference loading, saving and draft restoration, introduced time-based startup suggestions, and added favourites and browsing/cooking history signals and explanations to local recommendations. I extended temporary flavours, priority ingredients, exclusions, saved search conditions and less-recommended feedback. | [Preference state](https://github.com/COMP3011J-Android-2026/Group_26/commit/58460a3), [Startup suggestions](https://github.com/COMP3011J-Android-2026/Group_26/commit/5205324), [Personalised ranking](https://github.com/COMP3011J-Android-2026/Group_26/commit/4b00d7a), [Search conditions and feedback](https://github.com/COMP3011J-Android-2026/Group_26/commit/24f36cf) |
| Verification tools and documentation | I added staged AI smoke checks and model client and endpoint tests. I also maintained contribution evidence, the technical decisions and progress records, distinguishing fixed-data checks from live model and device acceptance. | [Client tests](https://github.com/COMP3011J-Android-2026/Group_26/commit/94ce617), [Endpoint tests](https://github.com/COMP3011J-Android-2026/Group_26/commit/5c8595e), [Staged checks](https://github.com/COMP3011J-Android-2026/Group_26/commit/8667eae), [Project records](https://github.com/COMP3011J-Android-2026/Group_26/commit/a8edd79) |
| Local camera preview | I integrated CameraX preview and manual single-frame capture into the cooking screen. I handled permissions and tied capture and resource cleanup to the cooking page lifecycle. This work is described in the camera learning outcome in my report. | [CameraX implementation](https://github.com/COMP3011J-Android-2026/Group_26/commit/5fc6481) |

### Technical Challenges

1. **Unreliable model output and weak source evidence.** I defined task-specific contracts and checked fields, bounds and source evidence on the client and server. The review screen helps users compare drafts with the original and see estimates. If timer annotations conflict, the service can remove those annotations and keep the verified steps.
2. **Races between requests and user actions.** I used coroutine cancellation and context checks to discard replies that arrived after the user changed steps or left the page. Eligible failures could be retried once through an explicit user action.
3. **Speech, language and lifecycle interactions.** I checked the current language and recognition round before accepting callbacks, stopped invalid resources, handled denied permissions and kept manual controls available. I tied recognition and playback cleanup to the relevant lifecycle.
4. **Temporary criteria and saved preferences.** I separated drafts, current search criteria, saved preferences and recommendation signals. Lasting changes require a separate save action. I maintained compatibility across earlier and newer AI and sync contracts.
5. **Protecting edits and controlling AI calls.** I used source identities, deduplication and confirmation rules to protect manual Shopping edits when ingredients were added again or quantities refreshed. Account AI centralises credentials, quotas, repeated request checks and timeouts. The manual preparation and cooking flows remain available when AI is unavailable.

### Learning Outcomes

- **AI engineering and contracts.** I learned to design prompts, structured output and client/server validation. The app checks model outputs before using them and keeps suggestions separate from actual operations.
- **Asynchronous Kotlin.** I learned to pair coroutine cancellation with context checks so that a delayed model reply could not update a cooking step the user had already left.
- **Android speech and localisation.** I practised recognition, TTS, permissions and lifecycle cleanup, and learned to coordinate UI resources, catalogue translations and recognition languages for English and Chinese. Course PDFs 03 Activities-Fragments-layout, 08 Resources and Qualifiers, 13 Android Security.
- **Data and personalisation.** I learned to preserve Shopping edits with Room and source identities, distinguish required filters from ranking signals, and manage temporary criteria, long-term preferences and their synchronisation. Course PDF 09 Data Storage.
- **Verification boundaries.** I learned to diagnose issues with fixed replies, mock transport, unit tests and smoke checks. Live model, microphone and two-device acceptance need their own checks. Course PDF 14 Debugging.
- **Camera and lifecycle.** I applied the Android Activity lifecycle to the CameraX preview by pausing capture when the cooking page became inactive and releasing camera resources when the screen was disposed. Course PDF 03 Activities-Fragments-layout.

## Hu Zhuoxu

- **Student ID:** 24107721
- **Recorded GitHub account / Git author:** 24372224
- **Primary responsibility:** Compose screens, navigation and user interactions.

### Selected Contributions

| Area | Contribution supported by the commits | Representative commits |
| --- | --- | --- |
| Compose screens and navigation | Built the initial screen/navigation foundation and shared UI components, then connected recipe pages and application entry points. | [3649cd9](https://github.com/COMP3011J-Android-2026/Group_26/commit/3649cd9), [2eac048](https://github.com/COMP3011J-Android-2026/Group_26/commit/2eac048), [ff7dcc6](https://github.com/COMP3011J-Android-2026/Group_26/commit/ff7dcc6) |
| Recipe review and cooking presentation | Improved original-instruction display, recipe review controls, cooking-page layout and visible step/timer interactions. | [2f8cd74](https://github.com/COMP3011J-Android-2026/Group_26/commit/2f8cd74), [8c87543](https://github.com/COMP3011J-Android-2026/Group_26/commit/8c87543) |
| Preference interactions | Integrated cuisine/preference selection, applied-versus-draft state, save/discard behaviour and their effect on Browse/Ingredients searches. | [e1c711c](https://github.com/COMP3011J-Android-2026/Group_26/commit/e1c711c), [3ea5bca](https://github.com/COMP3011J-Android-2026/Group_26/commit/3ea5bca), [ac7ea9a](https://github.com/COMP3011J-Android-2026/Group_26/commit/ac7ea9a) |
| Favorites and recipe interactions | Improved favorite actions and retry feedback, recipe previews, zoomable images and interactions around saved recipe information. | [de80ea2](https://github.com/COMP3011J-Android-2026/Group_26/commit/de80ea2), [355481f](https://github.com/COMP3011J-Android-2026/Group_26/commit/355481f) |

### Learning Outcomes Linked to This Work

1. Apply Compose and ViewModel/state-flow concepts from Lecture 03 so screens render state and send explicit events instead of owning business transitions.
2. Separate original recipe information from an editable working draft, and make review/confirmation visible before handing the recipe to cooking.
3. Connect Room/Flow updates from Lecture 09 to the interface while preserving unsaved edits and showing save failures instead of silently applying defaults.
4. Use emulator/debugging practices from Lecture 14 to inspect navigation, loading/error states and layout. UI test doubles do not prove real voice or model-service behaviour.

### Review Scope

The following four areas define Hu Zhuoxu's review checklist; completion is to be confirmed by the member.

| Area | Checks to perform and explain | Current code entry point |
| --- | --- | --- |
| Navigation and screen state | Check tab/page entry and return paths, state after navigation, and visible loading, empty and retry states. | [CookingApp](app/app/src/main/java/com/group26/aicooking/ui/CookingApp.kt) |
| Review/cooking interface | Check original-instruction access, editing/confirmation controls and reachable step/timer controls without claiming automatic progression. | [RecipeReviewScreen](app/app/src/main/java/com/group26/aicooking/ui/review/RecipeReviewScreen.kt), [CookingScreen](app/app/src/main/java/com/group26/aicooking/ui/cooking/CookingScreen.kt) |
| Preference forms | Check draft-versus-saved choices, save/discard prompts, error feedback and consistent use of applied preferences. | [PreferencesViewModel](app/app/src/main/java/com/group26/aicooking/ui/preferences/PreferencesViewModel.kt), [PreferencesScreen](app/app/src/main/java/com/group26/aicooking/ui/preferences/PreferencesScreen.kt) |
| Favorites/images | Check save/remove/undo feedback, duplicate taps, source snapshots and opening/closing fitted image views. | [FavoritesViewModel](app/app/src/main/java/com/group26/aicooking/ui/saved/FavoritesViewModel.kt), [RecipeImageViewer](app/app/src/main/java/com/group26/aicooking/ui/components/RecipeImageViewer.kt) |

## AI-Assisted Maintenance

The team-provided maintenance summary is:

- Refactoring code.
- Optimising code structure.
- Correcting syntax.
- Removing redundant parts.

These four items describe maintenance assistance. The broader project-level AI-assisted development record remains in [Technical Decisions](docs/technical-decisions.md#6-ai-tools-usage); this summary does not replace it or imply that all code was independently hand-written. Each member remains responsible for understanding and explaining the code associated with their contribution.

## Summary and Confirmation

| Member | Selected contribution areas | Learning focus | Review scope status |
| --- | --- | --- | --- |
| Zhang Bo | Recipe API/mapping; advanced search; Room storage; timer foundations | Data modelling, uncertain search attributes, persistence and timer state | Four code-based review areas prepared; member confirmation outstanding |
| Cao Xiang | Account AI, speech, recipe discovery and editing, Shopping, localisation, recommendations and camera | AI validation, Kotlin request lifecycle, Android resources and persistence, and verification | [Beta report and commit evidence](#cao-xiang) |
| Hu Zhuoxu | Compose/navigation; recipe/cooking presentation; preference interactions; favorites/images | UI state, source/draft separation, persistence feedback and debugging | Four code-based review areas prepared; member confirmation outstanding |

The shared 8 November result of 116 passing JVM tests, successful APK builds and Lint with no errors belongs to the repository as a whole. It is not credited as a personal test run without supporting evidence. Instrumented/real-device/model validation and the recorded navigation failure remain bounded as described in [Weekly Progress](docs/weekly-progress.md).

The original Alpha sections reflect their milestone scope. [Beta technical decisions](docs/technical-decisions.md) record the shipped source features and remaining verification work.
