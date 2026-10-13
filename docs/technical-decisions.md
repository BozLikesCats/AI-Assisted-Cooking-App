# Technical Decisions

## Team Information

- **Group Number:** 26
- **Project Name:** AI-assisted Cooking App

## Current Status

Application development has not started, as confirmed on 2026-10-13. This document records the technical direction in the team's PDF and presentation, the reasons that follow from the proposed workflow, and decisions still to be made. Planned technologies are not yet implemented or validated in the application.

## 1. Application Architecture

**Architecture Used:** To be confirmed during the architecture-planning stage. The project PDF describes MVVM as part of the candidate Food-Recipes-App repository; it does not establish MVVM as our selected architecture.

**Reason for Selection:** The final architecture should support the connected recipe-discovery and cooking-assistance workflow while keeping the implementation understandable and maintainable. The selected structure will be recorded after evaluating the candidate foundation and the integration requirements.

The planned responsibilities are:

- Obtain ingredients, preferences, recipe selections, questions, and progress reports through text, voice, and UI controls.
- Retrieve candidate recipes, match ingredients, combine preferences, and support recommendations.
- Provide AI responses using the selected recipe and current cooking step.
- Manage cooking-step state and actual timers within the app.
- Store preferences, saved recipes, and relevant application data locally.
- Present recipe results, instructions, conversation responses, timer information, and spoken reminders.

These responsibilities follow the presentation's data-support and voice-guidance workflows. The specific modules, state-management structure, and lifecycle/recovery behavior remain to be designed.

## 2. Programming Language and Development Environment

### Programming Language

**Selection:** Kotlin, as specified in the project PDF.

**Reason:** Kotlin is the team's planned primary language for the Android application and is also used by the candidate recipe foundation. It will be used to implement the proposed recipe, speech, AI, storage, and cooking-control features.

### Development Tools

**Tools Used / Planned:**

| Tool | Planned Purpose | Status |
|---|---|---|
| Android Studio | Develop and build the Android application. | Specified in the project outline; application setup remains pending. |
| Git / GitHub | Version control, collaboration, progress tracking, and contribution records. | Repository exists; application development has not started. |

The Android SDK levels, dependency versions, package name, and build configuration will be recorded when the application project is set up.

## 3. Data Storage Decisions

### Storage Technology

**Technology Used / Planned:** Room for local persistence.

**Reason for Selection:** The project PDF explicitly assigns Room to user preferences, saved recipes, and application data. Local persistence supports retaining these user choices between application sessions and reusing them in recipe discovery.

### Data Stored

| Data | Planned Use | Detail Still to Be Decided |
|---|---|---|
| User preferences | Cooking-time, flavor, dietary, and cuisine preferences used in filtering and recommendations. | Fields, permitted values, defaults, and update rules. |
| Saved recipes / favorites | Recipes selected for later access through the favorites interface. | Stored recipe fields and refresh behavior. |
| Relevant application data | Data needed to support the agreed recipe and cooking workflow. | Exact retention scope, including whether and how cooking-session state is persisted. |

The database schema and data-update behavior have not been finalized. Remote recipe information and locally saved information will be distinguished. User accounts, cloud synchronization, and complete offline AI operation are not part of the current outline.

## 4. External APIs and Services

| API / Service | Purpose | Link |
|---|---|---|
| TheMealDB API | Planned source of recipe information, ingredients, categories, cuisines, cooking instructions, and images. | [Service website](https://www.themealdb.com/) |
| Android Speech Recognition API | Convert spoken ingredient descriptions, questions, and progress reports to text. | [SpeechAndText reference repository](https://github.com/ndenicolais/SpeechAndText), supplied in the project PDF. |
| Android Text-to-Speech API | Read AI responses, cooking instructions, and timer reminders aloud. | [SpeechAndText reference repository](https://github.com/ndenicolais/SpeechAndText), supplied in the project PDF. |
| LLM API | Interpret questions and ingredient input, support recommendations, and explain cooking steps using recipe context. | Provider to be confirmed; [openai-kotlin](https://github.com/aallam/openai-kotlin) is the candidate client reference. |

### Justification

TheMealDB is the proposed recipe-data source for browsing, matching, recommendations, and the selected cooking instructions. The team must verify whether its data supports all proposed preference attributes and structured timer information before relying on those fields.

Speech recognition will let users provide input while cooking. TTS will deliver instructions and reminders audibly, supporting the project's aim of reducing repeated screen interaction. Text and button alternatives are part of the planned workflow.

The LLM API will support natural-language understanding and explanations tied to the selected recipe and current step. The app will remain responsible for cooking progress and actual countdowns. The LLM provider, model, access arrangement, service limits, and credential handling are still to be selected.

API failures, unavailable speech services, and missing data will need understandable feedback and appropriate fallback behavior. Those behaviors and the actual integration results will be documented during development.

## 5. Libraries and Open Source Components

The PDF and presentation identify the following technologies and candidates. Their exact versions, compatibility, licenses, and applicable usage terms still require evaluation.

| Library / Resource | Purpose | Link | License |
|---|---|---|---|
| Food-Recipes-App | Candidate foundation for recipe data access, browsing, search, categories, and favorites. | [Repository](https://github.com/samehesmael277/Food-Recipes-App) | To be verified before reuse. |
| SpeechAndText | Reference for connecting Android speech input and output. | [Repository](https://github.com/ndenicolais/SpeechAndText) | To be verified before reuse. |
| openai-kotlin | Candidate LLM API client. | [Repository](https://github.com/aallam/openai-kotlin) | To be verified for the selected version. |
| Jetpack Compose | Build the recipe-discovery, preference, and cooking-assistance interfaces. | Not provided in the supplied outline. | To be verified for the selected dependencies. |
| Retrofit | Communicate with TheMealDB and other appropriate web APIs. | Not provided in the supplied outline. | To be verified for the selected version. |
| Room | Store preferences, favorites, and relevant application data locally. | Not provided in the supplied outline. | To be verified for the selected dependencies. |
| Coroutines / Flow | Support asynchronous operations and reactive data handling. | Not provided in the supplied outline. | To be verified for the selected dependencies. |

### Modifications Made

No application-code modifications or component integrations are recorded at this stage.

The planned additions to any suitable reused foundation are combined preference recommendations, ingredient matching, conversational ingredient input, contextual voice assistance, user-confirmed step control, recipe-based timers, and improvements to the connected UI workflow. Actual reused code, modifications, attribution, and validation results will be recorded when implemented.

## 6. AI Tools Usage

### Tool Used

Codex has been used in this documentation session to organize the supplied materials and populate repository documents. The app's planned LLM API is a separate runtime feature; its provider and model remain unconfirmed.

### Purpose

The documentation assistance covers extracting and organizing requirements, aligning the repository outline with the PDF and PPT, identifying unresolved differences, and drafting the development plan and technical decision record.

### How It Was Used

The supplied materials were read and compared with the repository templates. Drafted content was checked against the project requirements, with unconfirmed choices and planned work identified explicitly. Markdown changes are reviewed through file readback and Git diff checks.

Application implementation has not started. Code generation, debugging, and runtime-test outcomes are therefore not recorded as completed AI-assisted development activities. Any later use should record the actual task and verification performed. The teaching requirements remain that the team understands, tests, and validates generated or reused code and can explain the submitted implementation.

## 7. Important Technical Decisions

### Decision 1: Preserve Recipe and Step Context in Voice Guidance

**Status:** Planned behavior specified in the PDF and presentation.

**Problem:** A cooking assistant must answer questions about the dish and step the user is actually following, while allowing explanations and follow-up questions without losing progress.

**Chosen Solution:** Connect speech-to-text, intent processing, selected-recipe and current-step context, the LLM API, and TTS. Keep progress under application control. Support repeat, explain, previous-step, and confirmed next-step actions, with button alternatives.

**Reason:** This supports the project's proposed contribution of contextual cooking dialogue and a connected flow from recipe selection to practical cooking assistance.

### Decision 2: Start Timers Only After User Confirmation

**Status:** Planned behavior explicitly specified in the project PDF.

**Problem:** Reading an instruction does not mean the user has completed its prerequisite action. Starting a countdown too early or advancing after a reminder could lose track of actual cooking progress.

**Chosen Solution:** Start a recipe-based timer only after the user confirms the relevant starting condition. Let the app run the countdown, then speak the reminder and next instruction when it finishes. Keep step progression subject to user confirmation. Questions and repeated instructions must not change the current step.

**Reason:** The timing and step state should follow the user's actual progress. The presentation's five-minute simmering example illustrates this rule; its duration is specific to that example recipe.

### Decisions Still Pending

- Overall architecture, Android SDK levels, package name, and dependency versions.
- Evaluation of candidate repositories and permission to reuse their code or assets.
- LLM provider, model, access design, and credential protection.
- Recipe attributes needed for combined filtering, structured steps, and timer durations.
- Database schema, retained application data, and update rules.
- Speech-service behavior, supported languages, and error handling.
- Timer and cooking-session behavior during interruption, app lifecycle changes, and recovery.

## 8. Security and Privacy Considerations

The following requirements come from the teaching materials and will guide implementation:

| Area | Planned Approach | Status |
|---|---|---|
| User data | Store only information needed for the agreed features and define access, retention, and update behavior. | Preferences and saved recipes are planned; detailed rules remain to be designed. |
| Authentication | Introduce account handling only if it becomes part of an agreed requirement. If passwords are introduced, they must not be stored as plain text. | Registration and login are not specified in the current outline. |
| Permissions | Request permissions appropriate to the selected features, explain their purpose, and handle denial with relevant alternative controls. | Exact permissions and runtime behavior remain to be defined. |
| API credentials | Protect private credentials and exclude secrets from the repository, shared documentation, and submission materials. | The API access and credential-handling design is pending. |
| External data transfer | Consider what recipe, preference, and conversation data must be sent to services, use secure transmission, and avoid exposing unnecessary personal information. | Service selection and data-handling details remain to be evaluated. |
| Validation | Check error handling, permission behavior, persistence, and service interactions as they are implemented. | No application security or runtime checks have been completed. |

## 9. Future Improvements

No implemented feature has yet been recorded as omitted because of time limits, since development has not started.

The presentation identifies missing-ingredient details as an optional enhancement to meal suggestions. Its scope can be considered after the core recommendation and cooking-assistance workflow is established.

Further improvements should be recorded from actual testing and feedback, with a clear reason for deferral. The core features already promised in the outline remain planned scope and should not be relabeled as optional improvements without an explicit project change.

## Source References

- `Project_Overview.pdf`, pages 1–3: candidate foundation, planned contributions, cooking-control rules, APIs, tools, and planning stage.
- `Outline.pptx`, slides 6–11: candidate components, data and voice workflows, timer example, and UI prototypes.
- Teacher's four-aspect requirements, particularly external-service handling, data storage, privacy, and AI-assisted development.
- The development status confirmed on 2026-10-13 and the documentation work performed in this chat.

Source locations and the complete baseline are recorded in [Project Requirements](../docs_we_add/project-requirements.md). Product scope is detailed in [Project Outline](project-outline.md).
