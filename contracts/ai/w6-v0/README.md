# W6 AI draft contract — schemaVersion 1

Historical source: P06 pp.5,13,30,37 and Cao Xiang's Week 06 plan. This records the proposed client/gateway handoff as of 2026-10-21, when the gateway, budget and review were **not available/confirmed** and no paid request had been run. The current AI connection is described in the [direct API guide](../../../docs/technical-decisions.md#model-configuration-and-request-boundaries).

`POST {own-HTTPS-base}/v1/ai/{operation}`. Only `extractIngredients`, `prepareRecipe`, `askCooking` are live-client operations in W6. Bearer gateway access is optional per agreed deployment and exists in process memory only. Never distribute a provider key to the app. Redirects and automatic retries are disabled.

Request: `schemaVersion`, unique `requestId`, optional `retryOfRequestId`, `operation`, `promptVersion=w6-text-v1`, `timeoutMs`, exact `context`, `input`. Response: echo schema/request/operation/prompt/context, nonempty `model`, `finishReason=stop`, and a JSON object `content`. Unknown fields, wrong types, incomplete generation, refusal, stale context or missing required fields are rejected. Do not strip fences, repair truncated JSON or apply a partial result. Gateway errors must use stable codes; the client displays its own safe HTTP error message and never echoes a raw server error body.

The gateway forwards the following input as data, keeps system instructions separate, selects Beijing `qwen3-vl-plus`, non-thinking, JSON Object mode, includes **JSON** in the prompt, and does not proactively set provider `max_tokens`. Deployment/model permission and actual model identity remain gateway-owner validation items. Proposed prompts are in this directory.

## Limits and identities

- `extractIngredients`: description 1–1000 UTF-16 units, 30s; `askCooking`: question 1–1000, source <=20000, <=6 history messages, 30s; `prepareRecipe`: complete source 1–20000, 60s. Oversize input is rejected, never silently truncated.
- `X-Timeout-Ms` carries the remaining client allowance. The app uses a monotonic deadline; gateway must enforce its own upstream deadline and neither side automatically retries.
- Success and error bodies are limited to **262144 decoded bytes**, before Retrofit/JSON buffering. Unknown length, chunked and decompressed bodies use counted reads. The gateway must also enforce its upstream and outbound caps, returning failure rather than truncating success.
- App cancellation/timeout does not establish upstream cancellation or zero cost. Each logical submit permits the initial attempt plus **one** explicit retry with the failed immutable snapshot, a fresh request ID and `retryOfRequestId`. Changed input/source/draft/context invalidates retry. Failures never refill the editor.
- Context uses prototype `previewId`, `stepId`, `contextGeneration`, input/draft revisions and source key/version. These are not formal persisted session IDs. Page lifetime is additionally checked locally.

## Content shapes

- Extraction: `{ "ingredients": [{ "name": "tomato", "quote": "tomato", "canonicalName": null }] }`. Vocabulary/alias versions are null until supplied. Canonical values remain null. Candidates are editable; normalization/merge/dedup/validation precedes a single commit. No partial import; max 12 merged names, each 1–40 characters.
- Preparation: `{ "steps": [PreparedStep], "checks": ["review item"] }`. Each step has `instruction`, `quote:{paragraphId,text}`, `instructionEvidence` (`EXPLICIT|ESTIMATED|UNKNOWN`), optional `minSeconds/maxSeconds`, `durationEvidence`, optional `startCondition`, `conditionEvidence`. A duration is a positive ordered pair or both null. Only a single explicit duration plus explicit condition prefills a reminder. Range/estimate/unknown remain unset. App generates preparation and stable step IDs; same-source reorganization is a new preparation.
- Q&A: `{ "message": "English answer", "proposedAction": null }`. Optional action uses an allowlisted type, exact step ID and `requiresConfirmation:true`. W6 never executes model actions. Repeating a step is local; explaining calls AI. Actual timers remain the existing static demo.

Full source is preserved exactly. Reference text changes only CRLF/CR to LF. Each line, including blank lines, gets p0001 etc. Quotes must match exactly **once within the specified line**. Local offsets are reference-text UTF-16 `[start,end)` and cannot transfer to a new source version. Quote matching does not prove semantic completeness: real outputs still need manual checks for omission, order, quantities, time and conditions.

## Isolation, lifecycle and records

Normal routes explicitly receive HTTPS AI and real device factories; unavailable services fail honestly. Samples explicitly receive fixed AI and fixed visual scenarios. `IsolatedTestRunner` installs fixed AI/voice/camera before Activity launch and fails closed after cleanup; it neither requests system permissions nor records, speaks or captures. `THEMEALDB_LIVE_TESTS` controls only the opt-in recipe tests.

Navigation/disposal, background, rotation, editing, step/timer changes, replacement/end and replay invalidate relevant work. Returning never restarts a request, microphone, TTS or camera. Same preview/step IDs after replay require a new context generation. Permission loss of focus alone does not invalidate a page, but continuation requires the same request and a resumed page. All network/device/permission callbacks recheck identity immediately before publishing.

The app stores no credential/input logs. Attempt IDs, outcome, model/version and elapsed time may be recorded without inputs; actual paid evidence must separately include registered inputs/expected/actual differences and reconciled usage. Before paid use confirm a request list, budget cap/stop condition, revocable access, model permission and named usage reviewer. Missing conditions, limit/access errors, threshold reached or unreconcilable usage stop new requests. Retry and canceled/timeout attempts still count for reconciliation.

Real source handoff: `RecipeSourceInput.fromMeal()` consumes one existing DTO + source URL/version; `RecipeViewModel.registerSource()` registers the immutable snapshot in Browse. The development Settings importer invokes this same entry and performs no fetch. Unknown total time is null. Normal open/cancel/confirm use a frozen complete target, never look up a replacement in sample data. This is no remote list, repository, Room or timer implementation.

Team review: Zhang Bo — gateway/schema/source/shared nullable time/tag and alias definitions; Hu Zhuoxu — UI/recovery/labels; all three — tag sample review. All are pending, not signed by Codex.

References: [CameraX 1.5.3](https://developer.android.com/jetpack/androidx/releases/camera#1.5.3), [frame analysis](https://developer.android.com/media/camera/camerax/analyze), [SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer), [TTS](https://developer.android.com/reference/android/speech/tts/TextToSpeech), [JSON mode](https://help.aliyun.com/zh/model-studio/qwen-structured-output).
