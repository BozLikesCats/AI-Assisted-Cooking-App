"""Persistent-budget tests: temporary ledgers, fake keys and MockTransport only."""

import asyncio
import copy
import json
import sqlite3
import tempfile
import threading
import unittest
import sys
from concurrent.futures import ThreadPoolExecutor, CancelledError
from pathlib import Path
from unittest.mock import Mock, patch, sentinel

import httpx
from fastapi.testclient import TestClient

from app import CookingRequest, ROOT, create_app
from rounds import BudgetDenied, Ledger, QUESTION, STATES
from test_gateway import SAMPLE, TOKEN, HEADERS, completion
from control import deny_provider, main as control_main


def request(state="WAITING", request_id="one"):
    wire = copy.deepcopy(SAMPLE)
    wire["requestId"] = request_id
    wire["input"].update(question=QUESTION, timerSeconds=120, timerStatus=state,
        timerRemainingSeconds={"WAITING": None, "ACTIVE": 119, "CANCELLED": 90, "FINISHED": 0}[state],
        startCondition="Software timer test; edited duration, not recipe advice.")
    return wire


class RoundTests(unittest.TestCase):
    def setUp(self):
        target = ROOT / "gateway/build/tests"
        target.mkdir(parents=True, exist_ok=True)
        self.directory = tempfile.TemporaryDirectory(dir=target)
        self.addCleanup(self.directory.cleanup)
        self.path = Path(self.directory.name) / "calls.sqlite3"
        self.ledger = Ledger(self.path)
        self.ledger.prepare("offline-test")
        self.calls = []

    def authorize(self):
        self.ledger.authorize("offline-test", "Offline unittest authorization; no real calls", "Fake quota check for MockTransport")

    def app(self, handler=None, ledger=None):
        def respond(req):
            self.calls.append(req)
            return httpx.Response(200, json=completion())
        return create_app(api_key="offline-provider-key", base_url="https://dashscope.aliyuncs.com/compatible-mode/v1",
            access_token=TOKEN, ledger=ledger or self.ledger, round_id="offline-test",
            transport=httpx.MockTransport(handler or respond))

    def test_default_denial_and_prevalidation_do_not_spend(self):
        with TestClient(self.app()) as client:
            self.assertEqual(200, client.get("/health").status_code)
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request()).status_code)
            self.assertEqual(401, client.post("/v1/ai/askCooking", json=request()).status_code)
            bad = request(); bad["input"]["timerStatus"] = "PAUSED"
            self.assertEqual(422, client.post("/v1/ai/askCooking", headers=HEADERS, json=bad).status_code)
        self.assertEqual(0, self.ledger.status("offline-test")["used"])
        self.assertEqual([], self.calls)
        self.authorize()
        with TestClient(self.app()) as client:
            bad = request(); bad["input"]["question"] = "Out of scope"
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=bad).status_code)
        self.assertEqual([], self.calls)

    def test_four_states_survive_restarts_and_no_duplicates(self):
        self.authorize()
        for state in STATES:
            with TestClient(self.app(ledger=Ledger(self.path))) as client:
                wire = request(state, state)
                self.assertEqual(200, client.post("/v1/ai/askCooking", headers=HEADERS, json=wire).status_code)
                self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=wire).status_code)
                wire["requestId"] += "-different"
                self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=wire).status_code)
        status = self.ledger.status("offline-test")
        self.assertEqual(4, status["used"])
        self.assertEqual("COMPLETE", status["status"])
        self.assertEqual(4, len(self.calls))
        for attempt in self.ledger.export("offline-test"):
            self.assertEqual("SUCCEEDED", attempt["outcome"])
            self.assertIsNotNone(attempt["elapsed_ms"])
            self.assertEqual("stop", attempt["finish_reason"])
            self.assertIn("inputTokens", attempt["usage_json"])
            self.assertEqual(120, json.loads(attempt["request_json"])["input"]["timerSeconds"])
        with self.assertRaises(BudgetDenied): self.ledger.authorize("offline-test", "again", "again")
        with self.assertRaises(BudgetDenied): self.ledger.prepare("offline-test")

    def test_scope_and_global_request_identity(self):
        self.authorize()
        with TestClient(self.app()) as client:
            self.assertEqual(200, client.post("/v1/ai/askCooking", headers=HEADERS, json=request()).status_code)
            changed = request("ACTIVE", "two"); changed["context"]["previewId"] = "changed"
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=changed).status_code)
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request("ACTIVE")).status_code)
        self.assertEqual(1, len(self.calls))
        self.ledger.stop("offline-test", "Offline operator stop")
        self.ledger.prepare("new")
        self.ledger.authorize("new", "Separate fake authorization", "Fake quota")
        with self.assertRaises(BudgetDenied): self.ledger.reserve("new", CookingRequest.model_validate(request()))

    def test_transactions_allow_only_one_outstanding_across_connections(self):
        self.authorize()
        def reserve(state):
            try:
                Ledger(self.path).reserve("offline-test", CookingRequest.model_validate(request(state, state)))
                return True
            except BudgetDenied:
                return False
        with ThreadPoolExecutor(max_workers=4) as pool:
            results = list(pool.map(reserve, STATES))
        self.assertEqual(1, sum(results))
        self.assertEqual(1, self.ledger.status("offline-test")["used"])

    def test_concurrent_http_requests_send_only_one_provider_call(self):
        self.authorize()
        entered, release = threading.Event(), threading.Event()
        async def delayed(req):
            self.calls.append(req); entered.set()
            while not release.is_set(): await asyncio.sleep(0.01)
            return httpx.Response(200, json=completion())
        with TestClient(self.app(handler=delayed)) as client, ThreadPoolExecutor(max_workers=2) as pool:
            first = pool.submit(client.post, "/v1/ai/askCooking", headers=HEADERS, json=request())
            self.assertTrue(entered.wait(5))
            try:
                self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request("ACTIVE", "two")).status_code)
                self.assertEqual(1, len(self.calls))
            finally:
                release.set()
            self.assertEqual(200, first.result(timeout=5).status_code)

    def test_cancelled_upstream_stops_and_keeps_the_reserved_call(self):
        self.authorize()
        async def cancel(req):
            self.calls.append(req)
            raise asyncio.CancelledError()
        with TestClient(self.app(handler=cancel)) as client:
            with self.assertRaises(CancelledError):
                client.post("/v1/ai/askCooking", headers=HEADERS, json=request())
        self.assertEqual(1, len(self.calls))
        self.assertEqual("STOPPED", self.ledger.status("offline-test")["status"])
        self.assertEqual("CANCELLED_OR_DISCONNECTED", self.ledger.status("offline-test")["attempts"][0]["outcome"])

    def test_subset_and_maximum_are_enforced(self):
        path = Path(self.directory.name) / "subset.sqlite3"
        ledger = Ledger(path)
        ledger.prepare("offline-test", ["ACTIVE", "FINISHED"], 1)
        ledger.authorize("offline-test", "Offline subset", "Fake quota")
        with TestClient(self.app(ledger=ledger)) as client:
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request()).status_code)
            self.assertEqual(200, client.post("/v1/ai/askCooking", headers=HEADERS, json=request("ACTIVE")).status_code)
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request("FINISHED", "two")).status_code)
        self.assertEqual(1, len(self.calls))

    def test_startup_pending_is_uncertain_stops_and_never_refunds(self):
        self.authorize()
        self.ledger.reserve("offline-test", CookingRequest.model_validate(request()))
        with self.assertRaises(BudgetDenied): Ledger(self.path).startup("offline-test")
        restored = Ledger(self.path)
        restored.startup("offline-test")
        self.assertEqual("STOPPED", restored.status("offline-test")["status"])
        self.assertEqual("UNCERTAIN", restored.status("offline-test")["attempts"][0]["outcome"])
        with TestClient(self.app(ledger=restored)) as client:
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request("ACTIVE", "two")).status_code)
        self.assertEqual([], self.calls)

    def test_provider_failures_stop_the_round_without_retry(self):
        variants = [401, 403, 429, 500, 302, "timeout", "connection", "json", "finish", "size", "model", "usage"]
        for variant in variants:
            with self.subTest(variant=variant):
                path = Path(self.directory.name) / f"{variant}.sqlite3"
                ledger = Ledger(path); ledger.prepare("offline-test"); ledger.authorize("offline-test", "offline", "fake")
                calls = []
                def fail(req):
                    calls.append(req)
                    if variant == "timeout": raise httpx.ReadTimeout("PRIVATE provider text")
                    if variant == "connection": raise httpx.ConnectError("PRIVATE provider text")
                    if variant == "json": return httpx.Response(200, text="PRIVATE malformed")
                    if variant == "size": return httpx.Response(200, content=b"x" * 262145)
                    result = completion()
                    if variant == "finish": result["choices"][0]["finish_reason"] = "length"
                    if variant == "model": result["model"] = "unexpected-model"
                    if variant == "usage": result["usage"]["completion_tokens"] = 1025
                    return httpx.Response(variant if isinstance(variant, int) else 200,
                        json=result if not isinstance(variant, int) else {"private": "PRIVATE provider text"})
                with TestClient(self.app(handler=fail, ledger=ledger)) as client:
                    reply = client.post("/v1/ai/askCooking", headers=HEADERS, json=request())
                    self.assertGreaterEqual(reply.status_code, 400)
                    self.assertNotIn("PRIVATE", reply.text)
                    self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request("ACTIVE", "two")).status_code)
                self.assertEqual(1, len(calls))
                self.assertEqual("STOPPED", ledger.status("offline-test")["status"])
                self.assertEqual(1, ledger.status("offline-test")["used"])

    def test_missing_corrupt_or_unwritable_storage_never_sends(self):
        for kind in ("missing", "corrupt", "write-failure"):
            with self.subTest(kind=kind):
                path = Path(self.directory.name) / f"{kind}.sqlite3"
                ledger = Ledger(path)
                if kind == "corrupt": path.write_bytes(b"not a database")
                if kind == "write-failure":
                    ledger.prepare("offline-test"); ledger.authorize("offline-test", "offline", "fake")
                with TestClient(self.app(ledger=ledger)) as client:
                    if kind == "write-failure":
                        with patch("rounds.sqlite3.connect", side_effect=sqlite3.OperationalError("disk full")):
                            reply = client.post("/v1/ai/askCooking", headers=HEADERS, json=request())
                    else:
                        reply = client.post("/v1/ai/askCooking", headers=HEADERS, json=request())
                    self.assertEqual(503, reply.status_code)
                    self.assertEqual(503, client.post("/v1/ai/askCooking", headers=HEADERS, json=request()).status_code)
        self.assertEqual([], self.calls)

    def test_completion_write_failure_keeps_reservation_and_closes_gate(self):
        self.authorize()
        with TestClient(self.app()) as client:
            with patch.object(self.ledger, "finish", side_effect=BudgetDenied("disk failure")):
                self.assertEqual(503, client.post("/v1/ai/askCooking", headers=HEADERS, json=request()).status_code)
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request("ACTIVE", "two")).status_code)
        self.assertEqual(1, len(self.calls))
        with self.assertRaises(BudgetDenied): Ledger(self.path).startup("offline-test")
        self.assertEqual(1, self.ledger.status("offline-test")["used"])

    def test_no_mode_is_closed_and_offline_requires_mock_transport(self):
        options = dict(api_key="offline-provider-key", base_url="https://dashscope.aliyuncs.com/compatible-mode/v1", access_token=TOKEN)
        with TestClient(create_app(**options, transport=httpx.MockTransport(lambda _: self.fail("Must not send")))) as client:
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request()).status_code)
        with self.assertRaises(ValueError): create_app(**options, offline_evidence=Path(self.directory.name))

    def test_closed_deployment_health_and_authenticated_request_never_send(self):
        original = self.path.read_bytes()
        service = create_app(api_key="closed-no-key", base_url="https://dashscope.aliyuncs.com/compatible-mode/v1",
                             access_token=TOKEN, transport=httpx.MockTransport(deny_provider))
        with TestClient(service) as client:
            self.assertEqual("closed-no-model", client.get("/health").json()["mode"])
            self.assertFalse(client.get("/health").json()["ledgerReady"])
            self.assertEqual(401, client.post("/v1/ai/askCooking", json=request()).status_code)
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request()).status_code)
            self.assertEqual(404, client.get("/docs").status_code)
        self.assertEqual(original, self.path.read_bytes())

    def test_closed_launcher_reads_no_credentials_and_selects_blocked_transport(self):
        outside_build = tempfile.TemporaryDirectory(prefix="group26-closed-")
        self.addCleanup(outside_build.cleanup)
        missing = Path(outside_build.name) / "closed-missing.sqlite3"
        arguments = ["control.py", "--ledger", str(missing), "serve", "--closed",
                     "--output", str(Path(self.directory.name) / "diagnostics")]
        server = Mock(started=True)
        with patch.object(sys, "argv", arguments), patch("control.read_setting") as credentials, \
                patch("control.create_app", return_value=sentinel.service) as factory, \
                patch("control.uvicorn.Server", return_value=server), \
                patch("control.threading.Thread") as thread:
            thread.return_value.is_alive.return_value = False
            control_main()
        credentials.assert_not_called()
        self.assertIsNone(factory.call_args.kwargs["ledger"])
        self.assertIsInstance(factory.call_args.kwargs["transport"], httpx.MockTransport)
        self.assertFalse(missing.exists())


if __name__ == "__main__":
    unittest.main()
