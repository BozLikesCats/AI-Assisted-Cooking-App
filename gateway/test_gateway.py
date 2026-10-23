"""Offline tests only: every provider request uses MockTransport and fake credentials."""

import asyncio
import copy
import gzip
import json
import tempfile
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import httpx
from fastapi.testclient import TestClient

from app import BODY_LIMIT, MODEL, ROOT, create_app, provider_endpoint

TOKEN = "offline-gateway-access-token"
HEADERS = {"Authorization": "Bearer " + TOKEN}
SAMPLE = json.loads((ROOT / "contracts/ai/alpha-v1/askCooking.request.json").read_text())


def completion():
    return {"model": MODEL, "choices": [{"finish_reason": "stop", "message": {
        "role": "assistant", "content": json.dumps({"message": "An explicit offline answer.", "proposedAction": None})}}],
        "usage": {"prompt_tokens": 100, "completion_tokens": 12}}


class GatewayTests(unittest.TestCase):
    def setUp(self):
        target = ROOT / "gateway/build/tests"
        target.mkdir(parents=True, exist_ok=True)
        self.directory = tempfile.TemporaryDirectory(dir=target)
        self.addCleanup(self.directory.cleanup)
        self.calls = []
        self.response = httpx.Response(200, json=completion())

    def app(self, name="attempt.json", handler=None):
        def respond(request):
            self.calls.append(request)
            return self.response
        return create_app(api_key="explicit-offline-provider-key",
                          base_url="https://dashscope.aliyuncs.com/compatible-mode/v1",
                          access_token=TOKEN, attempt_file=Path(self.directory.name) / name,
                          transport=httpx.MockTransport(handler or respond))

    def test_four_timer_snapshots_and_exact_gateway_echo(self):
        cases = json.loads((ROOT / "contracts/ai/alpha-v1/askCooking.timer-cases.json").read_text())["cases"]
        for case in cases:
            with self.subTest(state=case["timerStatus"]), TestClient(self.app(case["timerStatus"])) as client:
                request = case["request"]
                response = client.post("/v1/ai/askCooking", headers=HEADERS, json=request)
                self.assertEqual(200, response.status_code)
                reply = response.json()
                for field in ("schemaVersion", "requestId", "operation", "promptVersion", "context"):
                    self.assertEqual(request[field], reply[field])
                self.assertEqual({"inputTokens": 100, "outputTokens": 12}, reply["usage"])
                sent = json.loads(self.calls[-1].content)
                self.assertEqual(request["input"], json.loads(sent["messages"][1]["content"]))
                self.assertEqual(["system", "user"], [m["role"] for m in sent["messages"]])
                self.assertEqual(MODEL, sent["model"])
                self.assertFalse(sent["enable_thinking"])
                self.assertFalse(sent["stream"])
                self.assertEqual(1024, sent["max_tokens"])
                self.assertEqual({"type": "json_object"}, sent["response_format"])
                self.assertNotIn("requestId", json.loads(sent["messages"][1]["content"]))
                self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=request).status_code)
        self.assertEqual(4, len(self.calls))

    def test_waiting_without_duration_preserves_unknowns(self):
        request = copy.deepcopy(SAMPLE)
        request["input"].update(timerStatus="WAITING", timerSeconds=None, timerRemainingSeconds=None, startCondition=None)
        with TestClient(self.app()) as client:
            self.assertEqual(200, client.post("/v1/ai/askCooking", headers=HEADERS, json=request).status_code)
        sent = json.loads(json.loads(self.calls[0].content)["messages"][1]["content"])
        self.assertIsNone(sent["timerSeconds"])
        self.assertIsNone(sent["timerRemainingSeconds"])

    def test_invalid_request_never_reserves_or_calls_provider(self):
        invalid = []
        for field, value in [("timerIsDemonstration", True), ("timerIsDemonstration", 0),
                             ("timerRemainingSeconds", "37"), ("timerRemainingSeconds", 61),
                             ("timerStatus", "WAITING"), ("timerStatus", "FINISHED"),
                             ("question", "x" * 1001), ("question", "\U0001f600" * 501),
                             ("rawText", "x" * 20001), ("startCondition", " "), ("extra", "value")]:
            request = copy.deepcopy(SAMPLE)
            request["input"][field] = value
            invalid.append(request)
        for field, value in [("schemaVersion", True), ("schemaVersion", "1"),
                             ("promptVersion", "w6-text-v1"), ("operation", "prepareRecipe"),
                             ("timeoutMs", 60000)]:
            request = copy.deepcopy(SAMPLE)
            request[field] = value
            invalid.append(request)
        request = copy.deepcopy(SAMPLE)
        request["context"]["stepId"] = "another-step"
        invalid.append(request)
        with TestClient(self.app()) as client:
            for request in invalid:
                with self.subTest(request=request):
                    self.assertEqual(422, client.post("/v1/ai/askCooking", headers=HEADERS, json=request).status_code)
            for text in ['{"schemaVersion":1,"schemaVersion":2}', '{"schemaVersion":NaN}', '{broken']:
                self.assertEqual(422, client.post("/v1/ai/askCooking", headers={**HEADERS, "Content-Type": "application/json"}, content=text).status_code)
            self.assertEqual(413, client.post("/v1/ai/askCooking", headers={**HEADERS, "Content-Type": "application/json"}, content=b"x" * (BODY_LIMIT + 1)).status_code)
            self.assertEqual(422, client.post("/v1/ai/askCooking", headers={**HEADERS, "X-Timeout-Ms": "0"}, json=SAMPLE).status_code)
            self.assertFalse(client.get("/health").json()["liveAttemptUsed"])
        self.assertEqual([], self.calls)

    def test_auth_and_unsupported_routes_do_not_spend_attempt(self):
        with TestClient(self.app()) as client:
            self.assertEqual(401, client.post("/v1/ai/askCooking", json=SAMPLE).status_code)
            self.assertEqual(401, client.post("/v1/ai/askCooking", headers={"Authorization": "Bearer wrong"}, json=SAMPLE).status_code)
            self.assertEqual(415, client.post("/v1/ai/askCooking", headers=HEADERS, content="test").status_code)
            self.assertEqual(404, client.post("/v1/ai/prepareRecipe", headers=HEADERS, json=SAMPLE).status_code)
            self.assertFalse(client.get("/health").json()["liveAttemptUsed"])
        self.assertEqual([], self.calls)

    def test_http_errors_and_redirects_never_retry_or_leak_provider_body(self):
        for upstream, expected in [(401, 401), (403, 403), (429, 429), (500, 502), (400, 502), (302, 502)]:
            self.response = httpx.Response(upstream, text="sensitive provider diagnostic", headers={"Location": "https://example.com"})
            with self.subTest(status=upstream), TestClient(self.app(str(upstream))) as client:
                response = client.post("/v1/ai/askCooking", headers=HEADERS, json=SAMPLE)
                self.assertEqual(expected, response.status_code)
                self.assertNotIn("sensitive", response.text)
                self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=SAMPLE).status_code)
        self.assertEqual(6, len(self.calls))

    def test_incomplete_or_invalid_model_output_is_rejected(self):
        payloads = []
        for value in ("length", "content_filter", "tool_calls"):
            payload = completion()
            payload["choices"][0]["finish_reason"] = value
            payloads.append(payload)
        for content in ['not JSON', '```json\n{}\n```', '{"message":"ok"}',
                        '{"message":"ok","proposedAction":{"type":"NEXT_STEP"}}',
                        '{"message":12,"proposedAction":null}',
                        '{"message":"ok","proposedAction":null,"extra":true}',
                        '{"message":"ok","message":"other","proposedAction":null}']:
            payload = completion()
            payload["choices"][0]["message"]["content"] = content
            payloads.append(payload)
        payload = completion()
        payload["choices"][0]["message"]["refusal"] = "refused"
        payloads.append(payload)
        payload = completion()
        payload["usage"]["prompt_tokens"] = "100"
        payloads.append(payload)
        for index, payload in enumerate(payloads):
            self.response = httpx.Response(200, json=payload)
            with self.subTest(index=index), TestClient(self.app(str(index))) as client:
                self.assertEqual(502, client.post("/v1/ai/askCooking", headers=HEADERS, json=SAMPLE).status_code)
                self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=SAMPLE).status_code)
        self.assertEqual(len(payloads), len(self.calls))

    def test_response_size_limit_is_enforced_after_decompression(self):
        self.response = httpx.Response(200, content=gzip.compress(b"x" * (BODY_LIMIT + 1)), headers={"Content-Encoding": "gzip"})
        with TestClient(self.app()) as client:
            self.assertEqual(502, client.post("/v1/ai/askCooking", headers=HEADERS, json=SAMPLE).status_code)
        self.assertEqual(1, len(self.calls))

    def test_deadline_and_restart_keep_attempt_used(self):
        async def slow(request):
            self.calls.append(request)
            await asyncio.sleep(0.2)
            return httpx.Response(200, json=completion())
        with TestClient(self.app(handler=slow)) as client:
            response = client.post("/v1/ai/askCooking", headers={**HEADERS, "X-Timeout-Ms": "20"}, json=SAMPLE)
            self.assertEqual(504, response.status_code)
        with TestClient(self.app()) as client:
            self.assertTrue(client.get("/health").json()["liveAttemptUsed"])
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=SAMPLE).status_code)
        self.assertEqual(1, len(self.calls))

    def test_concurrent_requests_cannot_exceed_one_attempt(self):
        async def slow(request):
            self.calls.append(request)
            await asyncio.sleep(0.05)
            return httpx.Response(200, json=completion())
        with TestClient(self.app(handler=slow)) as client, ThreadPoolExecutor(max_workers=2) as pool:
            futures = [pool.submit(client.post, "/v1/ai/askCooking", headers=HEADERS, json=SAMPLE) for _ in range(2)]
            self.assertEqual([200, 429], sorted(f.result().status_code for f in futures))
        self.assertEqual(1, len(self.calls))

    def test_provider_destination_is_limited_to_beijing_https(self):
        self.assertEqual("https://ws-example.cn-beijing.maas.aliyuncs.com/compatible-mode/v1/chat/completions",
                         provider_endpoint("https://ws-example.cn-beijing.maas.aliyuncs.com/compatible-mode/v1/"))
        for value in ["http://dashscope.aliyuncs.com/compatible-mode/v1", "https://example.com/compatible-mode/v1",
                      "https://ws-a.ap-southeast-1.maas.aliyuncs.com/compatible-mode/v1",
                      "https://dashscope.aliyuncs.com/compatible-mode/v1?key=secret",
                      "https://secret@dashscope.aliyuncs.com/compatible-mode/v1"]:
            with self.subTest(url=value), self.assertRaises(ValueError):
                provider_endpoint(value)

    def test_connection_failure_is_not_retried(self):
        def unavailable(request):
            self.calls.append(request)
            raise httpx.ConnectError("offline connection failure")
        with TestClient(self.app(handler=unavailable)) as client:
            self.assertEqual(502, client.post("/v1/ai/askCooking", headers=HEADERS, json=SAMPLE).status_code)
            self.assertEqual(429, client.post("/v1/ai/askCooking", headers=HEADERS, json=SAMPLE).status_code)
        self.assertEqual(1, len(self.calls))

    def test_loopback_smoke_runner_with_offline_provider(self):
        from smoke_once import run_http_probe
        response = run_http_probe(self.app(), SAMPLE, TOKEN)
        self.assertEqual(200, response.status_code)
        self.assertEqual(SAMPLE["requestId"], response.json()["requestId"])
        self.assertEqual(1, len(self.calls))


if __name__ == "__main__":
    unittest.main(verbosity=2)
