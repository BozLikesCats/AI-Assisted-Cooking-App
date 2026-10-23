"""One explicitly authorized live call through a short-lived loopback HTTP gateway.

No retries. The durable first-live-attempt.json marker must not be deleted to rerun.
Synthetic cooking data; this is not a phone UI or real recipe acceptance test.
"""

import argparse
import hashlib
import json
import secrets
import socket
import threading
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

import httpx
import uvicorn

from app import MODEL, ROOT, create_app, read_setting


def run_http_probe(app, request, token):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
        server = uvicorn.Server(uvicorn.Config(app, log_level="critical", access_log=False))
        thread = threading.Thread(target=server.run, kwargs={"sockets": [sock]}, daemon=True)
        thread.start()
        try:
            deadline = time.monotonic() + 10
            while not server.started:
                if not thread.is_alive() or time.monotonic() > deadline:
                    raise RuntimeError("Local gateway startup failed; no model request sent")
                time.sleep(0.02)
            with httpx.Client(timeout=30, follow_redirects=False, trust_env=False) as client:
                return client.post(f"http://127.0.0.1:{port}/v1/ai/askCooking", json=request,
                                   headers={"Authorization": "Bearer " + token, "X-Timeout-Ms": "30000"})
        finally:
            server.should_exit = True
            thread.join(timeout=30)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-url", required=True, help="Beijing Model Studio Base URL, never an API key")
    args = parser.parse_args()
    attempt = ROOT / "gateway/build/first-live-attempt.json"
    if attempt.exists():
        raise SystemExit("The authorized attempt is already reserved. No call was made; do not retry.")
    directory = ROOT / "gateway/build/first-live"
    directory.mkdir(parents=True, exist_ok=True)
    token = secrets.token_urlsafe(32)
    app = create_app(api_key=read_setting("DASHSCOPE_API_KEY"), base_url=args.base_url,
                     access_token=token, attempt_file=attempt)
    cases = json.loads((ROOT / "contracts/ai/alpha-v1/askCooking.timer-cases.json").read_text())
    request = cases["cases"][0]["request"]
    request["requestId"] = str(uuid.uuid4())
    request["input"]["question"] = "Explain the current step and submitted timer state in two brief sentences."
    (directory / "request.json").write_text(json.dumps(request, indent=2), encoding="utf-8")
    record = {"evidence": "Real model call through loopback HTTP gateway; synthetic WAITING input; no Android device",
              "startedUtc": datetime.now(timezone.utc).isoformat(), "requestId": request["requestId"],
              "approvedMaxAttempts": 1, "extraPaidBudgetCny": 0, "modelRequested": MODEL,
              "region": "cn-beijing", "timerStatus": "WAITING", "promptVersion": "alpha-ask-v1",
              "billingVerified": False, "providerQuotaStop": "Enabled in user-provided console screenshot",
              "sourceSha256": {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest() for p in
                               [Path(__file__), ROOT / "gateway/app.py", ROOT / "contracts/ai/alpha-v1/askCooking.prompt.md"]}}
    start = time.monotonic()
    try:
        response = run_http_probe(app, request, token)
        record["httpStatus"] = response.status_code
        result = response.json()
        (directory / "response.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
        if response.status_code == 200:
            for field in ("schemaVersion", "requestId", "operation", "promptVersion", "context"):
                if result[field] != request[field]:
                    raise ValueError("Gateway echo mismatch")
            record.update(outcome="passed", modelReturned=result["model"], usage=result.get("usage"),
                          finishReason=result["finishReason"])
        else:
            record["outcome"] = "failed_stopped"
    except (httpx.HTTPError, RuntimeError, ValueError, KeyError):
        # Exception text can contain transport details; keep the evidence record credential-free.
        record["outcome"] = "failed_stopped"
    finally:
        record["elapsedMs"] = round((time.monotonic() - start) * 1000)
        record["attemptReserved"] = attempt.exists()
        (directory / "result.json").write_text(json.dumps(record, ensure_ascii=False, indent=2), encoding="utf-8")
        print(json.dumps(record, ensure_ascii=True))
    return 0 if record["outcome"] == "passed" else 1


if __name__ == "__main__":
    raise SystemExit(main())
