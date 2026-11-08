# Project Outline

## 1. Application Information

| Item | Details |
| --- | --- |
| Application | AI-Assisted Cooking |
| Group | 26 |
| Category | Food & Drink |
| Target users | Students and young adults learning to cook independently |
| Platform | Android; minimum API 26, target/compile API 36 |
| Last updated | 2026-11-08 |

This outline describes application commit `436b6b3` and the Alpha material review on 8 November. “Implemented” describes connected code; actual verification and unresolved failures are recorded in [Weekly Progress](weekly-progress.md). The plan below preserves proposed features without presenting them as completed.

## 2. Project Idea and Objectives

AI-Assisted Cooking connects recipe discovery to practical cooking support. A beginner can choose recipes using available ingredients and preferences, check the original instructions, prepare ingredients and equipment, and ask questions about the current cooking step.

The main objective remains the voice-first interactive cooking assistant highlighted in the outline feedback. Explicit voice input and spoken guidance reduce repeated screen interaction, while buttons remain available. The application owns cooking progress and timers; an AI answer cannot advance a step or start a countdown.

The project has three objectives:

1. Help users find suitable recipes using ingredients, time, flavour, diet, cuisine and difficulty.
2. Provide contextual questions and explanations tied to the reviewed recipe, current step and recent conversation.
3. Connect recipe review, preparation, shopping, confirmed step control and local storage in a usable Android workflow.

Cooking with a phone on a stand is a practical demonstration scenario. Voice availability, recognition errors and network failures must not prevent manual use.

## 3. Related Applications and Project Contribution

The following public product descriptions were checked on 2026-11-05. They describe reference features, not a complete hands-on comparison or proof that competitors lack other capabilities.

| Reference | Relevant features and source | Relationship to this project |
| --- | --- | --- |
| Allrecipes | Recipe/ingredient search, ratings, reviews and saving through MyRecipes. [Official site](https://www.allrecipes.com/) | Recipe discovery and saved recipes are established features. Our project connects the selected recipe to a reviewed cooking session and contextual questions. |
| Tasty | Videos, step-by-step cooking, saved recipes, filters and time-based suggestions. [Android listing](https://play.google.com/store/apps/details?id=com.buzzfeed.tasty). Its [iOS listing](https://apps.apple.com/us/app/tasty-recipes-cooking-videos/id1217456898) also describes an AI recipe assistant. | Step guidance, recommendations and AI alone are not unique contributions. Our focus is the integration of explicit confirmation, current-step context and preparation in our Android implementation. |
| SideChef | Guided cooking with photos, videos and voice commands, preference filters, meal planning and shopping lists. [Official app page](https://www.sidechef.com/download/) | Voice control and shopping lists already exist in related products. Our implementation emphasizes preserving reviewed instructions and cooking state when questions, retries or interruptions occur. |

The project's contribution is the connected implementation: local recipe matching, source-preserving review, preparation suggestions, missing-ingredient shopping, and contextual voice/text questions with application-controlled steps and timers. It is not a claim to have invented recipe search, voice cooking or AI recipe assistance.

## 4. Features and Current Scope

| Feature | Current behaviour | Implementation and boundary |
| --- | --- | --- |
| Browse and recipe details | Search names/categories; inspect ingredients, instructions, images and source information. | The production source is a bundled snapshot of 793 TheMealDB recipes dated 2026-10-30. Search works locally; remote images still need their service. |
| Preferences | Save time, flavour, diet, cuisine and estimated difficulty selections. | Room persists committed choices. Filters distinguish missing evidence from a confirmed match; time and difficulty estimates are labelled. |
| Ingredients | Enter or transcribe available ingredients, find recipes, inspect available/missing ingredients and shuffle results. | Matching and ranking are local. Names are compared, not available quantities. AI extraction of ingredients from free-form text remains unavailable. |
| Favorites | Save original recipe snapshots from supported recipe entry points; browse Saved; remove and undo. | Room stores snapshots and source metadata. Changing preferences does not hide saved recipes. |
| Startup suggestion | Offer one recipe at launch, with open/dismiss choices. | Random local selection after category/tag filtering: breakfast at 06:00-09:59; desserts at 00:00-05:59, 15:00-16:59 and 21:00-23:59; non-breakfast recipes otherwise. No saved-preference or AI matching is applied. |
| Recipe check | Review source instructions and edit the working steps before cooking. | The reviewed submission is frozen for handoff; the original recipe remains separate. AI rewriting of recipe steps remains unavailable. |
| Preparation checklist | Check ingredients; add, edit and check preparation/equipment tasks. | An optional model request suggests tasks from the reviewed input. Users can prepare manually; unfinished checks require confirmation before starting. |
| Shopping | Add recipe ingredients, selected missing preparation ingredients or manual items; edit amounts and mark purchased. | Room persists the list. Entries retain source identities and amounts, with duplicate handling and retry on failed writes. |
| Cooking and voice | Read instructions, ask questions, repeat/explain a step, and confirm previous/next/finished actions. | Android speech recognition/TTS and the direct model client are connected. Local commands remain usable without a model key; real-device audio acceptance is still needed. |
| Conversation context | Send the recipe, current step, timer state and up to six prior messages with a question. | The current UI clears messages on confirmed next/previous steps. Full cooking-session memory and cross-step follow-ups are the first planned extension, not a completed feature. |
| Step timer | Start a reviewed duration after confirmation; display countdown and completion state. | Application-owned, in-memory timer. Persistent background alarms, guaranteed lock-screen spoken reminders and process-death recovery are not implemented. |
| Camera/visual features | Camera capture and isolated visual demonstrations exist. | Automatic recognition of cooking actions from photos/video is not implemented and is outside the current accepted core flow. |

The main workflow is:

```text
Browse / Ingredients / Saved / Startup suggestion
    → Recipe details → Recipe check → Preparation checklist → Cooking
                                              ↕
                                           Shopping
```

A question does not change the step. Starting preparation does not replace an active cooking session; replacing a session or starting with incomplete preparation requires the corresponding confirmation.

## 5. Four Aspects of the Application

| Aspect | Current implementation |
| --- | --- |
| Data input | Preferences, ingredient text/transcription, recipe selection, reviewed steps, preparation checks, shopping edits, cooking questions and confirmed controls. |
| Data processing | Local filtering and ingredient matching; estimated attributes; source-preserving step parsing; checklist validation; contextual AI questions; deduplication and timer/state transitions. |
| Data storage | Room v3 stores preferences, favorite snapshots and Shopping. The recipe catalogue is a packaged snapshot. Cooking sessions, drafts and temporary API credentials remain in memory. |
| Data output / UI | Compose lists, details, preparation and cooking screens, visible error/retry states, timer status, text answers and available speech output. |

The four aspects form one workflow rather than disconnected demonstrations. Source data, project estimates and model suggestions are presented as different kinds of information.

## 6. UI and Interaction Design

The main tabs are Browse, Ingredients, Saved and Shopping. Preferences, Settings, recipe details, review, preparation and cooking provide the related flows. Developer tools contain clearly separated fixed demonstrations.

The current identity uses the name **AI-Assisted Cooking**, a chef-hat icon, pale yellow surfaces and dark readable text. Difficulty labels retain their distinct light-green, green, yellow and red colours and include text, so colour is not the sole cue.

Recipe images open a fitted, zoomable viewer; card information opens a preview with an explicit View recipe action. The cooking page keeps step and voice controls reachable. Loading, empty, unavailable, denied-permission and retry states are part of the interaction design.

Large text, keyboard visibility, rotation and phone/tablet layouts have been exercised in development. This does not establish complete accessibility or device coverage; the remaining navigation test failure and real-device checks are tracked in the progress report.

## 7. Technologies, Reuse and Attribution

| Resource | Adoption and purpose |
| --- | --- |
| Kotlin, Compose, Material 3, Navigation, ViewModel/StateFlow | Implemented UI and state architecture. |
| Room, Coroutines/Flow | Persistent data, asynchronous operations and observable state. |
| Retrofit, OkHttp, kotlinx.serialization | Recipe adapters and the structured model connection. |
| Coil and CameraX | Recipe image loading and camera capture. Capture does not imply visual AI analysis. |
| Android speech recognition and Text-to-Speech | Native speech input/output with manual alternatives. |
| TheMealDB | External source of the dated recipe snapshot, source links and remote image URLs. |
| Alibaba Cloud Model Studio | Direct Chat Completions integration for cooking questions and preparation suggestions; the configured model and temporary credential are supplied in Settings. |

The original proposal named [Food-Recipes-App](https://github.com/samehesmael277/Food-Recipes-App), [SpeechAndText](https://github.com/ndenicolais/SpeechAndText) and [openai-kotlin](https://github.com/aallam/openai-kotlin) as candidates. The repository's attribution record states that their code/assets were not integrated. The app is a Compose implementation using the libraries and services above; it must not be presented as a completed modification of one of those candidate codebases.

Library attribution is recorded in [THIRD_PARTY.md](../app/THIRD_PARTY.md). Recipe text and images remain attributed to their sources. The catalogue's redistribution terms and any additional notices required for the final distribution still need a recorded review. The selected chef icon was supplied through the AI-assisted design workflow and adopted at the user's request.

Development assistance from Codex includes implementation, debugging, testing and documentation. Team members remain responsible for understanding and explaining their work. Runtime AI assistance and AI-assisted development are separate uses.

## 8. Milestones and Remaining Work

The project owner confirmed on 8 November that the Alpha deadline is **9 November 2026 at 00:00 Beijing time (Asia/Shanghai, UTC+08:00)**: midnight at the end of 8 November. This supersedes the old Alpha planning target of 26 October. The confirmation is recorded here without claiming an independent Moodle check or a completed upload. Older Beta 16 November and Final 10 January targets still require confirmation against current course notices.

| Milestone | Schedule evidence | Current status / acceptance focus |
| --- | --- | --- |
| Alpha | 2026-11-09 00:00 Beijing time (UTC+08:00), confirmed by the project owner on 2026-11-08 | Working application and repository records exist. Final two-page PDF and 38-slide deck were reviewed; the video, ZIP and upload receipt were not checked. |
| Beta | Older target 2026-11-16; reconfirm against course notices | First extend conversation memory, then validate the connected flow and agreed improvements, retaining known limits and actual device results. |
| Final | Older target 2027-01-10; reconfirm against course notices | Respond to review feedback, complete agreed scope, validate reliability/accessibility, and prepare code, documentation and demonstration. |

The former week-12 Beta table is superseded. This plan uses calendar dates; course-week labels should only be added after the team confirms their mapping.

| Proposed work stage | Work and completion criteria |
| --- | --- |
| First after Alpha | Retain relevant questions, answers and confirmed user changes across cooking steps, with separate recipe-session histories and multi-turn continuity tests. |
| Core improvement | Improve model setup/error feedback, preparation readiness and Shopping links; diagnose the navigation regression, review Room alignment and validate actual microphone/TTS/model behaviour. |
| Planned recipe extensions | Add reviewed natural-language ingredient input, AI recipe drafts, serving-size conversion, personal recipe variants, weekly meals and supported substitution cards. Preserve vague quantities, provenance and user approval. |
| Planned UI/reliability | Complete Chinese/English interface, recognition, speech and AI responses; improve screen adaptation; add reliable background/lock-screen reminders and cooking-state recovery. |
| Later visual/voice work | Connect ingredient photos and current-step images to visual AI, with review/correction; add wake-word input after false-trigger, permission and operating-state checks. |
| Before each release | Record actual outcomes, review scope/attribution and have members explain their contributions and learning. A planned item becomes completed only after implementation and relevant validation. |

Detailed responsibilities remain in [Team Members](team-members.md); individual progress and evidence belong in [Weekly Progress](weekly-progress.md).

The acceptance criteria and implementation boundaries for all these workstreams are maintained in the [agreed technical plan](technical-decisions.md#11-agreed-development-plan). They combine the final Alpha report and updated slides; the report explicitly makes session memory the first development priority. No extension is silently dropped because it was abbreviated in a presentation overview.

## 9. Challenges and Current Responses

- **Incomplete recipe metadata:** verified facts are content-bound; project estimates are labelled, and unknown nutrition or ambiguous ingredients are not approved by default.
- **Voice ambiguity and asynchronous answers:** confirmation controls progress, while request/session identity rejects stale callbacks. Native audio still needs practical device validation.
- **Timer reliability:** elapsed-time calculations support current in-process timing. Background delivery and recovery require a separate design and acceptance decision.
- **External service failures:** manual cooking/preparation remains available; model configuration, response parsing, cancellation and bounded retry are handled explicitly.
- **Scope and integration:** prioritize the connected cooking assistant, then evaluate additional automation against time and evidence. Current failing tests are reported rather than treated as completed validation.

## 10. Project Changes and References

| Date / period | Change and effect |
| --- | --- |
| 2026-10-13 to 2026-10-20 | Original outline and P06 UI plan established the cooking workflow and isolated prototypes. P06 superseded the older week schedule. |
| 2026-10-28 to 2026-10-30 | Direct model connection, native voice integration, preference persistence and the local catalogue replaced several early prototype assumptions. |
| 2026-11-03 to 2026-11-05 | Difficulty, favorites, recipe interactions, startup suggestions, Shopping and preparation extended the connected workflow. |
| 2026-11-05 | Local branding changes adopted AI-Assisted Cooking and the pale yellow chef-icon identity. Documentation/test cleanup reduced maintenance material; unresolved tests remain disclosed. |
| 2026-11-06 documentation revision | Replaced stale “prototype only” descriptions with current scope and limits. Member confirmation and course submission status remain open; this revision does not assert teaching-team approval of scope changes. |
| 2026-11-08 Alpha reconciliation | Reviewed `436b6b3` and final Alpha materials; documented startup selection and the cross-step memory gap, refreshed verification and retained all proposed extensions with explicit acceptance criteria. |

Planning references supplied by the team are `Project_Overview.pdf`, `Outline.pptx`, the teacher's outline guidelines/exemplar, the outline evaluation rubric and the four-aspect assessment guidance. These course materials are maintained outside this repository. The recorded outline feedback prioritizes interactive voice cooking, explanation of reused/new work, practical demonstration and learning; camera/video recognition remains later work.

See [Technical Decisions](technical-decisions.md) for current implementation choices and [Weekly Progress](weekly-progress.md) for dated results and open work.
