# Historical Alpha askCooking gateway

The Android app now uses the [direct model client contract](../contracts/ai/alpha-direct-v1/README.md).
This gateway is retained for deployment history and budget ledger tools.
Its retired automated tests were removed in the 2026-11-05 test-suite cleanup. The retired Android gateway client and its instrumentation commands
have been removed; the instructions below describe the earlier service workflow.

The gateway implements only `POST /v1/ai/askCooking` for the existing Android
`schemaVersion=1`, `promptVersion=alpha-ask-v1` contract. Cao Xiang owns the
gateway and AI integration; Zhang Bo retains timer/business ownership.

This is a loopback development gateway with a persistent, explicitly authorized
round budget. New live calls are disabled by default. See the tracked
[historical deployment guide](deploy/README.md) and `control.py` for SQLite controls
and the separate authorization gate. Old local runbooks/evidence are not current
Android acceptance records and are not required to configure the direct client.
The original single-attempt smoke runner remains spent and unchanged.

## Install the historical service

Use Python 3.12 or newer. From this directory:

```powershell
python -m venv build/venv
.\build\venv\Scripts\python.exe -m pip install -r requirements.txt
```

No gateway regression suite is shipped with the current app. If this historical
service is reactivated, restore and review its tests from Git history before deployment.

Historical local verification command (not runnable in this checkout; restore and
review the retired test modules first):

```powershell
.\build\venv\Scripts\python.exe -m unittest -v test_gateway test_rounds
```

## Configuration and authorized live probe

Keep `DASHSCOPE_API_KEY` in the process environment or the current Windows user's
environment. Only that named variable is read, with no credential printing.
Provider keys must never be placed in the Android app, Git, screenshots, or chat.

The console's actual Beijing **Base URL** must be supplied. Workspace keys can
use `https://<workspace>.cn-beijing.maas.aliyuncs.com/compatible-mode/v1`.
The provider destination is restricted to Beijing Alibaba Model Studio hosts.

Historical first-round command (already consumed; do not rerun or reset its marker):

```powershell
.\build\venv\Scripts\python.exe smoke_once.py --base-url '<actual Beijing Base URL>'
```

`smoke_once.py` starts a temporary loopback HTTP server, sends one synthetic
WAITING request through the same gateway route, saves evidence under
`build/first-live/`, and shuts the server down. It generates a separate gateway
access token in memory. The fixed input is a contract fixture, not a live recipe
or an Android session. No provider error body, credential, or authorization header
is written to the evidence files.

The historical first-round approved scope on 2026-10-23 was **one request**, `qwen3.8-flash`, Beijing,
non-thinking, JSON object output, at most 1024 output tokens, **zero additional
paid budget**, and stop on any failure. The user-provided console evidence shows
1,000,000 remaining tokens, expiry 2026-11-25, and free-quota-only mode enabled.
The code does not control Alibaba billing; confirm actual deductions in the
console. No fallback to another model, region, or paid mode is implemented.

The durable `build/first-live-attempt.json` file is exclusively created and synced
**before** dispatch. Success, errors, cancellation, and uncertain network failures
all consume the attempt. Subsequent requests, including after a server restart,
return 429. **Do not delete this marker or use a new path to obtain another call.**
A later test round needs a separately approved allowance and deliberate update.

`python app.py` now exits with instructions instead of enabling a live server.
Use `control.py` for new rounds. The live ledger is `gateway/.local/calls.sqlite3`,
outside build cleanup and ignored by Git. Never remove it to recover allowance.
The launcher creates an independent access code in memory, binds only to loopback,
and disables access logs, proxy headers, reload and multiple workers. There is
no public administration route or reset command.

## Contract and operational limits

- The existing [Alpha prompt](../contracts/ai/alpha-v1/askCooking.prompt.md) is
  reused verbatim. Input recipe/history/question remain data within one user
  message. No context/identity control fields are delegated to the model.
- All four timer snapshots retain full duration vs. captured remaining time;
  missing WAITING duration stays null. AI cannot start/cancel timers or advance
  cooking. Only `message` plus `proposedAction:null` is accepted from the model.
- The gateway echoes request identity and context, records the actual returned
  model and available usage, and rejects non-stop, refused, invalid, or truncated
  output. JSON object mode alone is not a substitute for schema checks.
- Request/decoded response caps are 262144 bytes, upload deadline is 5 seconds,
  and upstream deadline is at most 25 seconds and respects `X-Timeout-Ms` and
  `timeoutMs`. No redirects, SDK retries, or automatic repair calls are made.
- The gateway returns 401 for missing gateway access, 401/403 for upstream
  access denial, 429 for upstream quota/rate denial or a consumed local attempt,
  504 for upstream timeout, and 502 for provider connection/service/output errors.
  Safe generic error bodies preserve the existing Android error handling.
- Caller disconnects do not prove upstream work stopped; any reserved request
  may have consumed tokens. The one-attempt marker remains consumed.

Official references checked on 2026-10-23:
[API keys and regions](https://help.aliyun.com/zh/model-studio/get-api-key),
[JSON output](https://help.aliyun.com/zh/model-studio/qwen-structured-output),
[HTTP request parameters](https://help.aliyun.com/zh/model-studio/qwen-api-via-openai-chat-completions),
[free-quota-only mode](https://help.aliyun.com/zh/model-studio/new-free-quota).
