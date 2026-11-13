# Persistent-server deployment

Deployed on 2026-10-24 to `ubuntu@49.233.83.5:22`, Ubuntu 26.04 LTS, Python
3.14.4 and Caddy 2.11.7. Public health at
`https://bind.bestpresentapp.cn/group26-ai/health` returned 200 in
`closed-no-model` mode. The existing BestPresent service's `/health` and root
responses were unchanged after deployment. The deployed source was
`main@2f8cd74` plus the then-uncommitted closed-mode changes; deployment-time
archive hashes remain historical evidence, rather than a claim that later
documentation edits were installed on the server.

The deployment statements here are historical records, not a fresh check of the
server or current Android acceptance. Maintenance and rollback commands are below.
The current Android app uses the [direct model contract](../../contracts/ai/alpha-direct-v1/README.md)
and the [current AI configuration](../../docs/technical-decisions.md#model-configuration-and-request-boundaries).

## Initial release: online, with live calls closed

Keep the existing Python/FastAPI/httpx application, request contract and SQLite
ledger. The initial service uses `control.py serve --closed`. Its `/health`
returns `mode=closed-no-model`, `ledgerReady=false`. This means the process is
reachable, **not** that real AI is enabled. There is no synthetic answer in this
mode: authenticated cooking requests are denied before upstream dispatch, and a
MockTransport additionally blocks all provider networking. No provider key or
new authorization is needed for this deployment stage.

Checks completed on 2026-10-24: all 26 gateway unit tests passed on Windows and
the Ubuntu server. The
closed launcher was started as a real process twice; both runs returned the
expected health mode and rejected unauthenticated requests with 401. The
historical ledger and first-attempt marker hashes stayed unchanged; the old
round remains COMPLETE, used 4/4. The server unit and proxy configuration were
validated, public TLS and unauthenticated denial passed, and the server service
restart preserved the ledger. The service is enabled for boot, but the entire
host was not rebooted. These checks do not prove formal Android acceptance
against the new URL or physical-device voice behavior.

Do not put the call ledger on an ephemeral filesystem. Run a single service
instance and one Uvicorn worker, bound to `127.0.0.1:18026`, behind a trusted HTTPS
reverse proxy. Keep access logging and proxy retries disabled. Expose only GET
`/health` and POST `/v1/ai/askCooking`; there is no public administration API.

## Server layout (Linux with systemd)

| Path | Purpose |
| --- | --- |
| `/opt/group26-gateway/releases/<release>/` | Immutable application and prompt files |
| `/opt/group26-gateway/current` | Link to selected release |
| `/opt/group26-gateway/venv/` | Python 3.12+ virtual environment; install pinned `gateway/requirements.txt` |
| `/var/lib/group26-gateway/calls.sqlite3` | Persistent ledger, outside release/build cleanup |
| `/var/lib/group26-gateway/diagnostics/` | Local runtime output; not served over HTTP |

`group26-gateway.service` is a **closed-mode** unit template for a dedicated
`group26-gateway` system user. Its `StateDirectory` is private and survives
application restarts and release changes. Install it only after checking the
actual server's OS, Python version, service manager, available disk, ports and
existing services. It does not install packages, buy resources or change the
firewall automatically. Review the unit with `systemd-analyze verify` on the
actual host before enabling it.

Use the server's existing HTTPS proxy when available. `Caddyfile` is a site
template for hosts using Caddy: set `GATEWAY_DOMAIN` to the actual public domain
in the Caddy service environment, validate it with `caddy validate`, and merge it
with existing sites. Do not replace another application's proxy configuration.
Domain DNS must reach the server and certificate issuance must succeed. Keep
Android certificate validation enabled. Quick Tunnel remains a temporary
development option and does not count as stable deployment.

For the supplied, already occupied domain, use the existing Caddy service and
inspect its complete active configuration before changing it. The separate
`Caddy-existing-domain.snippet` contains the deployed path-only insertion. It must not replace
the existing site block, `/health`, backend routing, certificates or unrelated
services. Both templates and the service unit use upstream port 18026; check
availability again when deploying to another host.
The App base URL is `https://bind.bestpresentapp.cn/group26-ai/`.
The Android client preserves the base path and appends `v1/ai/askCooking`.
Before a proxy reload, validate the whole updated configuration and retain a
rollback copy; after it, compare both the old health endpoint and the new one.

## Ledger migration and release integrity

1. Stop the old live gateway and confirm there is no request in flight. Record
   its ledger integrity and attempt counts. The consumed round
   `formal-app-four-states-20261023` must stay `COMPLETE`, used 4/4.
2. Use SQLite's backup API to make a consistent copy of the **existing** ledger.
   Transfer it over SSH outside the source archive. Confirm its SHA-256 after
   transfer, run `PRAGMA quick_check`, and compare round/request identities,
   status and counts on the server. If a target ledger already exists, inspect
   both before migration; never overwrite or merge them blindly.
3. Install the ledger as the dedicated service user's private file in the
   persistent state directory. Do not initialize a fresh live ledger as a way
   to regain allowance. Keep the original Windows ledger and historical first
   attempt marker unchanged. Neither is included in the source archive.
4. Transfer only the explicitly packaged source/prompt files and compare the
   archive hash and per-file manifest. Do not upload `.env`, `.local`, provider
   credentials, Android local properties, or unrelated build/evidence files.
5. Preserve the consumed first-attempt marker separately in
   `/var/lib/group26-gateway/first-live-attempt.json`. Each release's
   `gateway/build/first-live-attempt.json` must link to this persistent marker.
   The deployed old smoke runner was checked to refuse replay before a request.

## Zero-model deployment checks

- The retired gateway tests were removed in the 2026-11-05 cleanup. Before a new
  service deployment, restore and review them from Git history. Historical results
  and Android tests do not validate a changed server release.
- Start the closed service; GET localhost `/health`, then the public HTTPS
  `/health`. Check the certificate, status and `closed-no-model` mode.
- Send an unauthenticated request to the cooking route and require 401. Do not
  test an authenticated live request or reuse an old access code.
- Restart the closed service. Verify public health again and compare the
  persistent ledger, ensuring the consumed 4/4 round did not change.
- Record the actual host OS, release/hash, domain, TLS result, service status,
  response status, restart result and zero real-model calls. Verify the formal
  Android client separately; do not claim an unexecuted App check passed.

## Enabling a later live round is a separate step

Deployment does not grant new model calls. Keep the initial unit closed until
there is explicit authorization with model/region, scope, maximum calls,
free-quota validity/protection, zero extra paid budget and stop conditions.
`control.py` retains the existing prepare/authorize/status/stop tools and all
existing protections; no public reset, automatic retry or fallback is added.

The current ledger remains specifically scoped to four states, the fixed
English question, a 120-second test timer and one accepted recipe/step snapshot.
A stable URL does not make this a general cooking chat service. Broader use
needs an agreed scope and corresponding budget controls before implementation.

For an authorized live cutover, decide the server-local secret input and private
access-code delivery method using the actual server access. Do not place either
secret in this unit, source archive, shell history, logs, screenshots or chat.
App Settings currently keeps the HTTPS address and independent access code in
process memory; restarting the App process requires re-entry. Source inspection
and closed health checks do not prove new real-model or physical-device voice
acceptance.

Official references checked on 2026-10-24:
[systemd service](https://www.freedesktop.org/software/systemd/man/latest/systemd.service.html),
[Caddy reverse proxy](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy),
[Caddy automatic HTTPS](https://caddyserver.com/docs/automatic-https),
[Render filesystem restrictions](https://render.com/docs/free).
