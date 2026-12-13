# Account service, Android synchronization and cooking AI

Cooking photo questions use `cooking-session-v4-vision-v1` (and its bilingual suffix) on the existing
`askCooking` route. They carry the current JPEG and up to two earlier images from the same step.
Image requests have a separate 1 MiB limit; normal text requests and upstream responses retain
their 256 KiB limits. Install the updated requirements before deploying. See the
[photo protocol and verification guide](../contracts/ai/cooking-vision-v1.md), including `test_cooking_vision`
and the explicit real-provider `vision_smoke.py` check. Update the backend before the Android app.

Cookie recipe search uses `POST /v1/ai/interpretIngredients` with prompt version `ingredient-voice-v3`. The route also supports `ingredient-voice-v2` for ingredient-only clients.
Its input contains `transcript`, `language` (`zh-CN` or `en-US`) and `previousIngredients` in that language.
It returns `ingredients` objects with an English catalogue `name` and a `displayName` in the requested language.
Android displays the native recognition transcript immediately, before waiting for this endpoint.
Android applies explicit matching add commands, and asks for confirmation for other proposals.
The new endpoint needs a server update before the production app can use this flow.

Implemented locally on 2026-11-17 and deployed on 2026-11-18 to the existing Ubuntu server. The Android production URL is `https://bind.bestpresentapp.cn/group26-account/`. HTTPS health, unauthenticated sync rejection, request limits, service restart and a consistent SQLite backup/integrity check passed. All 13 backend tests also passed on the server. The owner configured Google SMTP credentials privately; health reports `mailConfigured: true`, a real registration-code request returned 200, and the owner confirmed inbox receipt. **Real app registration/login/reset and two-device cloud acceptance remain pending.** This service is independent of the historical AI gateway.

## Run and verify

Use Python 3.12+ (tested with 3.14). From `backend`:

```powershell
python -m venv build/venv
.\build\venv\Scripts\python.exe -m pip install -r requirements.txt
.\build\venv\Scripts\python.exe -m unittest -v test_service test_model_api
```

Tests use temporary SQLite files and an in-memory mailbox, never real email. Set the variables described in `.env.example` in the process environment; the application does not auto-load `.env` files. Start locally with:

```text
python -m uvicorn service:create_app --factory --host 127.0.0.1 --port 18027 --no-access-log
```

`GET /health` reports process health and whether SMTP fields are present. `mailConfigured: true` is not evidence that the credentials work or that a message arrived. Missing mail configuration returns `MAIL_UNAVAILABLE` when an eligible user requests a code; there is no production bypass code or password.

## Account AI

The AI routes accept Android `AiRequest` (schema version 1) with a Bearer account session and return `AiReply` with the original request identity.

Each current prompt version also accepts the `-bilingual` suffix. Cooking answers provide `messageZh`, preparation tasks provide `textZh`, and organized recipes provide Chinese instructions, start conditions and review notes alongside the English fields. Discovery accepts English, Simplified Chinese and mixed descriptions with exact source excerpts. The same account limits, source validation and deadlines apply. Deploy this compatible backend before distributing the bilingual app.

| Route | Prompt version and response |
| --- | --- |
| `POST /v1/ai/askCooking` | Legacy `alpha-direct-ask-v1` and `cooking-session-v2` remain answer-only; `cooking-session-v3` keeps its original step and timer actions. `cooking-session-v4` also supports pause/resume/cancel timer, jump to a numbered step, restart the recipe, and end the session. |
| `POST /v1/ai/prepareChecklist` | `prep-checklist-v2` adds source-backed advance ingredient preparation and portioning. Routine measuring and shopping suggestions are omitted, with up to six tasks returned in priority order. Every suggestion must pass action, ingredient ID and exact step-quote checks. `prep-checklist-v1` remains supported with its existing action types. |
| `POST /v1/ai/extractIngredients` | `recipe-discovery-v1`. The input is `{"description":"..."}`, up to 1,000 characters, with `context.inputRevision` captured by Android. The reply contains `ingredients` (name and exact quote), optional `timeLimit` (minutes, inclusive, quote), optional `cuisine` (name and quote), and `unapplied` (quotes for conditions the search could not apply). Optional fields are returned as `null` when absent. |
| `POST /v1/ai/prepareRecipe` | `recipe-steps-v2` adds optional step advice (`aiTip`, with `aiTipZh` in `-bilingual`). `recipe-steps-v1` is supported for existing clients. Send the original `title`, `rawText` (up to 20,000 UTF-16 units), numbered `paragraphs` and `ingredients`. The context identifies the original source and draft revision. Returns `steps` and `checks`. Every step has a uniquely locatable quote in source order. |

For `cooking-session-v4`, the model decides `proposedAction` before writing its user-facing message. A request to start a configured timer may use `durationSeconds: null`; an explicit duration uses seconds. The app still validates and executes the action.

The server chooses the prompt and Beijing `qwen3.8-flash` model. Text requests and all upstream responses have a 256 KiB limit; the versioned cooking photo request has a separate 1 MiB inbound limit. Account AI keeps a 25-second upstream cap for requests with a client timeout of up to 30 seconds. Only `prepareRecipe` accepts up to 60 seconds. Extended requests use an upstream cap of 45 seconds and reserve at least five seconds of the client timeout for the response path. The updated app gives step organization 60 seconds for both the HTTP call and reading its response. Deploy the updated backend before distributing that app. Upstream redirects and automatic retries are disabled. Android requests step organization and preparation suggestions when the user selects the respective action.

Step organization uses strict JSON Schema output generated from its response models, including required fields, evidence values, source paragraph IDs and bilingual fields. Source quotations and timing are still validated after generation. Contradictory optional timer annotations are cleared and reported for review, while instructions must still pass source validation. If a reply cannot be verified, Android retains the previous draft or offers editable original recipe steps without another model call; it labels that recovery explicitly. The provider's [structured output documentation](https://help.aliyun.com/en/model-studio/qwen-structured-output) describes the schema mode.

`AI_ENABLED=false` is the default. Configure `DASHSCOPE_BASE_URL` with the Beijing HTTPS base ending in `/compatible-mode/v1/`, and set `DASHSCOPE_API_KEY`, `AI_DAILY_LIMIT_PER_USER` and `AI_DAILY_LIMIT_GLOBAL` in the private server environment before enabling AI. Incomplete or invalid model settings yield `503 AI_DISABLED`. The two limits count reserved attempts across all four operations per Beijing calendar day. Reservations are committed before the upstream call, including attempts whose outcomes remain unknown after a timeout. Duplicate request IDs for the same account return `409 AI_DUPLICATE_REQUEST` across all four routes for 48 hours. `401 SESSION_INVALID` identifies an invalid app session, `429` reports an account, project or provider limit, and `504 AI_TIMEOUT` reports an upstream deadline. All four operations use the existing attempt table and counters.

Production also requires `AI_CUTOFF_AT` in the form `YYYY-MM-DDTHH:MM:SS+08:00`. For the group trial through December 31, use `AI_CUTOFF_AT=2026-12-31T23:59:00+08:00`. Missing or invalid cutoff configuration disables AI. From the cutoff onward, authenticated AI requests return `503 AI_DISABLED` without starting a provider call or consuming the daily limits. Calls already started can finish within the existing upstream deadline. Account and synchronization routes remain available. Changing the cutoff requires a service restart.

Review logs using the request ID, operation, outcome, elapsed time and reported token usage. Questions, replies, credentials and authorization headers are excluded from AI diagnostics. For a later rollout, deploy the backend with AI disabled, then enable it only after the project's limits and billing policy are agreed and the server credentials are configured. Set `AI_ENABLED=false` and restart the account service to pause model calls.

Preparation and step-organization validation failures also record a fixed reason and, where available, the validation stage and a schema field path. Provider-supplied unknown field names and content are excluded from these diagnostics.

### Offline Android smoke test

From `backend`, run the following with the same Python environment used for the backend tests. The server binds only to loopback, registers synthetic accounts through the normal API, and uses temporary SQLite and a simulated Model Studio HTTP transport.

```powershell
.\build\venv\Scripts\python.exe -B offline_ai_smoke.py
```

Build `:app:assembleDebug :app:assembleDebugAndroidTest` from `app`, install both APKs on an isolated API 36 emulator, and run the following from the repository root. Set `$device` to the isolated emulator's serial shown by `adb devices`. The loopback test parameter is used only by the device test. The app's production account URL remains HTTPS.

```powershell
$device = 'emulator-5582'
adb -s $device install -r app/app/build/outputs/apk/debug/app-debug.apk
adb -s $device install -r app/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s $device reverse tcp:18028 tcp:18028
adb -s $device shell am instrument -w -r -e class com.group26.aicooking.account.AccountAiLoopbackTest -e accountLoopbackPort 18028 com.group26.aicooking.test/com.group26.aicooking.IsolatedTestRunner
adb -s $device reverse --remove tcp:18028
```

Stop the smoke server after the test. Restart it before each rerun to reset the temporary database and its three-attempts-per-account limit. The suite uses two accounts with different saved preferences to cover typed discovery, simulated voice, preparation and cooking questions. With two separate accounts it also organizes Teriyaki Chicken Casserole and Rigatoni with fennel sausage sauce from the original catalogue. It checks the edited step passed to preparation and cooking, and presents the pasta duration range as a review hint. Live Model Studio and real-device audio have their own acceptance checks.

The 2026-11-19 local verification passed 33 backend tests, 134 Android JVM tests, both Debug APK builds and 25 targeted API 36 emulator tests. The emulator run included the two-account smoke test and regression checks for manual ingredient search, startup recommendations, account sync and cooking voice controls. The audio input in the smoke test was a fixed transcript.

The Phase 4 verification passed 35 backend tests, 137 Android JVM tests, both Debug APK builds and 13 targeted API 36 emulator cases. The two original catalogue recipes passed an additional end-to-end rerun on the final app build. The loopback tests used a simulated Model Studio HTTP transport.

### Phase 5 local live verification

To verify the bilingual contracts on Android with the local mock provider, add `--bilingual` to `phase5_ai_smoke.py preflight`. `--recipe-delay 40` also exercises a slow organized recipe response.

Install the Debug and test APKs on the isolated `Group26_Phase1` API 36 emulator as above. From `backend`, run `python -B phase5_ai_smoke.py preflight --adb <adb-path> --device <emulator-serial>` with the same Python dependencies as the backend. This uses mocked provider replies to check the four real UI paths. The runner owns its loopback listener and adb reverse rule.

Add `--recipe-only --recipe-delay 40` in preflight mode to check a slow step-organization reply through the Android flow. The sanitized report records the simulated delay and the reserved attempts.

Before live mode, the owner verifies the Beijing `qwen3.8-flash` free balance, expiry and effective free-quota-only switch in Model Studio. Run the same command with `live` in the owner's interactive terminal. Enter `FREE` after confirming the checks. The Base URL and API Key use hidden prompts and stay within the process. Live mode uses the production Model Studio transport and one synthetic account in temporary SQLite.

The runner allows one request each in this order: cooking question, preparation checklist, ingredient extraction and recipe step organization. Every Android test must pass before the next starts. The backend also enforces a four-attempt limit for the account and project. An error ends the run. The live report is saved to `backend/build/phase5-live/summary.json` with response metadata and the number of reserved attempts. Its directory marks the single live run. A timed-out or indeterminate attempt is counted. Check the bill and free-balance change in the owner console before final sign-off.

## Authentication contract

All application routes are under `/v1/`. JSON requests reject unknown outer fields. HTTPS is required outside loopback; secrets never belong in query strings. Errors use `{"detail":"ERROR_CODE"}` and never echo submitted passwords.

| Method / route | Request and result |
| --- | --- |
| POST `auth/code` | `{email,purpose}` where purpose is `register` or `reset_password`; returns `{challengeId,retryAfterSeconds}`. The same generic response is used for ineligible email addresses. |
| POST `auth/register` | `{email,password,challengeId,code}`; returns a session after successful verification. |
| POST `auth/login` | `{email,password}`; returns `{userId,email,token,expiresAt}`. |
| GET `auth/me` | Bearer token; returns `{userId,email,expiresAt}`. |
| POST `auth/password-reset` | Same fields as registration; replaces the password and revokes every session, then requires login. |
| POST `auth/logout` | Bearer token; idempotently revokes that session. |

Emails are normalized and case-insensitive. New and reset passwords accept 8–20 characters without composition rules, as requested by the owner. Login continues to accept existing credentials created under the earlier policy. Passwords are Argon2id hashes; opaque tokens are stored only as SHA-256 hashes on the server and expire after 30 days. Six-digit codes expire after 10 minutes, permit at most five attempts and are stored as an HMAC using the server secret. Resending invalidates previous codes of the same purpose. Delivery is limited to one request/minute and 10/hour per email, 60/hour per IP. Login has a 10-attempt IP/email budget per 15 minutes (reset on success) and a separate 100-attempt IP budget per 15 minutes. A failed mail attempt invalidates its code and creates no account.

The Android session is encrypted with an Android Keystore AES-GCM key. No password is retained. A previously authenticated, unexpired session permits offline use. Server revocation takes effect on the device's next successful connection; a device offline during password reset cannot learn of it immediately. Offline logout removes local access immediately and queues the token revocation for connectivity recovery. Account data and pending writes stay with their original owner.

## Synchronization contract

`POST sync/push` accepts `{operations:[{operationId,kind,recordId,payload,insertOnly}]}` and returns `{acknowledged:[{operationId,record:{kind,recordId,payload,version}}]}`. Owner identity comes exclusively from the bearer session. Batches contain at most 100 operations, a payload is at most 512 KiB, and request bodies are capped at 2 MiB. One SQLite transaction commits the whole batch.

| kind | recordId / payload |
| --- | --- |
| `preferences` | `settings`; serialized Android `UserPreferences`, including defaults. The whole preference record conflicts as one unit. |
| `favorite` | Recipe ID; `{recipeSnapshotJson,savedAtEpochMillis}` using the existing recipe snapshot codec. |
| `personal_recipe` | Independent `personal-…` ID; `{schemaVersion:1,recipeSnapshotJson,originalSnapshotJson,contentVersion,createdAt,updatedAt}`. Both JSON snapshots use the recipe snapshot codec; the original includes source metadata. |
| `shopping_entry` | Entry ID; serialized `ShoppingEntry` with its original amount, source recipe and timestamp. |
| `shopping_group` | Normalized ingredient key; `{purchased,addedAt}`. |
| `meal_plan_slot` | `YYYY-MM-DD:BREAKFAST`, `:LUNCH` or `:DINNER` for the local calendar date; `{recipeSnapshotJson}` containing the recipe and its ingredient amounts at scheduling time. One record per date and meal. |

`payload: null` is a durable deletion marker. **The last new operation received by the server wins per record**, independent of device clocks. Retrying the same operation ID and content does not create a new write; reusing its ID for different content fails with 409. An ACK returns the currently stored record, so retrying an old update cannot resurrect a later deletion. Tombstones and operation receipts are retained; deleting them would break offline retries and needs a future retention protocol.

`GET sync/pull?cursor=N` returns `{changes:[{kind,recordId,payload,version}],cursor,hasMore}`. Versions are server-generated, globally increasing but filtered by owner. Pull pages contain at most 100 records and approximately 1.8 MiB. Clients keep pulling until `hasMore` is false. ACK application/queue removal and pull application/cursor advancement each commit atomically. Pending local writes overlay remote records, including changes made while a request is in flight.

Personal recipes must differ from their original in ingredients/amounts, ordered instructions or timers/conditions. Renaming, generated IDs and whitespace alone do not count. Names are unique across one account after whitespace normalization and ASCII case folding; different accounts can use the same name. The original snapshot and creation timestamp are immutable. A new operation cannot restore a deleted personal ID; save a retained draft under a new ID instead. Conflicts return 409 with `detail`, `operationId` and `recordId`. The transaction rolls back; Android durably blocks only that personal record, keeps its edited snapshot visible, and sends unrelated operations. Renaming clears that record's blocked operations after a replacement is committed locally. Saving as new uses a separate ID and preserves the original conflicted record, which can be deleted explicitly after its edits have been recovered.

Clients that omit `syncVersion` use v1. Personal recipes are available from v2. Android replays from zero when upgrading a stored cursor to recover records hidden by the earlier protocol and commits the new cursor with the successfully applied page.

Meal plans require `syncVersion=3`. The server hides meal slots from v1 and v2 clients. On upgrade, Android replays from zero once and keeps the latest version of each record. Changes to different meal slots sync independently. The weekly grocery view is calculated locally from the saved recipe snapshots. Deploy the server with `meal_plan_slot` support before distributing the v3 Android app.

Android uses Room v5 for owner-scoped records, a durable outbox (including blocked conflicts), per-account cursors and a single legacy-import claim. Migrations from v1/v2/v3/v4 preserve the original tables and pending writes. On the user's explicit import action, old data is assigned to that one account only after an initial sync; existing cloud values and deletion markers win through `insertOnly`. Original tables remain an import backup and are not used for normal account reads. WorkManager retries transport/server failures under a network constraint, and the foreground refreshes every 30 seconds. Invalid records remain queued with a visible error instead of being discarded.

Background workers check for pending writes or token revocations before making HTTP requests. Concurrent foreground/background callers reuse a completed pass for the same session when no further writes need delivery; a write arriving during a pull still triggers another pass. Independent foreground refreshes, including the 30-second timer and manual refresh, continue to fetch other-device changes. Push/pull endpoints validate the session themselves, so each pass no longer makes an additional `auth/me` request. An appendable background work chain is retained to preserve wake-ups when a save races with a finishing worker; [WorkManager's KEEP policy ignores new work while existing work is unfinished](https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/manage-work#conflict-resolution-policy).

Cooking sessions, review/preparation drafts, timers, conversation messages and temporary model credentials are not synchronized. Personal recipe drafts survive Activity recreation in the account's ViewModel store, but are not restored after process death. Committed recipes and blocked conflicts persist in Room. Account-specific ViewModel stores are cleared through the combined Sign out / switch account action. The confirmation dialog warns about active drafts and queued changes. This release does not implement a user-visible version history.

## Gmail configuration

Use `smtp.gmail.com`, port `587` with STARTTLS (port `465` also uses verified implicit TLS). `SMTP_USER` is the sending mailbox, `SMTP_FROM` its authorized sender address, and `SMTP_PASSWORD` its app password. A test recipient is separate from the sending mailbox.

Google requires 2-Step Verification for app passwords, and work/school accounts may not expose that option. Confirm the sending account's capability first; never use the ordinary mailbox password or put an app password in the repository/chat. If the account disallows this, an administrator-authorized mail configuration is required before deployment. See [Google's app password instructions](https://support.google.com/mail/answer/185833). The service currently implements authenticated SMTP, not Google OAuth mailbox authorization.

On the deployed server, the owner has configured the requested sending mailbox and app password. To configure or replace the app password later, run in the user's own SSH terminal:

```bash
sudo /opt/group26-account/venv/bin/python /opt/group26-account/current/deploy/configure_mail.py
```

The helper accepts the app password through hidden interactive input, atomically updates the root-only environment file and restarts only the account service. It preserves the code secret and other settings. It does not send a test email; delivery must still be verified separately. The server's Gmail STARTTLS connection and certificate validation passed before credentials were configured.

## Deploy on the existing Ubuntu host

1. Connect with the authorized SSH identity. Inspect the live Caddy configuration, available port 18027, Python version, disk space and existing services. Save a rollback copy of the Caddy configuration. Preserve `/group26-ai/`, the host's root and existing `/health` behavior.
2. Create a dedicated `group26-account` system user. Copy this directory to `/opt/group26-account/releases/<release>/`, install `requirements.txt` in `/opt/group26-account/venv`, and point `/opt/group26-account/current` to that release. Keep the database outside releases.
3. Copy `.env.example` to `/etc/group26-account.env` with root ownership and mode `0600`. Set a generated, persistent `ACCOUNT_CODE_SECRET` and the SMTP credentials **on the server**. Use `ACCOUNT_DB=/var/lib/group26-account/accounts.sqlite3`. The systemd unit creates a private writable state directory.
4. Install `deploy/group26-account.service` under `/etc/systemd/system/`, run `systemd-analyze verify`, then `systemctl daemon-reload` and `systemctl enable --now group26-account`. Check loopback `/health` and `journalctl -u group26-account`; do not log bearer headers, request bodies or codes.
5. Merge `deploy/Caddy-existing-domain.snippet` into the existing domain block. Exclude `/group26-account/*` from any existing global small-request body matcher; the existing site's 8 KiB limit would otherwise reject normal synchronization batches. Validate the complete configuration with `caddy validate --config /etc/caddy/Caddyfile` before reloading Caddy. Uvicorn binds only loopback and trusts forwarded client addresses only from loopback; do not expose port 18027 publicly.
6. Check public `/group26-account/health`, unauthenticated sync rejection (401), and the prior root/health/AI routes. Send one registration code to the agreed test mailbox, enter the received code in the app, then verify login, reset, two-device convergence, offline changes, restart persistence, logout and account switching. Local synthetic tests do not replace these acceptance checks.

Before updates, take a consistent backup using Python's `sqlite3.Connection.backup()` while retaining restrictive file permissions. Test restoration to a separate path. Roll back a failed first deployment by stopping this unit and reverting only the newly inserted Caddy route; retain the database for diagnosis. This working tree uses server schema 2 (the deployed password-policy release uses schema 1). Schema 2 adds `records.name_key` and a partial unique index; the old release's positional records INSERT is incompatible with it. Do not point that old code at a migrated database. A rollback requires stopping writes and restoring the matching pre-upgrade database backup, with explicit accounting for post-upgrade data. Do not wipe the database or Android app data to resolve a deployment failure.

This is a single-process service with SQLite transactions, suitable for the current project. Multi-instance hosting, automatic history compaction, Google sign-in, account deletion and broader operational monitoring require separate work.

## Initial deployment evidence — 2026-11-18

The deployed backend is from `16ee28c` plus the SMTP input helper and Caddy snippet correction in this working tree, release directory `/opt/group26-account/releases/16ee28c-20261118/`. Its transfer archive SHA-256 is `5519b53cfb6372d7e68a63d6d81a2741a289a8a8659428ba680a95ba26caab0a`. Python is 3.14.4; the separate unit is active and enabled, listening only on `127.0.0.1:18027`. Environment and database permissions are `0600`, owned by root and the dedicated service user respectively.

The full original Caddy configuration, candidate, SQLite backup and verification hashes are stored privately under `/var/backups/group26-account/20261118-initial/`. The existing root response (401), `/health` (200) and `/group26-ai/health` (200) had identical status/body hashes before and after the proxy reload. A 12 KiB unauthenticated sync request reached backend authentication (401); a body above 2 MiB returned 413. External HTTPS health was checked from the development computer. The service was restarted and health recovered; the entire host was not rebooted. The initial database backup had no registered users, so this does not establish recovery of real user records or replace later live acceptance.

The subsequent owner-requested 8–20 password policy is deployed under `/opt/group26-account/releases/password8-20-20261118/`. All 14 backend tests passed on the server. Public registration/reset reject lengths 7 and 21 at validation; lengths 8 and 20 pass validation and still require a valid issued code. A backup was taken under `/var/backups/group26-account/20261118-password8-20/`; the existing account ID/password records were verified unchanged across deployment. SMTP configuration was preserved. The Android form also removes the introductory sign-in explanation and code-sent notice while retaining resend countdowns, errors and reset confirmation.
