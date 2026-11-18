from concurrent.futures import ThreadPoolExecutor
from dataclasses import replace
import json
from pathlib import Path
import tempfile
import unittest
import uuid

from fastapi.testclient import TestClient
import httpx

from model_api import AI_PATH, AI_REQUEST_LIMIT, ModelSettings
from service import Settings, create_app


def question(**overrides):
    return {
        "schemaVersion": 1, "requestId": str(uuid.uuid4()), "operation": "askCooking",
        "promptVersion": "alpha-direct-ask-v1", "timeoutMs": 30000,
        "context": {"previewId": "fixture-preview", "stepId": "first", "contextGeneration": 1},
        "input": {
            "question": "What do I do first?", "title": "Egg toast", "rawText": "Toast the bread.",
            "currentInstruction": "Toast the bread.", "timerStatus": "WAITING", "timerIsDemonstration": False,
            "timerRemainingSeconds": None, "startCondition": None, "timerSeconds": None,
            "ingredients": [{"name": "bread", "amount": "1 slice"}],
            "steps": [{"id": "first", "instruction": "Toast the bread."}], "history": [],
        },
    } | overrides


def completion(message="Toast the bread first.", action=None):
    return {
        "model": "qwen3.8-flash-test", "choices": [{"finish_reason": "stop", "message": {
            "content": json.dumps({"message": message, "proposedAction": action}),
        }}], "usage": {"prompt_tokens": 30, "completion_tokens": 7},
    }


class ModelApiTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.settings = Settings(Path(directory.name) / "test.db", "fixture-secret-" * 4,
                                 model=ModelSettings("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
                                                     "fixture-model-key", 2, 3))
        self.now = 1_800_000_000
        self.requests = []
        self.mail = {}
        self.provider = lambda _: httpx.Response(200, json=completion())
        self.client = self.start_client(self.settings)
        self.a = self.register("alice@example.com")
        self.b = self.register("bob@example.com")

    def start_client(self, settings):
        def send(request):
            self.requests.append(request)
            return self.provider(request)

        app = create_app(settings, lambda email, code, _: self.mail.update({email: code}), lambda: self.now,
                         model_transport=httpx.MockTransport(send))
        return self.enterContext(TestClient(app))

    def register(self, email):
        challenge = self.client.post("/v1/auth/code", json={"email": email, "purpose": "register"})
        created = self.client.post("/v1/auth/register", json={"email": email, "password": "fixture password",
            "challengeId": challenge.json()["challengeId"], "code": self.mail[email]})
        self.assertEqual(200, created.status_code, created.text)
        return {"Authorization": "Bearer " + created.json()["token"]}

    def ask(self, headers, payload=None):
        return self.client.post(AI_PATH, headers=headers, json=question() if payload is None else payload)

    def test_authentication_and_bad_requests_never_contact_provider(self):
        self.assertEqual(401, self.ask({}).status_code)
        invalid = question()
        invalid["input"].update(timerStatus="ACTIVE", timerSeconds=10, timerRemainingSeconds=11)
        self.assertEqual(422, self.ask(self.a, invalid).status_code)
        invalid = question()
        invalid["input"]["currentInstruction"] = "Other step"
        self.assertEqual(422, self.ask(self.a, invalid).status_code)
        self.assertEqual(422, self.ask(self.a, question(model="another-model")).status_code)
        invalid = question()
        invalid["input"]["history"] = [{"role": "user", "text": '"' * 28_000}] * 4
        self.assertEqual(413, self.ask(self.a, invalid).status_code)
        self.assertEqual(413, self.client.post(AI_PATH, headers=self.a, content=b"x" * (AI_REQUEST_LIMIT + 1)).status_code)
        self.client.post("/v1/auth/logout", headers=self.a)
        self.assertEqual(401, self.ask(self.a).status_code)
        self.assertEqual([], self.requests)

    def test_transport_and_reply_keep_request_context(self):
        payload = question()
        response = self.ask(self.a, payload)
        self.assertEqual(200, response.status_code, response.text)
        reply = response.json()
        self.assertEqual(payload["requestId"], reply["requestId"])
        self.assertEqual(payload["context"], {key: reply["context"][key] for key in payload["context"]})
        self.assertEqual("qwen3.8-flash-test", reply["model"])
        self.assertEqual("stop", reply["finishReason"])
        self.assertEqual({"inputTokens": 30, "outputTokens": 7}, reply["usage"])
        self.assertEqual({"message": "Toast the bread first.", "proposedAction": None}, reply["content"])
        sent, = self.requests
        self.assertEqual(self.settings.model.endpoint, str(sent.url))
        self.assertEqual("Bearer fixture-model-key", sent.headers["Authorization"])
        body = json.loads(sent.content)
        self.assertEqual("qwen3.8-flash", body["model"])
        self.assertFalse(body["stream"])
        self.assertFalse(body["enable_thinking"])
        self.assertEqual({"type": "json_object"}, body["response_format"])
        self.assertEqual(payload["input"], json.loads(body["messages"][1]["content"]))

    def test_two_accounts_restart_and_beijing_midnight(self):
        payload = question()
        # One second before the same day's Beijing midnight, while fixture sessions are valid.
        self.now = (1_800_000_000 + 8 * 3600) // 86400 * 86400 - 8 * 3600 + 86399
        self.assertEqual(200, self.ask(self.a, payload).status_code)
        self.client = self.start_client(self.settings)
        self.assertEqual(409, self.ask(self.a, payload).status_code)
        self.assertEqual(200, self.ask(self.b, payload).status_code)
        self.assertEqual(200, self.ask(self.a).status_code)
        self.assertEqual("AI_USER_LIMIT", self.ask(self.a).json()["detail"])
        limit = self.ask(self.b)
        self.assertEqual(429, limit.status_code)
        self.assertEqual("AI_PROJECT_LIMIT", limit.json()["detail"])
        self.assertEqual("1", limit.headers["Retry-After"])
        self.assertEqual(3, len(self.requests))
        self.now += 1
        self.assertEqual(409, self.ask(self.a, payload).status_code)
        self.assertEqual(200, self.ask(self.b).status_code)
        self.now += 48 * 3600
        self.assertEqual(200, self.ask(self.a, payload).status_code)

    def test_concurrent_requests_cannot_exceed_either_limit(self):
        with ThreadPoolExecutor(max_workers=8) as workers:
            outcomes = list(workers.map(lambda headers: self.ask(headers).status_code, [self.a, self.b] * 4))
        self.assertEqual([200] * 3 + [429] * 5, sorted(outcomes))
        self.assertEqual(3, len(self.requests))

    def test_timeouts_keep_committed_usage_and_never_replay(self):
        def timeout(request):
            raise httpx.ReadTimeout("fixture timeout", request=request)

        self.provider = timeout
        payload = question()
        for expected, request in [(504, payload), (409, payload), (504, question()), (429, question())]:
            self.assertEqual(expected, self.ask(self.a, request).status_code)
        self.assertEqual(2, len(self.requests))

    def test_provider_errors_are_sanitized_and_no_redirect_is_followed(self):
        self.client = self.start_client(replace(self.settings, model=replace(self.settings.model, user_limit=30, project_limit=30)))
        cases = [
            (httpx.Response(429), 429, "AI_PROVIDER_LIMIT"),
            (httpx.Response(403, json={"code": "AllocationQuota.FreeTierOnly"}), 429, "AI_PROVIDER_LIMIT"),
            (httpx.Response(401, content=b"private provider detail"), 502, "AI_PROVIDER_REJECTED"),
            (httpx.Response(307, headers={"Location": "https://example.invalid/other"}), 502, "AI_PROVIDER_REJECTED"),
            (httpx.Response(503, headers={"Retry-After": "0"}), 502, "AI_UPSTREAM_UNAVAILABLE"),
            (httpx.Response(200, content=b"not a completion"), 502, "AI_INVALID_RESPONSE"),
            (httpx.Response(200, content=b"x" * (AI_REQUEST_LIMIT + 1)), 502, "AI_INVALID_RESPONSE"),
            (httpx.Response(200, json=completion(action={"type": "START_TIMER"})), 502, "AI_INVALID_RESPONSE"),
        ]
        for upstream, status, code in cases:
            self.provider = lambda _, response=upstream: response
            result = self.ask(self.a)
            self.assertEqual((status, {"detail": code}), (result.status_code, result.json()))
        self.assertEqual(len(cases), len(self.requests))
        self.assertEqual(200, self.client.get("/v1/auth/me", headers=self.a).status_code)

    def test_disabled_ai_leaves_account_routes_running(self):
        self.client = self.start_client(replace(self.settings, model=None))
        response = self.ask(self.a)
        self.assertEqual((503, {"detail": "AI_DISABLED"}), (response.status_code, response.json()))
        self.assertEqual(200, self.client.get("/v1/auth/me", headers=self.a).status_code)
        self.assertEqual([], self.requests)

    def test_model_environment_is_disabled_by_default_and_rejects_bad_values(self):
        valid = {
            "AI_ENABLED": "true", "DASHSCOPE_BASE_URL": "https://workspace-test.cn-beijing.maas.aliyuncs.com/compatible-mode/v1/",
            "DASHSCOPE_API_KEY": "fixture-model-key", "AI_DAILY_LIMIT_PER_USER": "2", "AI_DAILY_LIMIT_GLOBAL": "3",
        }
        self.assertIsNone(ModelSettings.environment({}))
        self.assertIsNotNone(ModelSettings.environment(valid))
        for field, value in [("AI_ENABLED", "false"), ("AI_DAILY_LIMIT_PER_USER", "0"), ("DASHSCOPE_API_KEY", ""),
                             ("DASHSCOPE_BASE_URL", "https://example.invalid/compatible-mode/v1/")]:
            self.assertIsNone(ModelSettings.environment(valid | {field: value}))
