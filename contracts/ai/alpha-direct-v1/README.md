# Alpha direct-model API contract

Prompt version: alpha-direct-ask-v1; internal schemaVersion=1, operation=askCooking.
This specification and the Android unit-test fixtures are synthetic, not real model evidence.

POST {official-Beijing-base}/chat/completions with a temporary Bearer key.
Body: model, messages (system prompt + serialized business input), stream:false,
enable_thinking:false, preserve_thinking:false, max_tokens:1024,
response_format:{"type":"json_object"}. Internal request IDs and context are not provider parameters.
The canonical prompt is DIRECT_COOKING_PROMPT in the Android client.

Parse message.content as exactly message and proposedAction:null. Require finish_reason:stop;
reject refused, action-bearing, oversized or malformed replies. Provider model and usage populate
AiReply; App request ID, prompt version and context come from the captured original request.

DirectModelAiClientTest checks HTTP mapping, input validation and the four immutable timer states
using the frozen Alpha input with the new prompt version. Unsupported operations fail locally;
there is no production gateway or fixed-answer fallback.
See docs/alpha-direct-api.md for manual configuration and credential handling.

## Failure and retry behavior (same contract version)

Configuration, expiry, input and request-size failures are local: no HTTP call and no original-request retry.
Once dispatch begins, failures include a conditional warning that service usage may have occurred;
active cancellation/page interruption uses the same warning. Never interpret failure as zero usage,
and never display raw provider errors, Authorization or key values. Codes and retry eligibility are unchanged:
401/403 = ACCESS_DENIED, 429 = LIMIT (stop/check quota), network/timeout/5xx may receive at most one manual retry
while the captured business identity is still valid. Other HTTP/redirect, malformed, refused, tool/function-bearing,
incomplete and oversized responses are rejected without retry or actions. There is no automatic redirect/replay;
each model POST has a one-shot body, including the OkHttp 4.12 `503 + Retry-After: 0` case.

Provider model must be nonblank. Present usage fields must be nonnegative integers; omitted usage remains unknown.
Retries keep the original input/timer snapshot, receive a new requestId and refer to the first requestId.
Editing a new draft disables the old retry; configuration/page/session/step changes invalidate old work.
Natural timer ticks do not invalidate a request. AI replies never advance steps or operate timers.

## Offline evidence, 2026-10-29

| Layer | Coverage | Result |
| --- | --- | --- |
| DirectModelAiClientTest | Request limits, validation, strict parsing, HTTP/timeout/cancel, usage warning and 503 replay prevention | 19 passed |
| DirectCookingIntegrationTest | Real ViewModel + AiTask + direct client, immutable retry snapshot, draft/config/page/step invalidation | 6 passed |
| DirectModelUiTest | Real CookingApp + shared Settings + direct client with terminal in-memory HTTP responses | 8 ultimately passed |
| Existing Settings UI case | Save/validate/clear without network, masked synthetic key | 1 passed |

The device run used ComponentActivity and the default IsolatedTestRunner on Medium_Phone (Android 16/API 36).
Recipes, voice and camera were explicit local substitutes; the HTTP interceptor never proceeds to the network.
Six selected UI cases passed initially; three timer cases passed after correcting the test button locator and
rerunning only those cases. Full unit suite: 190 passed / 12 online cases skipped; Lint: 0 errors / 10 warnings.
Local receipt and synthetic screenshots: `app/app/build/stage2-integration-20261029/` (Git-ignored).
No real model calls, key issuance, real audio validation, new production dependency or public interface change.
See the dated guide section for commands, failure history, evidence boundaries and Stage 5 handoff.
