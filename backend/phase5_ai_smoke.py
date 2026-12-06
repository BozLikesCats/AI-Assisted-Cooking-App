"""Run the four Phase 5 Android checks against a local, capped account service."""
import argparse
import asyncio
from contextlib import closing
from functools import partial
from getpass import GetPassWarning, getpass
import json
import logging
from pathlib import Path
import re
import secrets
import sqlite3
import subprocess
import sys
import tempfile
from threading import Lock, Thread
import time
import warnings

from fastapi.responses import JSONResponse
from fastapi.testclient import TestClient
import httpx
import uvicorn

from model_api import (AI_PATH, DISCOVERY_PATH, MODEL, PREPARATION_PATH, RECIPE_STEPS_PATH,
                       InvalidResponseReason, ModelSettings)
from offline_ai_smoke import discovery_fixture_schema, organized_fixture
from service import AI_STATUS_PATH, Settings, create_app
from test_model_api import organized_step, provider_completion

ROUTES = (AI_PATH, PREPARATION_PATH, DISCOVERY_PATH, RECIPE_STEPS_PATH)
RECIPE_ONLY_ROUTES = (RECIPE_STEPS_PATH,)
EMAIL = "phase5@example.com"
PASSWORD = "phase five fixture"
QUESTION = "What oven temperature and pan size does this step specify?"
DESCRIPTION = "I have garlic and onions. Find an Italian dish I can make within 60 minutes."
RUNNER = "com.group26.aicooking.test/com.group26.aicooking.IsolatedTestRunner"
TEST = "com.group26.aicooking.account.Phase5AiSmokeTest"
ENDPOINT = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"
SYNTHETIC_KEY = "phase-five-preflight"


class OrderedCalls:
    """A test-only gate. Claim a slot before the request reaches the account routes."""
    def __init__(self, app, routes=ROUTES):
        self.app = app
        self.routes = routes
        self.lock = Lock()
        self.records = []
        self.armed = False
        self.stopped = False

    def arm(self, path):
        with self.lock:
            position = len(self.records)
            if (self.stopped or self.armed or position >= len(self.routes) or path != self.routes[position]
                    or (self.records and self.records[-1]["status"] != 200)):
                raise RuntimeError("The test call cannot be armed")
            self.armed = True

    async def __call__(self, scope, receive, send):
        path = scope.get("path", "").rstrip("/")
        if (scope["type"] != "http" or not path.startswith("/v1/ai/")
                or (path == AI_STATUS_PATH and scope["method"] == "GET")):
            return await self.app(scope, receive, send)
        with self.lock:
            position = len(self.records)
            allowed = (self.armed and not self.stopped and position < len(self.routes)
                       and path == self.routes[position] and scope["method"] == "POST")
            if allowed:
                self.armed = False
                record = {"operation": path.rsplit("/", 1)[-1], "status": None}
                self.records.append(record)
            else:
                self.stopped = True
        if not allowed:
            return await JSONResponse({"detail": "AI_SMOKE_STOPPED"}, status_code=409)(scope, receive, send)

        body = bytearray()
        started = time.monotonic()

        async def capture(message):
            if message["type"] == "http.response.start":
                record["status"] = message["status"]
                if record["status"] != 200:
                    self.stopped = True
            elif message["type"] == "http.response.body":
                body.extend(message.get("body", b""))
                if not message.get("more_body", False):
                    record.update(response_metadata(body))
                    reason = scope.get("state", {}).get("ai_invalid_response_reason")
                    if (path == RECIPE_STEPS_PATH and record.get("detail") == "AI_INVALID_RESPONSE"
                            and isinstance(reason, InvalidResponseReason)):
                        record["invalidResponseReason"] = reason.value
                    record["elapsedMs"] = int((time.monotonic() - started) * 1000)
            await send(message)

        try:
            await self.app(scope, receive, capture)
        except BaseException:
            self.stopped = True
            raise


def response_metadata(body):
    try:
        reply = json.loads(body)
    except (ValueError, UnicodeError):
        return {}
    if not isinstance(reply, dict):
        return {}
    safe = {
        name: value for name in ("requestId", "model", "detail")
        if isinstance(value := reply.get(name), str) and re.fullmatch(r"[A-Za-z0-9._-]{1,128}", value)
    }
    if isinstance(usage := reply.get("usage"), dict):
        safe["usage"] = {name: usage[name] for name in ("inputTokens", "outputTokens")
                         if type(usage.get(name)) is int and usage[name] >= 0}
    return safe


def preparation_outcome(instrumentation_output):
    outcomes = re.findall(
        r"(?m)^INSTRUMENTATION_RESULT: phase5PreparationOutcome=(suggestions_verified|empty_suggestions|app_failure)[ \t]*$",
        instrumentation_output,
    )
    return outcomes[0] if len(outcomes) == 1 else "unavailable"


async def preflight_provider(request, *, recipe_delay=0, bilingual=False):
    if (request.method != "POST" or str(request.url) != ENDPOINT
            or request.headers.get("Authorization") != f"Bearer {SYNTHETIC_KEY}"):
        return httpx.Response(400)
    body = json.loads(request.content)
    if body["model"] != MODEL or body["stream"]:
        return httpx.Response(400)
    payload = json.loads(body["messages"][1]["content"])
    if payload.get("question") == QUESTION and "350° F" in payload.get("currentInstruction", ""):
        answer = {"message": "Preheat the oven to 350°F and use a 9×13-inch baking pan.", "proposedAction": None}
        if '"memoryQuotes"' in body["messages"][0]["content"]:
            answer["memoryQuotes"] = []
        if bilingual:
            answer["messageZh"] = "将烤箱预热至 350°F，使用 9×13 英寸的烤盘。"
        return httpx.Response(200, json=provider_completion(answer))
    if payload.get("title") == "Teriyaki Chicken Casserole" and "steps" in payload:
        step = payload["steps"][0]
        task = {
            "group": "EQUIPMENT", "action": "READY_TOOL", "text": "Set out the baking pan",
            "ingredientIds": [], "sources": [{"stepId": step["id"], "quote": "baking pan"}],
        }
        if bilingual:
            task["textZh"] = "先准备好烤盘"
        return httpx.Response(200, json=provider_completion({"tasks": [task]}))
    if payload == {"description": DESCRIPTION}:
        quote = "I have garlic and onions"
        draft = {
            "ingredients": [{"name": name, "quote": quote} for name in ("garlic", "onions")],
            "timeLimit": {"minutes": 60, "inclusive": True, "quote": "within 60 minutes"},
            "cuisine": {"name": "Italian", "quote": "Italian"}, "unapplied": [],
        }
        return httpx.Response(200, json=provider_completion(
            discovery_fixture_schema(draft, body["messages"][0]["content"])))
    if payload.get("title") == "Key Lime Pie" and "paragraphs" in payload:
        if recipe_delay:
            await asyncio.sleep(recipe_delay)
        samples = (
            ("Mix with the melted butter and press", "Mix 300 g of biscuit crumbs and 150 g of melted butter. Press into the tin.",
             "混合 300 克饼干碎和 150 克融化黄油，再压入挞模。"),
            ("Add the condensed milk and whisk for 3 minutes", "Add the condensed milk and whisk for 3 minutes.",
             "加入炼乳，搅打 3 分钟。"),
            ("add the zest and juice and whisk again for 3 minutes", "Add the lime zest and juice and whisk for 3 more minutes.",
             "加入青柠皮屑和汁，再搅打 3 分钟。"),
            ("chill for at least 3 hours", "Chill for at least 3 hours.", "冷藏至少 3 小时。"),
        )
        steps = []
        for quote, instruction, instruction_zh in samples:
            line = next((line for line in payload["paragraphs"] if quote in line["text"]), None)
            if line is None:
                return httpx.Response(400)
            step = organized_step(instruction, line["id"], quote)
            if bilingual:
                step.update(instructionZh=instruction_zh, startConditionZh=None)
            steps.append(step)
        steps[0]["aiTip"] = "Use the flat base of a cup to press the crumbs evenly."
        if bilingual:
            steps[0]["aiTipZh"] = "用平底杯把饼干碎均匀压实。"
        return httpx.Response(200, json=provider_completion({"steps": steps, "checks": [], **({"checksZh": []} if bilingual else {})}))
    if payload.get("title") == "Rigatoni with fennel sausage sauce" and "paragraphs" in payload:
        if recipe_delay:
            await asyncio.sleep(recipe_delay)
        reply = organized_fixture(payload)
        if not bilingual or reply.status_code != 200:
            return reply
        envelope = reply.json()
        message = envelope["choices"][0]["message"]
        draft = json.loads(message["content"])
        for step in draft["steps"]:
            step["instructionZh"] = "按引文所示的步骤烹调。"
            step["startConditionZh"] = "达到引文中的开始条件后" if step.get("startCondition") else None
        draft["checksZh"] = ["请对照原文核对。" for _ in draft["checks"]]
        message["content"] = json.dumps(draft)
        return httpx.Response(200, json=envelope)
    return httpx.Response(400)


def seed_account(app, mailbox):
    with TestClient(app) as client:
        challenge = client.post("/v1/auth/code", json={"email": EMAIL, "purpose": "register"})
        challenge.raise_for_status()
        result = client.post("/v1/auth/register", json={
            "email": EMAIL, "password": PASSWORD, "challengeId": challenge.json()["challengeId"],
            "code": mailbox.pop(EMAIL),
        })
        result.raise_for_status()


def adb(args, *command, timeout=15):
    return subprocess.run([args.adb, "-s", args.device, *command], check=True, timeout=timeout,
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT, encoding="utf-8", errors="replace").stdout


def verify_device(args):
    if not re.fullmatch(r"emulator-\d+", args.device):
        raise RuntimeError("Select the isolated test emulator")
    names = adb(args, "emu", "avd", "name").splitlines()
    if not names or names[0].strip() != "Group26_Phase1" or adb(
            args, "shell", "getprop", "sys.boot_completed").strip() != "1":
        raise RuntimeError("The isolated test emulator is not ready")
    if any(f"tcp:{args.port} " in line for line in adb(args, "reverse", "--list").splitlines()):
        raise RuntimeError("The test emulator already has a reverse rule for this port")


def model_settings(live, *, attempt_limit=len(ROUTES)):
    if not live:
        return ModelSettings(ENDPOINT, SYNTHETIC_KEY, attempt_limit, attempt_limit)
    if not sys.stdin.isatty() or not sys.stderr.isatty():
        raise RuntimeError("Live mode requires the owner's interactive terminal for hidden input")
    print(f"Confirm active Beijing {MODEL} free quota, validity and effective free-quota-only protection.")
    if input("Type FREE to confirm these checks and the zero-spend limit: ").strip() != "FREE":
        raise RuntimeError("Free quota not confirmed")
    with warnings.catch_warnings():
        warnings.simplefilter("error", GetPassWarning)
        base = getpass("Beijing Base URL (hidden): ").strip()
        key = getpass("Beijing API Key (hidden): ").strip()
    settings = ModelSettings.environment({
        "AI_ENABLED": "true", "DASHSCOPE_BASE_URL": base, "DASHSCOPE_API_KEY": key,
        "AI_DAILY_LIMIT_PER_USER": str(attempt_limit), "AI_DAILY_LIMIT_GLOBAL": str(attempt_limit),
    }, require_cutoff=False)
    if settings is None:
        raise RuntimeError("Invalid Beijing endpoint or credential configuration")
    return settings


def run(args, settings, report_file, routes):
    report = {"mode": args.mode, "scope": "recipe_only" if routes == RECIPE_ONLY_ROUTES else "full",
              "requested_model": MODEL, "reserved_attempts": 0, "calls": [], "passed": []}
    bilingual = getattr(args, "bilingual", False)
    if bilingual:
        report["bilingual"] = True
    if args.recipe_delay:
        report["recipe_delay_seconds"] = args.recipe_delay
    with tempfile.TemporaryDirectory(prefix="group26-phase5-") as directory:
        database = Path(directory) / "accounts.sqlite3"
        mailbox = {}
        transport = httpx.MockTransport(partial(preflight_provider, recipe_delay=args.recipe_delay, bilingual=bilingual)) if args.mode == "preflight" else None
        app = create_app(Settings(database, secrets.token_urlsafe(40), model=settings),
                         lambda email, code, _: mailbox.update({email: code}), model_transport=transport)
        seed_account(app, mailbox)
        gate = OrderedCalls(app, routes)
        report["calls"] = gate.records
        server = uvicorn.Server(uvicorn.Config(gate, host="127.0.0.1", port=args.port,
                                               access_log=False, timeout_keep_alive=60, lifespan="on"))
        thread = Thread(target=server.run, daemon=True)
        reversed_port = False
        try:
            thread.start()
            for _ in range(100):
                if server.started or not thread.is_alive():
                    break
                time.sleep(0.1)
            if not server.started:
                raise RuntimeError("Local account service did not start")
            with httpx.Client(trust_env=False, timeout=3) as local:
                health = local.get(f"http://127.0.0.1:{args.port}/health")
                if health.status_code != 200 or health.json().get("status") != "ok":
                    raise RuntimeError("Local account health check failed")
            adb(args, "reverse", f"tcp:{args.port}", f"tcp:{args.port}")
            reversed_port = True
            for path in routes:
                operation = path.rsplit("/", 1)[-1]
                gate.arm(path)
                print(f"Starting {operation}", flush=True)
                result = adb(args, "shell", "am", "instrument", "-w", "-r", "-e", "class",
                             f"{TEST}#{operation}", "-e", "phase5Port", str(args.port),
                             *(("-e", "phase5Bilingual", "true") if bilingual else ()), RUNNER, timeout=130)
                test_passed = re.search(r"(?m)^OK \(1 test\)\s*$", result) is not None
                if path == PREPARATION_PATH:
                    outcome = preparation_outcome(result)
                    report["preparation_outcome"] = outcome
                    print(f"Preparation Android result: {outcome}", flush=True)
                    test_passed = test_passed and outcome == "suggestions_verified"
                if (gate.stopped or len(gate.records) != len(report["passed"]) + 1
                        or gate.records[-1]["status"] != 200 or "requestId" not in gate.records[-1]
                        or not test_passed):
                    if args.mode == "preflight":
                        print(result)
                    raise RuntimeError(f"{operation} did not pass; stopping")
                report["passed"].append(operation)
                print(f"Passed {operation}", flush=True)
        finally:
            gate.stopped = True
            server.should_exit = True
            if thread.ident is not None:
                thread.join(8)
            with closing(sqlite3.connect(database)) as db:
                report["reserved_attempts"] = db.execute("SELECT COUNT(*) FROM ai_attempts").fetchone()[0]
            report_file.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
            print(f"Sanitized report: {report_file}", flush=True)
            if reversed_port:
                adb(args, "reverse", "--remove", f"tcp:{args.port}")
    if len(report["passed"]) != len(routes) or report["reserved_attempts"] != len(routes):
        raise RuntimeError(f"Expected {len(routes)} verified calls and the same number of reserved attempts")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("preflight", "live"))
    parser.add_argument("--adb", required=True)
    parser.add_argument("--device", required=True)
    parser.add_argument("--port", type=int, default=18028)
    parser.add_argument("--recipe-only", action="store_true", help="Verify recipe steps with one reserved attempt")
    parser.add_argument("--recipe-delay", type=int, default=0, metavar="SECONDS", help="Delay the simulated recipe reply in preflight")
    parser.add_argument("--bilingual", action="store_true", help="Use the bilingual account AI prompts")
    args = parser.parse_args()
    if not 0 <= args.recipe_delay <= 60 or (args.recipe_delay and args.mode != "preflight"):
        parser.error("--recipe-delay accepts 0 to 60 seconds in preflight mode only")
    logging.getLogger("httpx").setLevel(logging.WARNING)
    routes = RECIPE_ONLY_ROUTES if args.recipe_only else ROUTES
    live = args.mode == "live"
    build = Path(__file__).resolve().parent / "build"
    live_directory = build / ("phase5-live-recipe" if args.recipe_only else "phase5-live")
    existing_run = f"A live run is already recorded at {live_directory}"
    try:
        if live and live_directory.exists():
            raise RuntimeError(existing_run)
        verify_device(args)
        build.mkdir(exist_ok=True)
        settings = model_settings(live, attempt_limit=len(routes))
        if live:
            directory = live_directory
            try:
                directory.mkdir()
            except FileExistsError:
                raise RuntimeError(existing_run) from None
        else:
            directory = Path(tempfile.mkdtemp(prefix="phase5-preflight-", dir=build))
        run(args, settings, directory / "summary.json", routes)
    except (RuntimeError, subprocess.SubprocessError) as error:
        # Keep the live console free of app output, request text and provider bodies.
        raise SystemExit(str(error)) from None


if __name__ == "__main__":
    main()
