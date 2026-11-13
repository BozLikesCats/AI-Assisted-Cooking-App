# Alpha askCooking handoff

These files describe the historical gateway contract and contain explicit offline fixtures, not real model results. The current app uses the [direct model contract](../alpha-direct-v1/README.md). W6 files remain frozen historical samples. Only askCooking changes prompt version to `alpha-ask-v1`; schemaVersion stays 1, and other operations keep `w6-text-v1`.

## Request and response

Use the existing `POST {own-HTTPS-base}/v1/ai/askCooking`, request IDs, exact context echo, response parser and optional gateway Bearer access contract. `timerIsDemonstration` is false. `timerStatus` maps null to WAITING, RUNNING to ACTIVE, and the other Timer statuses to FINISHED/CANCELLED. `timerSeconds` is the configured full duration, while `timerRemainingSeconds` is null before starting and a captured integer otherwise. Cancellation is not pause; a restart uses the full configured duration.

`askCooking.request.json` and `askCooking.normal.json` pair exactly. `askCooking.failure.json` has an old contextGeneration and must be rejected. `askCooking.timer-cases.json` contains four complete request/response pairs for WAITING, ACTIVE, CANCELLED and FINISHED. Its outer `evidence` and `cases` fields organize offline fixtures only; they are not a new wire envelope. The retired Alpha test files were removed during the 2026-11-05 cleanup; `DirectModelAiClientTest` still adapts the request fixture for the current direct contract. The explicit offline model name is never evidence of a real model call.

Responses still echo requestId/operation/promptVersion/context, identify the actual model, and require finishReason=stop. The model emits only the `content` object; the gateway assembles and validates the envelope. `askCooking.prompt.md` asks for `message` and `proposedAction:null`. The existing parser still validates compatible action suggestions, but the app never executes them. User confirmation controls remain the only way to change steps or timers.

Ticks update remaining time without invalidating AI. Timer start/cancel/finish, step changes, replacement, restart and completion invalidate obsolete answers/retries. Navigation/background still invalidate page requests, independently of the in-memory timer. Returned time is a request snapshot, not a promise about the moment an answer renders.

Retain 30-second askCooking deadline, 262144-byte response cap, safe HTTP error handling, no automatic retry or redirect, and at most one explicit immutable-snapshot retry with a new ID/retryOfRequestId. A retry retains the original timer snapshot even if seconds have passed; send a fresh question to capture new remaining time. Editing the question disables its old retry; every-second ticks do not. Server-side keys stay off the client. Server validation, quota enforcement and upstream cancellation behavior are not proven by local tests.

## Team handoff

The historical assignment placed timer/context semantics with Zhang Bo, gateway and Alpha prompt/client work with Cao Xiang, and UI consumption with Hu Zhuoxu. No human teammate sign-off is implied. Standalone stage reports were removed during repository cleanup. Historical service instructions remain in the [gateway guide](../../../gateway/README.md); current app configuration is in the [direct API guide](../../../docs/technical-decisions.md#model-configuration-and-request-boundaries). The samples here remain offline fixtures; separate historical live captures are under `gateway/evidence/`. One synthetic WAITING call does not establish four-state live or Android device acceptance. The original Zhang Bo local handoff remains historical and is not assumed to have been uploaded.
