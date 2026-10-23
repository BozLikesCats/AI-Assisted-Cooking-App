"""Local-only round tools and loopback server. Never prints either credential."""

import argparse
import asyncio
import json
import secrets
import subprocess
import threading
import time
import xml.etree.ElementTree as ET
from pathlib import Path

import httpx
import uvicorn

from app import create_app, read_setting
from rounds import BudgetDenied, Ledger, STATES

HERE = Path(__file__).resolve().parent
DEFAULT_LEDGER = HERE / ".local/calls.sqlite3"


def deny_provider(request):
    raise RuntimeError("Deployment is closed; provider network is forbidden")


async def offline_response(request):
    item = json.loads(json.loads(request.content)["messages"][1]["content"])
    question = item["question"]
    if question.startswith("[offline:slow]"):
        await asyncio.sleep(8)
    if question.startswith("[offline:503]"):
        return httpx.Response(503, text="Explicit offline failure")
    state = item["timerStatus"]
    semantics = {
        "WAITING": "The timer has not started. Confirm the test condition in the app to start it.",
        "ACTIVE": f"At submission the remaining snapshot was {item['timerRemainingSeconds']} seconds. Use the app for the current countdown.",
        "CANCELLED": "The timer was cancelled, not paused. Confirm again to restart the complete configured duration.",
        "FINISHED": "The reminder ended. Check the food yourself and confirm when ready. No step has been advanced; this does not guarantee doneness or safety.",
    }
    message = "Offline verification - no real model was called. 离线验证，未调用真实模型。\n" + semantics[state]
    if question.startswith("[offline:long]"):
        message += ("\nOffline layout check: keep control of the timer and steps using the existing buttons. " * 35)
        message += "\nEND OF OFFLINE LONG ANSWER"
    return httpx.Response(200, json={"model": "offline-mock-no-model", "choices": [{
        "finish_reason": "stop", "message": {"content": json.dumps({"message": message, "proposedAction": None})}}]})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ledger", type=Path, default=DEFAULT_LEDGER)
    commands = parser.add_subparsers(dest="command", required=True)
    prepare = commands.add_parser("prepare", help="Save an inactive proposal, not authorization")
    prepare.add_argument("round")
    prepare.add_argument("--states", nargs="+", choices=STATES, default=list(STATES))
    prepare.add_argument("--max-calls", type=int, default=4)
    authorize = commands.add_parser("authorize", help="Only after explicit new human authorization")
    authorize.add_argument("round")
    authorize.add_argument("--authorization-file", type=Path, required=True)
    authorize.add_argument("--quota-check-file", type=Path, required=True,
                           help="Record verification time, expiry, remaining quota and free-only switch; no secrets")
    for name in ("status", "stop", "export"):
        command = commands.add_parser(name)
        command.add_argument("round")
        if name == "stop":
            command.add_argument("--reason", required=True)
        if name == "export":
            command.add_argument("--output", type=Path, required=True)
    serve = commands.add_parser("serve")
    mode = serve.add_mutually_exclusive_group(required=True)
    mode.add_argument("--closed", action="store_true", help="Deployment health/auth checks only; no provider credentials or calls")
    mode.add_argument("--offline", action="store_true")
    mode.add_argument("--round")
    serve.add_argument("--output", type=Path, default=HERE / "build/offline-app")
    serve.add_argument("--port", type=int, default=8000)
    serve.add_argument("--adb", type=Path)
    serve.add_argument("--device", default="emulator-5554")
    serve.add_argument("--fill-access-code", action="store_true", help="Type generated code into the already focused masked Settings field")
    serve.add_argument("--exercise-app", action="store_true", help="OFFLINE ONLY: run the production-client instrumentation check")
    serve.add_argument("--url", help="Public HTTPS base URL used by the app test")
    args = parser.parse_args()
    ledger = Ledger(args.ledger)
    if any(part.lower() == "build" for part in args.ledger.resolve().parts):
        parser.error("Keep the live ledger outside build directories")
    if args.command == "prepare":
        ledger.prepare(args.round, args.states, args.max_calls)
    elif args.command == "authorize":
        ledger.authorize(args.round, args.authorization_file.read_text(encoding="utf-8-sig"),
                         args.quota_check_file.read_text(encoding="utf-8-sig"))
    elif args.command == "stop":
        ledger.stop(args.round, args.reason)
    elif args.command == "export":
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps({"round": ledger.status(args.round), "attempts": ledger.export(args.round)},
                                         ensure_ascii=False, indent=2), encoding="utf-8")
    elif args.command == "serve":
        if args.exercise_app and (not args.offline or not args.adb or not args.url):
            parser.error("Automated app exercise requires offline mode, adb and an HTTPS URL")
        if args.exercise_app and not args.device.startswith("emulator-"):
            parser.error("The automated production-client check is emulator-only")
        if args.fill_access_code and not args.adb:
            parser.error("Specify adb to fill the already focused masked field")
        if args.round:
            ledger.startup(args.round)
            if ledger.status(args.round)["status"] != "ACTIVE":
                raise BudgetDenied("Round is not authorized and active")
        token = secrets.token_hex(24)
        args.output.mkdir(parents=True, exist_ok=True)
        service = create_app(api_key=read_setting("DASHSCOPE_API_KEY") if args.round else "no-provider-key",
            base_url=read_setting("DASHSCOPE_BASE_URL") if args.round else "https://dashscope.aliyuncs.com/compatible-mode/v1",
            access_token=token, transport=(None if args.round else
                httpx.MockTransport(offline_response if args.offline else deny_provider)),
            offline_evidence=args.output / "requests" if args.offline else None,
            ledger=ledger if args.round else None, round_id=args.round)
        server = uvicorn.Server(uvicorn.Config(service, host="127.0.0.1", port=args.port,
                                access_log=False, proxy_headers=False, log_level="warning", workers=1))
        thread = threading.Thread(target=server.run, daemon=True)
        thread.start()
        for _ in range(100):
            if server.started or not thread.is_alive():
                break
            time.sleep(0.1)
        if not server.started:
            raise RuntimeError("Loopback server failed to start")
        print("OFFLINE: MockTransport only; no real model calls." if args.offline else
              "CLOSED: deployment health/auth checks only; provider network is blocked." if args.closed else
              "Controlled live gateway ready; no call occurs until an authorized App request.", flush=True)
        try:
            if args.fill_access_code:
                ui = subprocess.run([str(args.adb), "-s", args.device, "exec-out", "uiautomator", "dump", "/dev/tty"],
                                    capture_output=True, timeout=20)
                text = ui.stdout.decode("utf-8", errors="replace")
                try:
                    tree = ET.fromstring(text[text.index("<hierarchy"):text.index("</hierarchy>") + len("</hierarchy>")])
                except (ValueError, ET.ParseError):
                    raise RuntimeError("Cannot verify the focused masked Settings field") from None
                if not any(node.get("focused") == "true" and node.get("password") == "true"
                           and node.get("package") == "com.group26.aicooking" for node in tree.iter("node")):
                    raise RuntimeError("Focus the App's masked Access code field before starting")
                # Suppress subprocess diagnostics so the generated secret cannot be echoed on failure.
                result = subprocess.run([str(args.adb), "-s", args.device, "shell", "input", "text", token], capture_output=True)
                if result.returncode:
                    raise RuntimeError("Access code input failed; check the local masked field")
                print("Access code entered locally. Save Settings; the code is never printed.", flush=True)
            if args.exercise_app:
                subprocess.run([str(args.adb), "-s", args.device, "shell", "input", "keyevent", "KEYCODE_WAKEUP"],
                               check=True, capture_output=True)
                subprocess.run([str(args.adb), "-s", args.device, "shell", "wm", "dismiss-keyguard"],
                               check=True, capture_output=True)
                result = subprocess.run([str(args.adb), "-s", args.device, "shell", "am", "instrument", "-r", "-w",
                    "-e", "class", "com.group26.aicooking.ProductionGatewayUiTest", "-e", "productionCheck", "offline",
                    "-e", "gatewayUrl", args.url, "-e", "gatewayCode", token,
                    "com.group26.aicooking.test/com.group26.aicooking.ProductionCheckRunner"], capture_output=True, text=True,
                    encoding="utf-8", errors="replace", timeout=600)
                safe_output = (result.stdout + result.stderr).replace(token, "[REDACTED]")
                (args.output / "instrumentation.txt").write_text(safe_output, encoding="utf-8")
                if result.returncode or "OK (1 test)" not in safe_output or "FAILURES!!!" in safe_output:
                    raise RuntimeError("Offline app check failed; inspect the sanitized instrumentation log")
                print("Production-client / offline-gateway app check passed; real model calls: 0.")
            else:
                while thread.is_alive():
                    thread.join(1)
        finally:
            server.should_exit = True
            thread.join(30)
        return
    print(json.dumps(ledger.status(args.round), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    try:
        main()
    except (BudgetDenied, ValueError, OSError, RuntimeError, subprocess.TimeoutExpired) as error:
        # TimeoutExpired includes the subprocess command (and could contain the ephemeral token).
        raise SystemExit("Local command stopped: " + ("App check timed out" if isinstance(error, subprocess.TimeoutExpired) else str(error))) from None
