# Team Members

## Group Information

| Information | Details |
| --- | --- |
| Group Number | 26 |
| Project Title | AI-Assisted Cooking |
| Last Updated | 2026-11-06 |

## Members and Agreed Responsibilities

The names, student IDs, GitHub usernames and primary roles below retain the team's existing record. This revision clarifies collaboration boundaries; it does not reassign ownership or certify completed contributions.

| Name | Student ID | GitHub Username | Primary Role | Responsibilities |
| --- | --- | --- | --- | --- |
| Zhang Bo | 24107701 | BozLikesCats | API and data | Recipe APIs and mapping, local storage, matching/filtering, cooking state and timer scheduling. |
| Cao Xiang | 24107712 | xc927-code | AI dialogue and voice | Model connection, recipe/preparation prompts, structured parsing, contextual dialogue, speech recognition/TTS and timer-announcement integration. |
| Hu Zhuoxu | 24107721 | 24372224 | UI and interaction | Compose screens, navigation, screen ViewModels, confirmations, permission interactions, integration and UI validation. |

## Collaboration Boundaries

| Shared area | Coordination under the existing roles |
| --- | --- |
| Recipe discovery and preferences | Data/filtering rules and storage are coordinated with Zhang Bo; screens, saved-state feedback and navigation with Hu Zhuoxu. |
| Recipe review and preparation | Cao Xiang coordinates AI input/output and parsing; Hu Zhuoxu coordinates review/checklist interactions; the cooking handoff must respect the data and timer contracts. |
| Cooking and voice | Zhang Bo's state/timer responsibilities and Cao Xiang's voice/AI responsibilities meet through explicit confirmation; Hu Zhuoxu coordinates the visible controls and error states. |
| Favorites and Shopping | Storage and duplicate-handling rules require data review; UI integration requires interaction review. Final feature ownership and contributions must be confirmed by the members. |
| Integration and delivery | Each member reviews their area and can explain it. The Beta/Final release coordinator and submission owner have not yet been recorded. |

These boundaries describe how the existing roles should cooperate. They do not infer sole authorship from a commit author or from who operated an AI tool.

## Contribution Records and Items to Confirm

Actual work, commit references, challenges and verification are recorded in [Weekly Progress](weekly-progress.md). [CONTRIBUTION.md](../CONTRIBUTION.md) remains the individual contribution record and needs member confirmation before submission.

The team should confirm:

- Whether the primary roles still reflect the current division of work, including preparation and Shopping.
- Each member's actual contributions, reviews, collaborations and learning outcomes.
- Ownership of the remaining navigation regression, dependency review and device checks.
- The release coordinator, submission owner and current course deadlines.

Existing contribution records identify substantial Codex-assisted work. Each member must understand and be able to explain the changes they claim; AI assistance, implementation, review and final contribution assessment should remain distinguishable.

## Revision Record

On 2026-11-06, the application name and document structure were updated, the duplicate heading was removed and collaboration boundaries were clarified. Identity fields and the three existing primary roles were preserved.
