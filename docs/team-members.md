# Team Members


## Group Information

| Information | Details |
|---|---|
| Group Number | 26 |
| Project Title | AI-assisted Cooking App |


---

# Team Members


| Name | Student ID | GitHub Username | Role   | Responsibilities |
|---|---|-----------------|--------|---|
| Zhang Bo | 24107701 | BozLikesCats | API and data | Remote APIs, local storage, filtering, cooking state and timer scheduling. |
| Cao Xiang | 24107712 | xc927-code | AI dialogue and voice | Recipe preparation, prompts, structured parsing, dialogue, STT/TTS and timer announcements. |
| Hu Zhuoxu | 24107721 | 24372224 | UI and interaction | Compose screens, navigation, ViewModels, confirmations, permission flows and UI validation. |

## Completed Contributions as of 2026-10-25

The responsibilities above describe ownership, including planned work. The entries below are supported by the current source and Git history at `bb38de9`; they do not imply completion of every responsibility or individual review of all AI-assisted code.

| Member | Implemented contributions | Representative commits |
|---|---|---|
| Zhang Bo | TheMealDB endpoints, DTOs and mappings; recipe/cooking domain models; `TimerManager`; multi-ingredient, area, exclusion, combined and missing-ingredient search; ingredient-based dietary rules; instruction-to-step parsing and corresponding unit-test sources. Advanced search use cases are not yet wired to the main UI. | `90a18d0`, `251bcb4`, `83426e2`, `c066cdb`, `0bb8fab`, `c7cad00`, `cc062c0`, `789d3f2`, `9411935`, `384a95d`, `bb38de9` |
| Cao Xiang | AI contracts, HTTPS client, strict parsing and request lifecycle; Android speech/TTS and local camera interfaces; cooking timer integration; Alpha context/voice fixes; Python askCooking gateway, SQLite call ledger and closed-mode HTTPS deployment. Recipe preparation/extraction have client flows, but no corresponding server routes. | `5fc6481`, `fba8176`, `b501d56`, `f080070`, `202301f` |
| Hu Zhuoxu | Compose project and navigation; recipe review/editing and independent cooking snapshots; isolated visual/prototype states and UI verification tools; Preferences/Settings layouts; online recipe browsing, image/detail display and cooking-page refinements. | `3649cd9`, `2eac048`, `68b20ea`, `fb151ba`, `ff7dcc6`, `2f8cd74` |

See [Weekly Progress](weekly-progress.md) for dated evidence and verification limits. Room-backed favorites/preferences, advanced-search UI integration, automatic background reminders and physical-device voice acceptance are not recorded as completed.




