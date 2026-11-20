import asyncio
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from fastapi.responses import JSONResponse
from fastapi.testclient import TestClient
import httpx

from model_api import AI_REQUEST_LIMIT, RECIPE_STEPS_PATH
from phase5_ai_smoke import (EMAIL, PASSWORD, RECIPE_ONLY_ROUTES, ROUTES, OrderedCalls, main, model_settings,
                             preparation_outcome, seed_account)
from service import AI_STATUS_PATH, Settings, create_app
from test_model_api import RECIPE_DRAFT, organized_step, provider_completion, recipe_steps


class PreparationOutcomeTest(unittest.TestCase):
    def test_keeps_only_a_single_known_instrumentation_result(self):
        prefix = "INSTRUMENTATION_RESULT: phase5PreparationOutcome="
        for outcome in ("suggestions_verified", "empty_suggestions", "app_failure"):
            with self.subTest(outcome=outcome):
                self.assertEqual(outcome, preparation_outcome(f"unrelated output\n{prefix}{outcome}\n"))
        self.assertEqual("unavailable", preparation_outcome(f"{prefix}unexpected_output\n"))
        self.assertEqual("unavailable", preparation_outcome(f"{prefix}app_failure\n{prefix}suggestions_verified\n"))


class SingleRecipeLiveRunTest(unittest.TestCase):
    def test_single_live_run_has_its_own_marker_and_one_attempt(self):
        arguments = ["phase5_ai_smoke.py", "live", "--recipe-only", "--adb", "adb", "--device", "emulator-5562"]
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            (root / "build" / "phase5-live").mkdir(parents=True)
            with (
                patch("phase5_ai_smoke.__file__", str(root / "phase5_ai_smoke.py")),
                patch("sys.argv", arguments),
                patch("phase5_ai_smoke.verify_device"),
                patch("sys.stdin.isatty", return_value=True),
                patch("sys.stderr.isatty", return_value=True),
                patch("builtins.print"),
                patch("builtins.input", return_value="FREE"),
                patch("phase5_ai_smoke.getpass", side_effect=[
                    "https://dashscope.aliyuncs.com/compatible-mode/v1", "synthetic-key",
                ]) as prompts,
                patch("phase5_ai_smoke.run") as run,
            ):
                main()
                with self.assertRaisesRegex(SystemExit, "A live run is already recorded"):
                    main()
                run.assert_called_once()
                self.assertEqual(2, prompts.call_count)
                _, settings, report_path, routes = run.call_args.args
                self.assertEqual((1, 1), (settings.user_limit, settings.project_limit))
                self.assertEqual(RECIPE_ONLY_ROUTES, routes)
                self.assertEqual(root / "build" / "phase5-live-recipe" / "summary.json", report_path)


class RecipeStepsDiagnosticsTest(unittest.TestCase):
    def test_rejected_steps_report_only_a_fixed_reason(self):
        truncated = provider_completion(RECIPE_DRAFT)
        truncated["choices"][0].update(finish_reason="length", message={"content": "{"})
        invalid_source = organized_step("Slice the onion.", "p0001", "Missing quote")
        cases = (
            ("output_truncated", httpx.Response(200, json=truncated)),
            ("invalid_format", httpx.Response(200, content=b"{broken")),
            ("invalid_format", httpx.Response(200, json=provider_completion({"steps": [], "checks": []}))),
            ("invalid_source", httpx.Response(200, json=provider_completion({"steps": [invalid_source], "checks": []}))),
            ("response_too_large", httpx.Response(200, content=b"x" * (AI_REQUEST_LIMIT + 1))),
        )
        for index, (reason, upstream) in enumerate(cases):
            with self.subTest(case=index, reason=reason), tempfile.TemporaryDirectory() as directory:
                mailbox = {}
                settings = Settings(Path(directory) / "accounts.sqlite3", "fixture-secret-" * 4,
                                    model=model_settings(live=False, attempt_limit=1))
                app = create_app(settings, lambda email, code, _: mailbox.update({email: code}),
                                 model_transport=httpx.MockTransport(lambda _: upstream))
                seed_account(app, mailbox)
                gate = OrderedCalls(app, RECIPE_ONLY_ROUTES)
                with TestClient(gate) as client:
                    login = client.post("/v1/auth/login", json={"email": EMAIL, "password": PASSWORD})
                    headers = {"Authorization": f"Bearer {login.json()['token']}"}
                    gate.arm(RECIPE_STEPS_PATH)
                    response = client.post(RECIPE_STEPS_PATH, headers=headers, json=recipe_steps())
                    self.assertEqual(502, response.status_code)
                    self.assertEqual({"detail": "AI_INVALID_RESPONSE"}, response.json())
                    self.assertTrue(gate.stopped)
                    self.assertEqual(409, client.post(RECIPE_STEPS_PATH, headers=headers, json=recipe_steps()).status_code)
                record, = gate.records
                self.assertEqual(reason, record["invalidResponseReason"])
                self.assertEqual({"operation", "status", "detail", "elapsedMs", "invalidResponseReason"}, set(record))


class OrderedCallsTest(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.forwarded = []
        self.status = 200
        self.started = asyncio.Event()
        self.release = asyncio.Event()
        self.release.set()

        async def app(scope, receive, send):
            self.forwarded.append(scope["path"])
            self.started.set()
            await self.release.wait()
            await JSONResponse({"requestId": "fixture-id", "content": {"secret": "excluded"}},
                               status_code=self.status)(scope, receive, send)

        self.gate = OrderedCalls(app)
        self.client = await self.enterAsyncContext(httpx.AsyncClient(
            transport=httpx.ASGITransport(app=self.gate), base_url="http://127.0.0.1"))

    async def test_four_ordered_calls_use_each_slot_once_and_report_metadata(self):
        for path in ROUTES:
            self.gate.arm(path)
            self.assertEqual(200, (await self.client.post(path)).status_code)
        self.assertEqual(list(ROUTES), self.forwarded)
        self.assertEqual(4, len(self.gate.records))
        self.assertNotIn("content", self.gate.records[0])
        self.assertEqual("fixture-id", self.gate.records[0]["requestId"])
        with self.assertRaises(RuntimeError):
            self.gate.arm(ROUTES[0])
        self.assertEqual(409, (await self.client.post(ROUTES[0])).status_code)
        self.assertEqual(4, len(self.forwarded))

    async def test_unexpected_operation_stops_the_run(self):
        self.gate.arm(ROUTES[0])
        self.assertEqual(409, (await self.client.post(ROUTES[1])).status_code)
        self.assertEqual(409, (await self.client.post(ROUTES[0])).status_code)
        self.assertEqual([], self.forwarded)

    async def test_status_read_keeps_the_model_call_armed(self):
        self.gate.arm(ROUTES[0])
        self.assertEqual(200, (await self.client.get(AI_STATUS_PATH)).status_code)
        self.assertEqual([], self.gate.records)
        self.assertEqual(200, (await self.client.post(ROUTES[0])).status_code)
        self.assertEqual([AI_STATUS_PATH, ROUTES[0]], self.forwarded)

    async def test_recipe_only_gate_forwards_only_one_recipe_request(self):
        gate = OrderedCalls(self.gate.app, RECIPE_ONLY_ROUTES)
        with self.assertRaises(RuntimeError):
            gate.arm(ROUTES[0])
        gate.arm(RECIPE_STEPS_PATH)
        async with httpx.AsyncClient(transport=httpx.ASGITransport(app=gate), base_url="http://127.0.0.1") as client:
            self.assertEqual(200, (await client.post(RECIPE_STEPS_PATH)).status_code)
            self.assertEqual(409, (await client.post(RECIPE_STEPS_PATH)).status_code)
        self.assertEqual([RECIPE_STEPS_PATH], self.forwarded)

    async def test_concurrent_duplicate_is_rejected_before_forwarding(self):
        self.release.clear()
        self.gate.arm(ROUTES[0])
        first = asyncio.create_task(self.client.post(ROUTES[0]))
        try:
            await asyncio.wait_for(self.started.wait(), 2)
            self.assertEqual(409, (await self.client.post(ROUTES[0])).status_code)
        finally:
            self.release.set()
        self.assertEqual(200, (await first).status_code)
        self.assertEqual([ROUTES[0]], self.forwarded)
        with self.assertRaises(RuntimeError):
            self.gate.arm(ROUTES[1])

    async def test_failure_blocks_remaining_operations(self):
        self.status = 504
        self.gate.arm(ROUTES[0])
        self.assertEqual(504, (await self.client.post(ROUTES[0])).status_code)
        self.assertEqual(409, (await self.client.post(ROUTES[1])).status_code)
        with self.assertRaises(RuntimeError):
            self.gate.arm(ROUTES[1])
        self.assertEqual([ROUTES[0]], self.forwarded)
