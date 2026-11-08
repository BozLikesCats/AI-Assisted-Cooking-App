# Individual Contributions and Learning

## Reporting Basis

- **Group:** 26
- **Application:** AI-Assisted Cooking
- **Updated:** 2026-11-08
- **Repository:** [Group_26](https://github.com/COMP3011J-Android-2026/Group_26)
- **Evidence:** Published `main` commits, current application code, the final Alpha progress report and the updated Alpha presentation reviewed on 8 November.

Each member has four selected contributions, four learning points and four review areas. This gives the summary a balanced level of detail; it does not assert equal hours, equal percentages or exclusive ownership. Additional work can be found in Git history and [Weekly Progress](docs/weekly-progress.md). Learning points are linked to the member's implementation areas and the Alpha materials. The members must confirm their own learning and completed reviews; the review scope below is a code-based checklist, not a signed record that all checks have already been performed.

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
- **Recorded GitHub account / Git author:** xc927-code
- **Primary responsibility:** AI connection, request handling, speech and preparation assistance.

### Selected Contributions

| Area | Contribution supported by the commits | Representative commits |
| --- | --- | --- |
| Direct AI connection | Connected the direct model client, temporary configuration and structured cooking answers, with response validation and connection/error handling. | [94ce617](https://github.com/COMP3011J-Android-2026/Group_26/commit/94ce617), [8b45ffe](https://github.com/COMP3011J-Android-2026/Group_26/commit/8b45ffe) |
| Asynchronous cooking requests | Integrated recipe/step/timer context, cancellation, bounded retry and stale-result rejection so a late answer cannot update the wrong cooking context. | [5fc6481](https://github.com/COMP3011J-Android-2026/Group_26/commit/5fc6481), [94ce617](https://github.com/COMP3011J-Android-2026/Group_26/commit/94ce617), [8b45ffe](https://github.com/COMP3011J-Android-2026/Group_26/commit/8b45ffe) |
| Voice interaction | Connected native speech recognition and TTS to cooking questions, local step commands, confirmation and text/button alternatives. | [e855dcb](https://github.com/COMP3011J-Android-2026/Group_26/commit/e855dcb) |
| AI preparation suggestions | Added optional preparation/equipment task generation from reviewed recipe input, response checks and editable checklist integration. | [f5c0e95](https://github.com/COMP3011J-Android-2026/Group_26/commit/f5c0e95) |

### Learning Outcomes Linked to This Work

1. Treat model output as external data: validate its structure and keep step/timer actions under application control rather than executing generated instructions.
2. Apply ViewModel, coroutine cancellation and lifecycle concepts from Lecture 03 to delayed requests, step changes and bounded retries.
3. Apply runtime microphone permissions from Lecture 13 and lifecycle cleanup to speech recognition/TTS, retaining manual input when device services fail.
4. Build preparation prompts from a reviewed snapshot and validate task references. A plausible AI suggestion does not establish physical ingredient availability or correctness.

### Review Scope

The following four areas define Cao Xiang's review checklist; completion is to be confirmed by the member.

| Area | Checks to perform and explain | Current code entry point |
| --- | --- | --- |
| Model connection | Check temporary-key configuration/expiry, request bounds and strict answer parsing; executable model actions must remain rejected. | [DirectModelAiClient](app/app/src/main/java/com/group26/aicooking/ai/DirectModelAiClient.kt), [ModelApiSettings](app/app/src/main/java/com/group26/aicooking/ai/ModelApiSettings.kt) |
| Request context | Check cancellation, retry eligibility and rejection of results after recipe/step changes; identify the current cross-step memory gap. | [AiTask](app/app/src/main/java/com/group26/aicooking/ai/AiTask.kt), [CookingViewModel](app/app/src/main/java/com/group26/aicooking/ui/cooking/CookingViewModel.kt) |
| Speech controls | Check permission denial, duplicate/late callbacks, TTS cleanup and step-change confirmation, keeping text/buttons available. | [VoiceController](app/app/src/main/java/com/group26/aicooking/voice/VoiceController.kt), [CookingVoiceControls](app/app/src/main/java/com/group26/aicooking/voice/CookingVoiceControls.kt) |
| Preparation suggestions | Check task structure/source references, late-response handling and preservation of user edits; unfinished checks require confirmation. | [PreparationChecklistContract](app/app/src/main/java/com/group26/aicooking/ai/PreparationChecklistContract.kt), [PreparationChecklistViewModel](app/app/src/main/java/com/group26/aicooking/ui/preparation/PreparationChecklistViewModel.kt) |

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

These four items describe maintenance assistance. The broader project-level AI-assisted development record remains in [Technical Decisions](docs/technical-decisions.md#9-ai-assisted-development-and-review); this summary does not replace it or imply that all code was independently hand-written. Each member remains responsible for understanding and explaining the code associated with their contribution.

## Summary and Confirmation

| Member | Selected contribution areas | Learning focus | Review scope status |
| --- | --- | --- | --- |
| Zhang Bo | Recipe API/mapping; advanced search; Room storage; timer foundations | Data modelling, uncertain search attributes, persistence and timer state | Four code-based review areas prepared; member confirmation outstanding |
| Cao Xiang | Direct AI; asynchronous context; native voice; AI preparation tasks | Structured output, request lifecycle, permissions/audio and reviewed AI input | Four code-based review areas prepared; member confirmation outstanding |
| Hu Zhuoxu | Compose/navigation; recipe/cooking presentation; preference interactions; favorites/images | UI state, source/draft separation, persistence feedback and debugging | Four code-based review areas prepared; member confirmation outstanding |

The shared 8 November result of 116 passing JVM tests, successful APK builds and Lint with no errors belongs to the repository as a whole. It is not credited as a personal test run without supporting evidence. Instrumented/real-device/model validation and the recorded navigation failure remain bounded as described in [Weekly Progress](docs/weekly-progress.md).

Session-long conversation memory, wake-word interaction, background timer delivery, visual AI and other items in the [agreed plan](docs/technical-decisions.md#11-agreed-development-plan) remain future work and are excluded from completed contributions. Member confirmation should check factual contribution statements, individual learning and actual review completion; it need not force equal hours or contribution percentages.
