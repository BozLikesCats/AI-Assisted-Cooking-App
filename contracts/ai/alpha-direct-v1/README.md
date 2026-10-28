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
