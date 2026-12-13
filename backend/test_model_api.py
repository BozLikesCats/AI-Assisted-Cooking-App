import asyncio
import base64
import io
from concurrent.futures import ThreadPoolExecutor
from contextlib import contextmanager
from dataclasses import replace
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import uuid
from PIL import Image

from fastapi.testclient import TestClient
import httpx

from model_api import AI_PATH, AI_REQUEST_LIMIT, DISCOVERY_PATH, PREPARATION_PATH, RECIPE_STEPS_PATH, CookingRequest, cooking_content, ModelSettings, ModelStudio
from model_api import DiscoveryRequest, discovery_content, INGREDIENT_VOICE_PATH
from service import AI_LOG, Settings, create_app
from model_api import VISION_PROMPT_VERSION, VISION_REQUEST_LIMIT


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


def vision_question(count=1, large=False):
    payload = question(promptVersion=VISION_PROMPT_VERSION)
    payload["input"]["currentStepNumber"] = 1
    session = str(uuid.uuid4())
    images = []
    for index in range(count):
        buffer = io.BytesIO()
        Image.new("RGB", (32, 24), (index * 60, 40, 100)).save(buffer, "JPEG")
        pixels = buffer.getvalue()
        if large:
            pixels += b"\0" * (150 * 1024 - len(pixels))
        images.append({"imageId": str(uuid.uuid4()), "sessionId": session, "previewId": "fixture-preview",
            "stepId": "first", "capturedAt": 1000 + index, "role": "current" if index == count - 1 else "history",
            "mediaType": "image/jpeg", "dataBase64": base64.b64encode(pixels).decode("ascii")})
    payload["input"]["images"] = images
    return payload


def preparation(**overrides):
    return question(operation="prepareChecklist", promptVersion="prep-checklist-v1",
        context={"previewId": "fixture-prep", "sourceKey": "personal-recipe", "sourceVersion": "edited", "draftRevision": 2},
        input={"title": "Onion soup", "ingredients": [{"id": "ingredient:0", "name": "Onion", "amount": "3"}],
               "steps": [{"id": "cut", "instruction": "Dice three onions."}]}) | overrides


DISCOVERY_DESCRIPTION = "I have tomatoes. Italian, within twenty minutes."
DISCOVERY_RESULT = {
    "ingredients": [{"name": "tomatoes", "quote": "I have tomatoes"}],
    "timeLimit": {"minutes": 20, "inclusive": True, "quote": "within twenty minutes"},
    "cuisine": {"name": "Italian", "quote": "Italian"},
    "unapplied": [],
}


def discovery(**overrides):
    return question(operation="extractIngredients", promptVersion="recipe-discovery-v1",
                    context={"inputRevision": 2}, input={"description": DISCOVERY_DESCRIPTION}) | overrides


RECIPE_LINES = ["Slice the onion.", "", "Once the pan is hot, cook for 2 minutes."]


def organized_step(instruction, paragraph, quote, **timing):
    return {"instruction": instruction, "quote": {"paragraphId": paragraph, "text": quote},
            "instructionEvidence": "EXPLICIT"} | timing


RECIPE_DRAFT = {"steps": [
    organized_step("Slice the onion.", "p0001", RECIPE_LINES[0]),
    organized_step("Cook the onion for 2 minutes once the pan is hot.", "p0003", RECIPE_LINES[2],
                   minSeconds=120, maxSeconds=120, durationEvidence="EXPLICIT",
                   startCondition="Once the pan is hot", conditionEvidence="EXPLICIT"),
], "checks": []}


def recipe_steps(**overrides):
    return question(operation="prepareRecipe", promptVersion="recipe-steps-v1",
                    context={"sourceKey": "catalogue-recipe", "sourceVersion": "original-version", "draftRevision": 2},
                    input={"title": "Onion soup", "rawText": "\r\n".join(RECIPE_LINES),
                           "paragraphs": [{"id": f"p{i:04d}", "text": line} for i, line in enumerate(RECIPE_LINES, 1)],
                           "ingredients": [{"name": "onion", "amount": "1"}]}) | overrides


def completion(message="Toast the bread first.", action=None):
    return provider_completion({"message": message, "proposedAction": action})


def provider_completion(content):
    return {
        "model": "qwen3.8-flash-test", "choices": [{"finish_reason": "stop", "message": {
            "content": json.dumps(content),
        }}], "usage": {"prompt_tokens": 30, "completion_tokens": 7},
    }


class ModelApiTest(unittest.TestCase):
    def test_vision_route_accepts_three_images_above_text_limit_without_raising_reply_limits(self):
        self.provider = lambda _: httpx.Response(200, json=provider_completion({
            "message": "The current onions look more translucent.", "proposedAction": None, "memoryQuotes": []}))
        payload = vision_question(3, large=True)
        self.assertGreater(len(json.dumps(payload).encode()), AI_REQUEST_LIMIT)
        response = self.ask(self.a, payload)
        self.assertEqual(200, response.status_code, response.text)
        sent = json.loads(self.requests[-1].content)
        self.assertEqual(3, sum(part["type"] == "image_url" for part in sent["messages"][1]["content"]))
        self.assertEqual(payload["context"], {key: response.json()["context"][key] for key in payload["context"]})
        text_payload = question()
        text_payload["input"]["title"] = "x" * AI_REQUEST_LIMIT
        self.assertEqual(413, self.ask(self.a, text_payload).status_code)
        self.assertEqual(413, self.client.post(AI_PATH, headers=self.a, content=b"x" * (VISION_REQUEST_LIMIT + 1)).status_code)
        self.provider = lambda _: httpx.Response(200, content=b"x" * (AI_REQUEST_LIMIT + 1))
        response = self.ask(self.a, vision_question())
        self.assertEqual(502, response.status_code)
        self.assertEqual("AI_INVALID_RESPONSE", response.json()["detail"])

    def test_versioned_temporary_flavor_contract_and_evidence(self):
        description = DISCOVERY_DESCRIPTION + " I want spicy food."
        request = DiscoveryRequest.model_validate(discovery(promptVersion="recipe-discovery-v2", input={"description": description}))
        valid = DISCOVERY_RESULT | {"flavors": [{"name": "Spicy", "quote": "I want spicy food"}]}
        discovery_content(valid, request)
        self.assertIn("exactly five keys", json.loads(request.provider_body())["messages"][0]["content"])
        for flavors in (
            [{"name": "Unknown", "quote": "spicy"}],
            [{"name": "Sweet", "quote": "I want spicy food"}],
            [{"name": "Spicy", "quote": "invented spicy words"}],
            valid["flavors"] * 2,
        ):
            with self.assertRaises(ValueError):
                discovery_content(DISCOVERY_RESULT | {"flavors": flavors}, request)
        with self.assertRaises(ValueError):
            discovery_content(DISCOVERY_RESULT, request)
        for version in ("recipe-discovery-v1", "recipe-discovery-v1-bilingual"):
            old = DiscoveryRequest.model_validate(discovery(promptVersion=version))
            discovery_content(DISCOVERY_RESULT, old)
            with self.assertRaises(ValueError):
                discovery_content(DISCOVERY_RESULT | {"flavors": []}, old)
        negative = DiscoveryRequest.model_validate(discovery(promptVersion="recipe-discovery-v2",
            input={"description": "I have tomatoes. I do not want spicy food."}))
        with self.assertRaises(ValueError):
            discovery_content({"ingredients": [], "timeLimit": None, "cuisine": None, "unapplied": [],
                "flavors": [{"name": "Spicy", "quote": "I do not want spicy food"}]}, negative)

    def test_discovery_v3_extracts_explicit_conditions_and_rejects_inventory_absence(self):
        description = "我有番茄和鸡蛋，优先用番茄，不放香菜。没有洋葱。"
        result = {"ingredients": [{"name": "番茄", "quote": "我有番茄和鸡蛋"}],
                  "timeLimit": None, "cuisine": None, "unapplied": [], "flavors": [],
                  "priorityIngredients": [{"name": "番茄", "quote": "优先用番茄"}],
                  "excludedIngredients": [{"name": "香菜", "quote": "不放香菜"}]}
        self.provider = lambda _: httpx.Response(200, json=provider_completion(result))
        payload = discovery(promptVersion="recipe-discovery-v3-bilingual", input={"description": description})
        response = self.discover(self.a, payload)
        self.assertEqual(200, response.status_code, response.text)
        self.assertEqual(result, response.json()["content"])
        self.assertIn("exactly seven keys", json.loads(self.requests[0].content)["messages"][0]["content"])
        request = DiscoveryRequest.model_validate(payload)
        for bad in ({k: v for k, v in result.items() if k != "excludedIngredients"},
                    result | {"excludedIngredients": [{"name": "洋葱", "quote": "没有洋葱"}]}):
            with self.assertRaises(ValueError):
                discovery_content(bad, request)

    def test_bilingual_discovery_extracts_temporary_flavors_through_the_endpoint(self):
        description = "我有番茄，想吃辣一点，30分钟内。"
        result = {"ingredients": [{"name": "番茄", "quote": "我有番茄"}],
                  "timeLimit": {"minutes": 30, "inclusive": True, "quote": "30分钟内"},
                  "cuisine": None, "unapplied": [], "flavors": [{"name": "Spicy", "quote": "想吃辣一点"}]}
        self.provider = lambda _: httpx.Response(200, json=provider_completion(result))
        response = self.discover(self.a, discovery(promptVersion="recipe-discovery-v2-bilingual", input={"description": description}))
        self.assertEqual(200, response.status_code, response.text)
        self.assertEqual(result, response.json()["content"])
        self.assertIn('"flavors"', json.loads(self.requests[0].content)["messages"][0]["content"])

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

    def prepare(self, headers, payload=None):
        return self.client.post(PREPARATION_PATH, headers=headers, json=preparation() if payload is None else payload)

    def discover(self, headers, payload=None):
        return self.client.post(DISCOVERY_PATH, headers=headers, json=discovery() if payload is None else payload)

    def organize(self, headers, payload=None):
        return self.client.post(RECIPE_STEPS_PATH, headers=headers, json=recipe_steps() if payload is None else payload)

    def test_ingredient_voice_route_preserves_native_language_and_authentication(self):
        for language, transcript, display in (("zh-CN", "请添加番茄", "番茄"), ("en-US", "Add tomato", "tomato")):
            payload = question(operation="interpretIngredients", promptVersion="ingredient-voice-v2",
                context={"inputRevision": 1}, input={"language": language, "transcript": transcript, "previousIngredients": []})
            self.assertEqual(401, self.client.post(INGREDIENT_VOICE_PATH, json=payload).status_code)
            content = {"ingredients": [{"name": "tomato", "displayName": display}]}
            self.provider = lambda _, content=content: httpx.Response(200, json=provider_completion(content))
            result = self.client.post(INGREDIENT_VOICE_PATH, headers=self.a, json=payload)
            self.assertEqual(200, result.status_code, result.text)
            self.assertEqual(content, result.json()["content"])
            self.assertEqual(payload["input"], json.loads(json.loads(self.requests[-1].content)["messages"][1]["content"]))
        self.assertEqual(2, len(self.requests))

    def test_ai_status_distinguishes_configuration_and_model_verification_without_a_call(self):
        path = "/v1/ai/status"
        self.assertEqual(401, self.client.get(path).status_code)
        initial = self.client.get(path, headers=self.a)
        self.assertEqual("no-store", initial.headers["cache-control"])
        self.assertEqual({"configuration": "CONFIGURED", "verification": None}, initial.json())
        self.assertEqual([], self.requests)

        self.assertEqual(200, self.ask(self.a).status_code)
        self.assertEqual({"succeeded": True, "checkedAt": self.now},
                         self.client.get(path, headers=self.a).json()["verification"])

        self.now += 1
        self.provider = lambda _: httpx.Response(401)
        rejected = self.ask(self.a)
        self.assertEqual((502, {"detail": "AI_PROVIDER_AUTH_REJECTED"}), (rejected.status_code, rejected.json()))
        failed = {"succeeded": False, "checkedAt": self.now, "errorCode": "AI_PROVIDER_AUTH_REJECTED"}
        self.assertEqual(failed, self.client.get(path, headers=self.b).json()["verification"])

        self.now += 1
        self.assertEqual(429, self.ask(self.a).status_code)
        self.assertEqual(failed, self.client.get(path, headers=self.a).json()["verification"])
        self.assertEqual(2, len(self.requests))

        expired = self.start_client(replace(self.settings, model=replace(self.settings.model, cutoff_at=self.now)))
        self.assertEqual({"configuration": "EXPIRED", "verification": None}, expired.get(path, headers=self.a).json())
        disabled = self.start_client(replace(self.settings, model=None))
        self.assertEqual({"configuration": "UNAVAILABLE", "verification": None}, disabled.get(path, headers=self.a).json())
        self.assertEqual(2, len(self.requests))

    def test_extended_cooking_actions_validate_targets_and_timer_states(self):
        payload = question(promptVersion="cooking-session-v4")
        payload["input"].update({
            "question": "Go to step two", "steps": [
                {"id": "first", "instruction": "Toast the bread."},
                {"id": "second", "instruction": "Serve the bread."}],
            "currentStepNumber": 1, "currentStepId": "first",
            "allowedActions": ["START_TIMER", "NEXT_STEP", "GO_TO_STEP", "RESTART_RECIPE", "END_COOKING"],
        })
        request = CookingRequest.model_validate(payload)
        action = {"type": "GO_TO_STEP", "stepId": "first", "quote": "Go to step two",
                  "durationSeconds": None, "targetStepNumber": 2}
        self.assertEqual(action, cooking_content({"message": "Moving to step two.",
            "proposedAction": action, "memoryQuotes": []}, request)["proposedAction"])
        for invalid in (action | {"targetStepNumber": 3}, action | {"targetStepNumber": 1},
                        action | {"targetStepNumber": True}, action | {"durationSeconds": 3},
                        action | {"quote": "an earlier request"}):
            with self.assertRaises(ValueError):
                cooking_content({"message": "No change.", "proposedAction": invalid,
                                 "memoryQuotes": []}, request)
        payload["input"].update({"question": "Pause the timer", "timerStatus": "ACTIVE",
            "timerSeconds": 300, "timerRemainingSeconds": 200,
            "startCondition": "Started at the user's request.",
            "allowedActions": ["PAUSE_TIMER", "CANCEL_TIMER", "NEXT_STEP", "GO_TO_STEP",
                               "RESTART_RECIPE", "END_COOKING"]})
        active = CookingRequest.model_validate(payload)
        pause = action | {"type": "PAUSE_TIMER", "quote": "Pause the timer", "targetStepNumber": None}
        self.assertEqual(pause, cooking_content({"message": "Pausing.", "proposedAction": pause,
            "memoryQuotes": []}, active)["proposedAction"])
        payload["input"].update({"question": "Resume the timer", "timerStatus": "PAUSED",
            "allowedActions": ["RESUME_TIMER", "CANCEL_TIMER", "NEXT_STEP", "GO_TO_STEP",
                               "RESTART_RECIPE", "END_COOKING"]})
        paused = CookingRequest.model_validate(payload)
        resume = pause | {"type": "RESUME_TIMER", "quote": "Resume the timer"}
        self.assertEqual(resume, cooking_content({"message": "Resuming.", "proposedAction": resume,
            "memoryQuotes": []}, paused)["proposedAction"])

    def test_action_prompt_decides_timer_before_writing_message(self):
        payload = question(promptVersion="cooking-session-v4")
        payload["input"].update({"question": "ok then, can you start that timer for me?",
            "currentStepNumber": 1, "currentStepId": "first", "timerSeconds": 300,
            "startCondition": "The water is boiling.",
            "allowedActions": ["START_TIMER", "FINISH_COOKING", "GO_TO_STEP", "RESTART_RECIPE", "END_COOKING"]})
        request = CookingRequest.model_validate(payload)
        sent = json.loads(request.provider_body())
        prompt = sent["messages"][0]["content"]
        self.assertLess(prompt.index('"proposedAction": null'), prompt.index('"message": a nonempty'))
        self.assertIn('If the user refers to "that timer"', prompt)
        self.assertIn('with timerSeconds 300, use START_TIMER', prompt)
        self.assertIn('Earlier assistant replies saying a timer cannot be started', prompt)
        self.assertIn("do not say you cannot start timers", prompt)
        self.assertIn("When timerStatus is PAUSED", prompt)
        self.assertIn("resuming preserves", prompt)
        self.assertNotIn("Never claim to start, cancel", prompt)
        refusal = {"message": "I cannot start timers directly.", "proposedAction": None,
                   "memoryQuotes": []}
        self.assertIsNone(cooking_content(refusal, request)["proposedAction"])

    def test_bilingual_cooking_and_discovery_keep_one_provider_attempt_each(self):
        payload = question(promptVersion="alpha-direct-ask-v1-bilingual")
        payload["input"]["question"] = "我应该先做什么？"
        cooking = {"message": "Toast the bread first.", "messageZh": "先烤面包。", "proposedAction": None}
        self.provider = lambda _: httpx.Response(200, json=provider_completion(cooking))
        reply = self.ask(self.a, payload)
        self.assertEqual(200, reply.status_code, reply.text)
        self.assertEqual(cooking, reply.json()["content"])
        self.assertEqual(1, len(self.requests))
        self.assertIn("messageZh", json.loads(self.requests[0].content)["messages"][0]["content"])

        description = "我有番茄和鸡蛋，想做一道不超过20分钟的意大利菜。"
        result = {
            "ingredients": [{"name": "番茄", "quote": "我有番茄和鸡蛋"}, {"name": "鸡蛋", "quote": "我有番茄和鸡蛋"}],
            "timeLimit": {"minutes": 20, "inclusive": True, "quote": "不超过20分钟"},
            "cuisine": {"name": "意大利菜", "quote": "的意大利菜"},
            "unapplied": [],
        }
        self.provider = lambda _: httpx.Response(200, json=provider_completion(result))
        reply = self.discover(self.a, discovery(promptVersion="recipe-discovery-v1-bilingual",
                                                 input={"description": description}))
        self.assertEqual(200, reply.status_code, reply.text)
        self.assertEqual(result, reply.json()["content"])
        self.assertEqual(2, len(self.requests))

    def test_cooking_session_memory_uses_current_state_and_filters_unquoted_notes(self):
        payload = question(promptVersion="cooking-session-v2-bilingual")
        payload["input"].update({
            "question": "I only have a small pot. Can I cook it now?",
            "currentStepNumber": 1,
            "userNotes": [{"quote": "I only have a small pot", "stepId": "first"}],
            "earlierUserTurns": [{"text": "I only have a small pot", "stepId": "first"}],
            "recentActions": [{"type": "STEP_CONFIRMED", "stepId": "first"}],
        })
        self.provider = lambda _: httpx.Response(200, json=provider_completion({
            "message": "Use smaller batches.", "messageZh": "分批烹煮。", "proposedAction": None,
            "memoryQuotes": ["I only have a small pot", "I have an oven"],
        }))
        reply = self.ask(self.a, payload)
        self.assertEqual(200, reply.status_code, reply.text)
        self.assertEqual(["I only have a small pot"], reply.json()["content"]["memoryQuotes"])
        provider_body = json.loads(self.requests[0].content)
        self.assertIn("memoryQuotes", provider_body["messages"][0]["content"])
        self.assertEqual(1, json.loads(provider_body["messages"][1]["content"])["currentStepNumber"])
        payload["input"]["currentStepNumber"] = 2
        self.assertEqual(422, self.ask(self.a, payload).status_code)

    def test_cooking_actions_require_current_request_evidence_and_valid_state(self):
        self.client = self.start_client(replace(self.settings, model=replace(
            self.settings.model, user_limit=20, project_limit=20)))
        payload = question(promptVersion="cooking-session-v3-bilingual")
        payload["input"].update({
            "question": "I have finished this step",
            "currentStepNumber": 1, "currentStepId": "first",
            "allowedActions": ["START_TIMER", "FINISH_COOKING"],
        })
        def ask_action():
            payload["requestId"] = str(uuid.uuid4())
            return self.ask(self.a, payload)
        action = {"type": "FINISH_COOKING", "stepId": "first",
                  "quote": "I have finished this step", "durationSeconds": None}
        answer = {"message": "The session can finish.", "messageZh": "可以结束本次烹饪。",
                  "proposedAction": action, "memoryQuotes": []}
        self.provider = lambda _: httpx.Response(200, json=provider_completion(answer))
        reply = ask_action()
        self.assertEqual(200, reply.status_code, reply.text)
        self.assertEqual(action, reply.json()["content"]["proposedAction"])
        sent = json.loads(self.requests[-1].content)
        self.assertIn("CURRENT question explicitly requests", sent["messages"][0]["content"])
        self.assertIn("You can request the app's step and timer controls", sent["messages"][0]["content"])
        self.assertNotIn("Never claim to start, cancel", sent["messages"][0]["content"])
        provider_input = json.loads(sent["messages"][1]["content"])
        for key, value in payload["input"].items():
            self.assertEqual(value, provider_input[key])

        payload["input"]["question"] = "Start a five minute timer"
        timer = {"type": "START_TIMER", "stepId": "first",
                 "quote": "Start a five minute timer", "durationSeconds": 300}
        self.provider = lambda _: httpx.Response(200, json=provider_completion(answer | {
            "proposedAction": timer}))
        self.assertEqual(200, ask_action().status_code)
        for invalid in (timer | {"quote": "from earlier history"},
                        timer | {"stepId": "another"},
                        timer | {"durationSeconds": 0},
                        timer | {"durationSeconds": True},
                        timer | {"type": "NEXT_STEP", "durationSeconds": None},
                        timer | {"durationSeconds": None}):
            self.provider = lambda _, value=invalid: httpx.Response(200, json=provider_completion(
                answer | {"proposedAction": value}))
            self.assertEqual(502, ask_action().status_code)
        payload["input"].update({
            "question": "Stop the timer", "timerStatus": "ACTIVE", "timerSeconds": 300,
            "timerRemainingSeconds": 200, "startCondition": "Started at the user's request.",
            "allowedActions": ["CANCEL_TIMER", "FINISH_COOKING"],
        })
        cancel = {"type": "CANCEL_TIMER", "stepId": "first",
                  "quote": "Stop the timer", "durationSeconds": None}
        self.provider = lambda _: httpx.Response(200, json=provider_completion(answer | {
            "proposedAction": cancel}))
        self.assertEqual(200, ask_action().status_code)
        payload["input"]["allowedActions"] = ["FINISH_COOKING"]
        self.assertEqual(422, ask_action().status_code)

    def test_bilingual_checklist_and_steps_require_complete_localized_content(self):
        checklist = {"tasks": [{"group": "PREPARATION", "action": "CUT",
            "text": "Dice three onions.", "textZh": "将三个洋葱切丁。", "ingredientIds": ["ingredient:0"],
            "sources": [{"stepId": "cut", "quote": "Dice three onions."}]}]}
        self.provider = lambda _: httpx.Response(200, json=provider_completion(checklist))
        reply = self.prepare(self.a, preparation(promptVersion="prep-checklist-v1-bilingual"))
        self.assertEqual(200, reply.status_code, reply.text)
        self.assertEqual(checklist, reply.json()["content"])

        draft = {"steps": [
            RECIPE_DRAFT["steps"][0] | {"instructionZh": "将洋葱切片。", "startConditionZh": None},
            RECIPE_DRAFT["steps"][1] | {"instructionZh": "锅热后烹煮洋葱两分钟。", "startConditionZh": "锅热后"},
        ], "checks": [], "checksZh": []}
        self.provider = lambda _: httpx.Response(200, json=provider_completion(draft))
        reply = self.organize(self.b, recipe_steps(promptVersion="recipe-steps-v1-bilingual"))
        self.assertEqual(200, reply.status_code, reply.text)
        self.assertEqual(draft, reply.json()["content"])
        draft["steps"][1].pop("startConditionZh")
        reply = self.organize(self.b, recipe_steps(promptVersion="recipe-steps-v1-bilingual"))
        self.assertEqual(502, reply.status_code, reply.text)
        self.assertEqual("AI_INVALID_RESPONSE", reply.json()["detail"])

    def test_recipe_steps_cross_route_quota_quote_normalization_and_request_identity(self):
        self.assertEqual(401, self.organize({}).status_code)
        invalid = recipe_steps()
        invalid["input"]["paragraphs"][2]["text"] = "Replaced line"
        self.assertEqual(422, self.organize(self.a, invalid).status_code)
        self.assertEqual(422, self.organize(self.a, recipe_steps(context={"sourceKey": "x"})).status_code)
        self.assertEqual(422, self.organize(self.a, recipe_steps(timeoutMs=60_001)).status_code)
        self.assertEqual(413, self.client.post(RECIPE_STEPS_PATH, headers=self.a,
                                               content=b"x" * (AI_REQUEST_LIMIT + 1)).status_code)
        self.assertEqual([], self.requests)

        self.provider = lambda _: httpx.Response(200, json=provider_completion(RECIPE_DRAFT))
        payload = recipe_steps()
        result = self.organize(self.a, payload)
        self.assertEqual(200, result.status_code, result.text)
        reply = result.json()
        self.assertEqual(RECIPE_DRAFT, reply["content"])
        self.assertEqual((payload["requestId"], "prepareRecipe", "recipe-steps-v1"),
                         (reply["requestId"], reply["operation"], reply["promptVersion"]))
        self.assertIsNone(reply["context"]["previewId"])
        for key, value in payload["context"].items():
            self.assertEqual(value, reply["context"][key])
        outbound, = self.requests
        self.assertEqual(self.settings.model.endpoint, str(outbound.url))
        body = json.loads(outbound.content)
        self.assertEqual(("qwen3.8-flash", 4096, False), (body["model"], body["max_tokens"], body["stream"]))
        self.assertIn("Keep every cooking operation in source order", body["messages"][0]["content"])
        self.assertEqual({key: value for key, value in payload["input"].items() if key != "rawText"},
                         json.loads(body["messages"][1]["content"]))
        for post, factory in ((self.ask, question), (self.prepare, preparation), (self.discover, discovery)):
            self.assertEqual(409, post(self.a, factory(requestId=payload["requestId"])).status_code)
        self.provider = lambda _: httpx.Response(200, json=completion())
        self.assertEqual(200, self.ask(self.a).status_code)
        self.assertEqual("AI_USER_LIMIT", self.organize(self.a).json()["detail"])
        self.provider = lambda _: httpx.Response(200, json=provider_completion({"tasks": []}))
        self.assertEqual(200, self.prepare(self.b).status_code)
        self.assertEqual("AI_PROJECT_LIMIT", self.organize(self.b).json()["detail"])
        self.assertEqual(3, len(self.requests))

    def test_recipe_steps_v2_delivers_bilingual_optional_guidance(self):
        draft = {"steps": [
            RECIPE_DRAFT["steps"][0] | {"instructionZh": "将洋葱切片。", "startConditionZh": None,
                "aiTip": "Aim for even slices so they cook at the same rate.", "aiTipZh": "尽量切得一样厚，这样受热更均匀。"},
            RECIPE_DRAFT["steps"][1] | {"instructionZh": "锅热后烹煮洋葱两分钟。", "startConditionZh": "锅热后",
                "aiTip": None, "aiTipZh": None},
        ], "checks": [], "checksZh": []}
        self.provider = lambda _: httpx.Response(200, json=provider_completion(draft))
        reply = self.organize(self.a, recipe_steps(promptVersion="recipe-steps-v2-bilingual"))
        self.assertEqual(200, reply.status_code, reply.text)
        self.assertEqual(draft, reply.json()["content"])
        sent = json.loads(self.requests[-1].content)
        prompt = sent["messages"][0]["content"]
        self.assertIn("Preserve divided amounts", prompt)
        self.assertIn("its duration together in the exact quote", prompt)
        step_schema = sent["response_format"]["json_schema"]["schema"]["$defs"]["OrganizedRecipeStep"]
        self.assertTrue({"aiTip", "aiTipZh"}.issubset(step_schema["required"]))
        draft["steps"][0]["aiTipZh"] = None
        self.assertEqual(502, self.organize(self.b, recipe_steps(promptVersion="recipe-steps-v2-bilingual")).status_code)

    def test_recipe_steps_repairs_only_verbatim_unambiguous_instructions_without_retry(self):
        self.client = self.start_client(replace(self.settings, model=replace(
            self.settings.model, user_limit=8, project_limit=8)))
        first = "Add the condensed milk and whisk for 3 minutes"
        second = "add the zest and juice and whisk again for 3 minutes."
        raw = f"{first} then {second}"
        payload = recipe_steps(input={"title": "Key Lime Pie", "rawText": raw,
            "paragraphs": [{"id": "p0001", "text": raw}], "ingredients": []})
        steps = [organized_step(text, "p0001", "3 minutes") for text in (first, second)]
        for fenced in (False, True):
            completion = provider_completion({"steps": steps, "checks": []})
            if fenced:
                completion["choices"][0]["message"]["content"] = "```json\n" + json.dumps({"steps": steps, "checks": []}) + "\n```"
            self.provider = lambda _, body=completion: httpx.Response(200, json=body)
            result = self.organize(self.a, payload | {"requestId": str(uuid.uuid4())})
            self.assertEqual(200, result.status_code, result.text)
            self.assertEqual([first, second], [step["quote"]["text"] for step in result.json()["content"]["steps"]])
        self.assertEqual(2, len(self.requests))

        # Paraphrases, missing quotations and out-of-order steps still cannot be repaired safely.
        for invalid in ([organized_step("Whisk the mixture.", "p0001", "3 minutes")],
                        [organized_step(first, "p0001", "invented")], list(reversed(steps))):
            self.provider = lambda _, invalid=invalid: httpx.Response(200, json=provider_completion({"steps": invalid, "checks": []}))
            result = self.organize(self.a, payload | {"requestId": str(uuid.uuid4())})
            self.assertEqual(502, result.status_code)
        self.assertEqual(5, len(self.requests))

    def test_recipe_steps_logs_validation_reason_without_recipe_or_provider_content(self):
        self.client = self.start_client(replace(self.settings, model=replace(
            self.settings.model, user_limit=8, project_limit=8)))
        truncated = provider_completion(RECIPE_DRAFT)
        truncated["choices"][0]["finish_reason"] = "length"
        untranslated = {"steps": [RECIPE_DRAFT["steps"][0]], "checks": [], "checksZh": []}
        invalid_quote = organized_step("Private provider instruction", "p0001", "Private missing quote")
        cases = [
            ("output_truncated", truncated, recipe_steps()),
            ("invalid_format stage=content_schema field=steps", provider_completion({"steps": [], "checks": []}), recipe_steps()),
            ("invalid_translation", provider_completion(untranslated), recipe_steps(promptVersion="recipe-steps-v1-bilingual")),
            ("invalid_source", provider_completion({"steps": [invalid_quote], "checks": []}), recipe_steps()),
            ("invalid_format stage=content_schema field=steps[0].quote.text", provider_completion({
                "steps": [RECIPE_DRAFT["steps"][0] | {"quote": {"paragraphId": "p0001", "text": 123}}], "checks": []}), recipe_steps()),
            ("invalid_format stage=content_schema field=steps[0]", provider_completion({
                "steps": [RECIPE_DRAFT["steps"][0] | {"private_provider_supplied_field": "Private content"}], "checks": []}), recipe_steps()),
        ]
        for reason, completion, payload in cases:
            with self.subTest(reason=reason), self.assertLogs(AI_LOG, level="INFO") as captured:
                self.provider = lambda _, body=completion: httpx.Response(200, json=body)
                result = self.organize(self.a, payload)
            self.assertEqual((502, {"detail": "AI_INVALID_RESPONSE"}), (result.status_code, result.json()))
            self.assertEqual(f"ai validation request_id={payload['requestId']} operation=prepareRecipe reason={reason}",
                             captured.records[0].getMessage())
            self.assertNotIn("Private", "\n".join(captured.output))
        self.assertEqual(len(cases), len(self.requests))

    def test_recipe_steps_constrains_provider_schema_for_both_languages(self):
        from model_api import RecipeStepsRequest
        for bilingual in (False, True):
            payload = recipe_steps(promptVersion="recipe-steps-v1" + ("-bilingual" if bilingual else ""))
            body = json.loads(RecipeStepsRequest.model_validate(payload).provider_body())
            self.assertEqual("qwen3.8-flash", body["model"])
            self.assertEqual("json_schema", body["response_format"]["type"])
            contract = body["response_format"]["json_schema"]
            self.assertTrue(contract["strict"])
            schema = contract["schema"]
            step = schema["$defs"]["OrganizedRecipeStep"]
            quote = schema["$defs"]["RecipeStepQuote"]
            for item in (schema, step, quote):
                self.assertFalse(item["additionalProperties"])
                self.assertEqual(set(item["properties"]), set(item["required"]))
            self.assertEqual([line["id"] for line in payload["input"]["paragraphs"] if line["text"].strip()],
                             quote["properties"]["paragraphId"]["enum"])
            self.assertEqual(bilingual, "instructionZh" in step["required"])
            self.assertEqual(bilingual, "checksZh" in schema["required"])
            self.assertEqual(bilingual, "startConditionZh" in step["required"])
        # Other operations keep their established provider contract.
        from model_api import CookingRequest
        self.assertEqual({"type": "json_object"}, json.loads(CookingRequest.model_validate(question()).provider_body())["response_format"])

    def test_recipe_steps_reject_bad_evidence_partial_responses_and_timeouts(self):
        self.client = self.start_client(replace(self.settings, model=replace(
            self.settings.model, user_limit=16, project_limit=16)))
        first, second = RECIPE_DRAFT["steps"]
        for steps in ([], [second, first], [first, first],
                      [organized_step("Slice.", "p0001", "invented")],
                      [organized_step("Cook.", "p0003", "the", instructionEvidence="GUESSED")]):
            self.provider = lambda _, steps=steps: httpx.Response(200, json=provider_completion({"steps": steps, "checks": []}))
            self.assertEqual(502, self.organize(self.a).status_code)

        ambiguous = recipe_steps()
        ambiguous["input"]["rawText"] = "Slice the onion. Slice the onion."
        ambiguous["input"]["paragraphs"] = [{"id": "p0001", "text": ambiguous["input"]["rawText"]}]
        self.provider = lambda _: httpx.Response(200, json=provider_completion({"steps": [first], "checks": []}))
        self.assertEqual(502, self.organize(self.a, ambiguous).status_code)
        truncated = provider_completion(RECIPE_DRAFT)
        truncated["choices"][0]["finish_reason"] = "length"
        self.provider = lambda _: httpx.Response(200, json=truncated)
        self.assertEqual(502, self.organize(self.a).status_code)
        self.provider = lambda _: httpx.Response(200, content=b"x" * (AI_REQUEST_LIMIT + 1))
        self.assertEqual(502, self.organize(self.a).status_code)

        def timeout(request):
            raise httpx.ReadTimeout("fixture timeout", request=request)

        self.provider = timeout
        self.assertEqual(504, self.organize(self.a).status_code)
        self.assertEqual(9, len(self.requests))

    def test_recipe_steps_discards_conflicting_timers_but_still_requires_source_evidence(self):
        original = RECIPE_DRAFT["steps"][1]
        for bilingual in (False, True):
            invalid = original | {"maxSeconds": 30}
            draft = {"steps": [invalid], "checks": []}
            if bilingual:
                invalid.update(instructionZh="锅热后烹煮洋葱两分钟。", startConditionZh="锅热后")
                draft["checksZh"] = []
            self.provider = lambda _, body=draft: httpx.Response(200, json=provider_completion(body))
            response = self.organize(self.a, recipe_steps(promptVersion="recipe-steps-v1" + ("-bilingual" if bilingual else "")))
            self.assertEqual(200, response.status_code, response.text)
            content = response.json()["content"]
            step, = content["steps"]
            self.assertEqual(original["instruction"], step["instruction"])
            self.assertEqual(original["quote"], step["quote"])
            self.assertEqual((None, None, "UNKNOWN", None, "UNKNOWN"),
                             tuple(step[key] for key in ("minSeconds", "maxSeconds", "durationEvidence", "startCondition", "conditionEvidence")))
            self.assertIn("timer", content["checks"][-1])
            if bilingual:
                self.assertEqual(len(content["checks"]), len(content["checksZh"]))
                self.assertIsNone(step["startConditionZh"])
            self.assertEqual(30, invalid["maxSeconds"])  # Do not mutate the provider fixture.
        self.provider = lambda _: httpx.Response(200, json=provider_completion({
            "steps": [original | {"maxSeconds": 30, "quote": {"paragraphId": "p0003", "text": "invented"}}], "checks": []}))
        self.assertEqual(502, self.organize(self.b).status_code)
        self.assertEqual(3, len(self.requests))

    def test_recipe_deadlines_keep_legacy_clients_and_accept_slower_replies(self):
        self.client = self.start_client(replace(self.settings, model=replace(self.settings.model, user_limit=3)))
        self.assertEqual(422, self.ask(self.a, question(timeoutMs=60_000)).status_code)
        original_complete = ModelStudio.complete
        upstream_timeouts = []
        delay = 0.0

        async def scaled_complete(model, data, timeout_seconds):
            upstream_timeouts.append(timeout_seconds)
            return await original_complete(model, data, timeout_seconds / 100)

        async def delayed_reply(_):
            await asyncio.sleep(delay)
            return httpx.Response(200, json=provider_completion(RECIPE_DRAFT))

        self.provider = delayed_reply
        with patch.object(ModelStudio, "complete", scaled_complete):
            for timeout_ms, delay, expected in ((30_000, 0.35, 504), (60_000, 0.35, 200), (60_000, 0.6, 504)):
                with self.subTest(timeout_ms=timeout_ms, delay=delay):
                    response = self.organize(self.a, recipe_steps(timeoutMs=timeout_ms))
                    self.assertEqual(expected, response.status_code, response.text)
                    if expected == 200:
                        self.assertEqual(RECIPE_DRAFT, response.json()["content"])
                    else:
                        self.assertEqual({"detail": "AI_TIMEOUT"}, response.json())
        self.assertEqual([25, 45, 45], upstream_timeouts)
        self.assertEqual(3, len(self.requests))

    def test_discovery_validates_before_provider_and_shares_all_route_limits(self):
        self.assertEqual(401, self.discover({}).status_code)
        self.assertEqual(422, self.discover(self.a, discovery(input={"description": "   "})).status_code)
        self.assertEqual(422, self.discover(self.a, discovery(input={"description": "x" * 1001})).status_code)
        self.assertEqual(422, self.discover(self.a, discovery(input={"description": "x", "preferences": []})).status_code)
        self.assertEqual(413, self.client.post(DISCOVERY_PATH, headers=self.a, content=b"x" * (AI_REQUEST_LIMIT + 1)).status_code)
        self.assertEqual([], self.requests)

        self.provider = lambda _: httpx.Response(200, json=provider_completion(DISCOVERY_RESULT))
        request = discovery()
        result = self.discover(self.a, request)
        self.assertEqual(200, result.status_code, result.text)
        reply = result.json()
        self.assertEqual((request["requestId"], "recipe-discovery-v1", 2, DISCOVERY_RESULT),
                         (reply["requestId"], reply["promptVersion"], reply["context"]["inputRevision"], reply["content"]))
        outbound, = self.requests
        self.assertEqual(self.settings.model.endpoint, str(outbound.url))
        self.assertEqual("Bearer fixture-model-key", outbound.headers["Authorization"])
        body = json.loads(outbound.content)
        self.assertEqual(("qwen3.8-flash", False, False, {"type": "json_object"}),
                         (body["model"], body["enable_thinking"], body["stream"], body["response_format"]))
        self.assertIn("unapplied", body["messages"][0]["content"])
        self.assertEqual({"description": DISCOVERY_DESCRIPTION}, json.loads(body["messages"][1]["content"]))

        self.assertEqual(409, self.ask(self.a, question(requestId=request["requestId"])).status_code)
        self.assertEqual(409, self.prepare(self.a, preparation(requestId=request["requestId"])).status_code)
        self.provider = lambda _: httpx.Response(200, json=completion())
        self.assertEqual(200, self.ask(self.a).status_code)
        self.assertEqual("AI_USER_LIMIT", self.discover(self.a).json()["detail"])
        self.provider = lambda _: httpx.Response(200, json=provider_completion({"tasks": []}))
        self.assertEqual(200, self.prepare(self.b).status_code)
        self.assertEqual("AI_PROJECT_LIMIT", self.discover(self.b).json()["detail"])
        self.assertEqual(3, len(self.requests))

    def test_discovery_accepts_empty_and_rejects_invalid_or_incomplete_provider_responses(self):
        self.client = self.start_client(replace(self.settings, model=replace(
            self.settings.model, user_limit=12, project_limit=12)))
        empty = {"ingredients": [], "timeLimit": None, "cuisine": None, "unapplied": []}
        for draft in (
            empty,
            DISCOVERY_RESULT | {"ingredients": [{"name": "egg", "quote": "No eggs here"}]},
            DISCOVERY_RESULT | {"ingredients": [{"name": "eggs", "quote": "I have tomatoes"}]},
            DISCOVERY_RESULT | {"timeLimit": DISCOVERY_RESULT["timeLimit"] | {"inclusive": "true"}},
            DISCOVERY_RESULT | {"cuisine": {"name": "British", "quote": "Italian"}},
            DISCOVERY_RESULT | {"recipeIds": ["not-source"]},
        ):
            self.provider = lambda _, draft=draft: httpx.Response(200, json=provider_completion(draft))
            response = self.discover(self.a)
            self.assertEqual(200 if draft == empty else 502, response.status_code, response.text)

        for content in (b"{broken", b"x" * (AI_REQUEST_LIMIT + 1)):
            self.provider = lambda _, content=content: httpx.Response(200, content=content)
            self.assertEqual(502, self.discover(self.a).status_code)

        def timeout(request):
            raise httpx.ReadTimeout("fixture timeout", request=request)

        self.provider = timeout
        self.assertEqual(504, self.discover(self.a).status_code)
        self.assertEqual(9, len(self.requests))

    def test_preparation_auth_and_snapshot_validation_happen_before_provider(self):
        self.assertEqual(401, self.prepare({}).status_code)
        self.assertEqual(422, self.prepare(self.a, question()).status_code)
        invalid = preparation()
        invalid["input"]["steps"].append(invalid["input"]["steps"][0])
        self.assertEqual(422, self.prepare(self.a, invalid).status_code)
        missing_source = preparation()
        del missing_source["context"]["sourceKey"]
        self.assertEqual(422, self.prepare(self.a, missing_source).status_code)
        self.assertEqual(413, self.client.post(PREPARATION_PATH, headers=self.a, content=b"x" * (AI_REQUEST_LIMIT + 1)).status_code)
        self.client.post("/v1/auth/logout", headers=self.a)
        self.assertEqual(401, self.prepare(self.a).status_code)
        self.assertEqual([], self.requests)

    def test_preparation_transport_uses_reviewed_snapshot_and_accepts_empty_tasks(self):
        task = {"group": "PREPARATION", "action": "CUT", "text": "Dice three onions",
                "ingredientIds": ["ingredient:0"], "sources": [{"stepId": "cut", "quote": "Dice three onions."}]}
        for tasks in ([task], []):
            self.provider = lambda _, tasks=tasks: httpx.Response(200, json=provider_completion({"tasks": tasks}))
            payload = preparation()
            result = self.prepare(self.a, payload)
            self.assertEqual(200, result.status_code, result.text)
            reply = result.json()
            self.assertEqual(payload["requestId"], reply["requestId"])
            self.assertEqual("prepareChecklist", reply["operation"])
            self.assertEqual(payload["context"], {key: reply["context"][key] for key in payload["context"]})
            self.assertEqual({"tasks": tasks}, reply["content"])
            body = json.loads(self.requests[-1].content)
            self.assertEqual(("qwen3.8-flash", 4096, False), (body["model"], body["max_tokens"], body["stream"]))
            context = {key: payload["context"][key] for key in ("previewId", "sourceVersion", "draftRevision")}
            self.assertEqual(payload["input"] | context, json.loads(body["messages"][1]["content"]))

    def test_preparation_rejects_entire_invalid_batch_and_maps_transient_failures(self):
        self.client = self.start_client(replace(self.settings, model=replace(self.settings.model, user_limit=12, project_limit=12)))
        task = {"group": "PREPARATION", "action": "CUT", "text": "Dice three onions",
                "ingredientIds": ["ingredient:0"], "sources": [{"stepId": "cut", "quote": "Dice three onions."}]}
        bad_tasks = [task | {"action": "HEAT"}, task | {"group": "EQUIPMENT"}, task | {"ingredientIds": ["foreign"]},
                     task | {"sources": [{"stepId": "cut", "quote": "Cut one onion."}]}, task | {"advanceStep": True}]
        for bad in bad_tasks:
            self.provider = lambda _, bad=bad: httpx.Response(200, json=provider_completion({"tasks": [task, bad]}))
            result = self.prepare(self.a)
            self.assertEqual((502, {"detail": "AI_INVALID_RESPONSE"}), (result.status_code, result.json()))
        self.provider = lambda _: httpx.Response(429)
        self.assertEqual("AI_PROVIDER_LIMIT", self.prepare(self.a).json()["detail"])

        def timeout(request):
            raise httpx.ReadTimeout("fixture timeout", request=request)

        self.provider = timeout
        self.assertEqual(504, self.prepare(self.a).status_code)
        self.assertEqual(len(bad_tasks) + 2, len(self.requests))

    def test_preparation_filters_post_cooking_tasks_and_keeps_valid_suggestions(self):
        sauce = "Combine soy sauce, ½ cup water, brown sugar, ginger and garlic in a small saucepan and cover."
        portion = "Pour one cup of the sauce over top of chicken."
        shred = "shred chicken in the dish using two forks."
        bake = f"{portion} Place chicken in oven and bake 35 minutes or until cooked through. Remove from oven and {shred}"
        payload = preparation(promptVersion="prep-checklist-v1-bilingual", input={
            "title": "Teriyaki Chicken Casserole",
            "ingredients": [
                {"id": "sauce", "name": "Soy sauce", "amount": "½ cup"},
                {"id": "chicken", "name": "Chicken breasts", "amount": "4"},
            ],
            "steps": [{"id": "sauce-step", "instruction": sauce}, {"id": "bake-step", "instruction": bake},
                      {"id": "slice-step", "instruction": "After baking, slice the chicken."}],
        })
        measure = {"group": "PREPARATION", "action": "MEASURE", "text": "Measure the soy sauce.",
                   "textZh": "量好酱油。", "ingredientIds": ["sauce"],
                   "sources": [{"stepId": "sauce-step", "quote": sauce}]}
        measure_portion = measure | {"text": "Measure one cup of the sauce.", "textZh": "量出一杯酱汁。",
                                     "sources": [{"stepId": "bake-step", "quote": portion}]}
        post_cooking = {"group": "PREPARATION", "action": "CUT",
                        "text": "Shred chicken breasts using two forks after baking (pre-cut if needed for even cooking).",
                        "textZh": "烤熟后用两把叉子将鸡胸肉撕开。", "ingredientIds": ["chicken"],
                        "sources": [{"stepId": "bake-step", "quote": shred}]}
        forks = {"group": "EQUIPMENT", "action": "READY_TOOL", "text": "Set out two forks.",
                 "textZh": "备好两把叉子。", "ingredientIds": [], "sources": post_cooking["sources"]}
        slice_after = post_cooking | {"text": "Slice the chicken.", "textZh": "将鸡肉切片。",
                                     "sources": [{"stepId": "slice-step", "quote": "slice the chicken."}]}
        for supplied, expected in [([measure, post_cooking, measure_portion, forks], [forks]),
                                   ([post_cooking, slice_after], [])]:
            self.provider = lambda _, tasks=supplied: httpx.Response(200, json=provider_completion({"tasks": tasks}))
            result = self.prepare(self.a, payload | {"requestId": str(uuid.uuid4())})
            self.assertEqual(200, result.status_code, result.text)
            self.assertEqual({"tasks": expected}, result.json()["content"])
        self.assertEqual(2, len(self.requests))

    def test_preparation_keeps_useful_advance_work_in_order_and_drops_ingredient_restatements(self):
        instruction = ("Line a 20 cm tin before mixing. Separate the eggs. Reserve half the flour for dusting. "
                       "Add 1 cup of milk. Trim the edges of the sponge.")
        payload = preparation(promptVersion="prep-checklist-v2", input={
            "title": "Cake", "ingredients": [{"id": key, "name": key, "amount": amount}
                                              for key, amount in (("flour", "1 cup"), ("eggs", "2"), ("milk", "1 cup"))],
            "steps": [{"id": "setup", "instruction": instruction}],
        })

        def task(action, text, quote, *ingredients):
            return {"group": "EQUIPMENT" if action == "READY_TOOL" else "PREPARATION", "action": action, "text": text,
                    "ingredientIds": list(ingredients), "sources": [{"stepId": "setup", "quote": quote}]}

        tin = task("READY_TOOL", "Line a 20 cm tin before mixing.", "Line a 20 cm tin before mixing.")
        eggs = task("PREPARE_INGREDIENT", "Separate the eggs.", "Separate the eggs.", "eggs")
        flour = task("PORTION", "Set aside half the flour for dusting.", "Reserve half the flour for dusting.", "flour")
        repeat_flour = task("MEASURE", "Measure 1 cup of flour.", "Reserve half the flour for dusting.", "flour")
        repeat_milk = task("PREPARE_INGREDIENT", "Weigh out 1 cup of milk.", "Add 1 cup of milk.", "milk")
        invented_portion = task("PORTION", "Set aside half the milk.", "Add 1 cup of milk.", "milk")
        vague_portion = flour | {"text": "Measure 1 cup of flour."}
        late_trim = task("CUT", "Trim the edges after the sponge has cooled.", "Trim the edges of the sponge.", "flour")
        self.provider = lambda _: httpx.Response(200, json=provider_completion({
            "tasks": [repeat_flour, tin, repeat_milk, eggs, invented_portion, flour, vague_portion, late_trim]}))
        result = self.prepare(self.a, payload)
        self.assertEqual(200, result.status_code, result.text)
        self.assertEqual({"tasks": [tin, eggs, flour]}, result.json()["content"])
        sent = json.loads(self.requests[-1].content)
        prompt = sent["messages"][0]["content"]
        self.assertIn("most useful first", prompt)
        self.assertIn("Use PORTION", prompt)
        schema = sent["response_format"]["json_schema"]["schema"]
        self.assertEqual(6, schema["properties"]["tasks"]["maxItems"])
        self.assertNotIn("MEASURE", schema["$defs"]["PreparationTask"]["properties"]["action"]["enum"])
        self.assertEqual(["setup"], schema["$defs"]["PreparationSource"]["properties"]["stepId"]["enum"])

        legacy = self.prepare(self.a, payload | {"promptVersion": "prep-checklist-v1", "requestId": str(uuid.uuid4())})
        self.assertEqual(200, legacy.status_code, legacy.text)
        self.assertEqual({"tasks": [tin]}, legacy.json()["content"])

    def test_preparation_v2_skips_unknown_cheesecake_action_but_validates_remaining_sources(self):
        crumb = "Crush the biscuits for the cheesecake base."
        tin = "Line a 20 cm springform tin with baking parchment."
        payload = preparation(promptVersion="prep-checklist-v2-bilingual", input={
            "title": "Salted Caramel Cheesecake",
            "ingredients": [{"id": "biscuits", "name": "Digestive biscuits", "amount": "200 g"}],
            "steps": [{"id": "base", "instruction": crumb}, {"id": "tin", "instruction": tin}],
        })
        unrecognized = {"group": "PREPARATION", "action": "CRUSH", "text": crumb, "textZh": "把饼干压碎做蛋糕底。",
                        "ingredientIds": ["biscuits"], "sources": [{"stepId": "base", "quote": crumb}]}
        valid = {"group": "EQUIPMENT", "action": "READY_TOOL", "text": tin, "textZh": "给二十厘米活底模铺上烘焙纸。",
                 "ingredientIds": [], "sources": [{"stepId": "tin", "quote": tin}]}
        for suggested, expected in (([unrecognized, valid], [valid]), ([unrecognized | {"textZh": 0}], [])):
            self.provider = lambda _, tasks=suggested: httpx.Response(200, json=provider_completion({"tasks": tasks}))
            result = self.prepare(self.a, payload | {"requestId": str(uuid.uuid4())})
            self.assertEqual(200, result.status_code, result.text)
            self.assertEqual({"tasks": expected}, result.json()["content"])
        invalid = valid | {"sources": [{"stepId": "tin", "quote": "Invented quote"}]}
        self.provider = lambda _: httpx.Response(200, json=provider_completion({"tasks": [invalid, unrecognized]}))
        result = self.prepare(self.b, payload | {"requestId": str(uuid.uuid4())})
        self.assertEqual((502, {"detail": "AI_INVALID_RESPONSE"}), (result.status_code, result.json()))

    def test_preparation_v2_keeps_valid_mandazi_tasks_when_other_ingredient_references_are_invalid(self):
        mixing = "Mix the flour,cinnamon and sugar in a suitable bowl."
        cutting = "Using a sharp small knife, cut the dough into the desired size setting aside ready for deep frying."
        payload = preparation(promptVersion="prep-checklist-v2", input={
            "title": "Home-made Mandazi",
            "ingredients": [{"id": "ingredient:0", "name": "Self-raising Flour", "amount": "750g"}],
            "steps": [{"id": "mix", "instruction": mixing}, {"id": "cut", "instruction": cutting}],
        })
        bowl = {"group": "EQUIPMENT", "action": "READY_TOOL", "text": "Set out a mixing bowl.",
                "ingredientIds": [], "sources": [{"stepId": "mix", "quote": mixing}]}
        knife = bowl | {"text": "Set out a small sharp knife.", "sources": [{"stepId": "cut", "quote": cutting}]}
        invalid = {"group": "PREPARATION", "action": "CUT", "text": "Cut the dough into pieces.",
                   "ingredientIds": ["dough"], "sources": knife["sources"]}
        tasks = [bowl, knife, invalid, invalid | {"ingredientIds": "ingredient:0"},
                 invalid | {"ingredientIds": ["ingredient:0", "ingredient:0"]}, invalid | {"ingredientIds": []}]
        self.provider = lambda _: httpx.Response(200, json=provider_completion({"tasks": tasks}))
        result = self.prepare(self.a, payload)
        self.assertEqual(200, result.status_code, result.text)
        self.assertEqual({"tasks": [bowl, knife]}, result.json()["content"])
        schema = json.loads(self.requests[0].content)["response_format"]["json_schema"]["schema"]
        self.assertEqual(["ingredient:0"], schema["$defs"]["PreparationTask"]["properties"]["ingredientIds"]["items"]["enum"])

        self.provider = lambda _: httpx.Response(200, json=provider_completion({"tasks": [invalid]}))
        result = self.prepare(self.a, payload | {"requestId": str(uuid.uuid4())})
        self.assertEqual((502, {"detail": "AI_INVALID_RESPONSE"}), (result.status_code, result.json()))
        self.assertEqual(2, len(self.requests))

    def test_preparation_logs_invalid_reply_reason_without_provider_content(self):
        task = {"group": "PREPARATION", "action": "CUT", "text": "Dice three onions",
                "ingredientIds": ["ingredient:0"], "sources": [{"stepId": "cut", "quote": "Dice three onions."}]}
        translated = task | {"textZh": "将三个洋葱切丁。"}
        private_quote = "An unmatched quote from the provider"
        unknown_field = "private_provider_supplied_field"
        private_content = "Unparseable private task content"
        invalid_json = provider_completion({"tasks": []})
        invalid_json["choices"][0]["message"]["content"] = private_content
        invalid_usage = provider_completion({"tasks": [translated]}) | {"usage": {"prompt_tokens": True}}
        wrong_source = translated | {"sources": [{"stepId": "cut", "quote": private_quote}]}
        truncated = provider_completion({"tasks": [translated]})
        truncated["choices"][0]["finish_reason"] = "length"
        cases = [
            ("invalid_format stage=provider_envelope", {"choices": []}),
            ("invalid_format stage=content_json", invalid_json),
            ("invalid_format stage=content_schema field=tasks[2].action",
             provider_completion({"tasks": [translated, translated, translated | {"action": "HEAT"}]})),
            ("invalid_format stage=content_schema field=tasks[0].sources[0].quote", provider_completion({
                "tasks": [translated | {"sources": [{"stepId": "cut", "quote": 1}]}],
            })),
            ("invalid_format stage=content_schema field=tasks[0]",
             provider_completion({"tasks": [translated | {unknown_field: private_content}]})),
            ("invalid_format stage=content_schema field=tasks[0].ingredientIds",
             provider_completion({"tasks": [translated | {"ingredientIds": ["wrong-id"]}]})),
            ("invalid_format stage=usage field=usage.prompt_tokens", invalid_usage),
            ("invalid_translation", provider_completion({"tasks": [task]})),
            ("invalid_translation", provider_completion({"tasks": [task | {"textZh": ["将洋葱切丁。"]}]})),
            ("invalid_source", provider_completion({"tasks": [wrong_source]})),
            ("output_truncated", truncated),
        ]
        model = replace(self.settings.model, user_limit=len(cases), project_limit=len(cases))
        self.client = self.start_client(replace(self.settings, model=model))
        for reason, provider_body in cases:
            with self.subTest(reason=reason):
                self.provider = lambda _, body=provider_body: httpx.Response(200, json=body)
                payload = preparation(promptVersion="prep-checklist-v1-bilingual")
                with self.assertLogs(AI_LOG, level="INFO") as captured:
                    reply = self.prepare(self.a, payload)
                self.assertEqual((502, {"detail": "AI_INVALID_RESPONSE"}), (reply.status_code, reply.json()))
                self.assertEqual(
                    f"ai validation request_id={payload['requestId']} operation=prepareChecklist reason={reason}",
                    captured.records[0].getMessage(),
                )
                logged = "\n".join(captured.output)
                for private_value in (private_quote, unknown_field, private_content):
                    self.assertNotIn(private_value, logged)
        self.assertEqual(len(cases), len(self.requests))

    def test_cooking_and_preparation_share_duplicates_and_both_limits(self):
        self.provider = lambda request: httpx.Response(200, json=completion() if json.loads(request.content)["max_tokens"] == 1024
                                                     else provider_completion({"tasks": []}))
        payload = question()
        self.assertEqual(200, self.ask(self.a, payload).status_code)
        self.assertEqual(409, self.prepare(self.a, preparation(requestId=payload["requestId"])).status_code)
        self.assertEqual(200, self.prepare(self.a).status_code)
        self.assertEqual("AI_USER_LIMIT", self.ask(self.a).json()["detail"])
        self.assertEqual(200, self.prepare(self.b).status_code)
        self.assertEqual("AI_PROJECT_LIMIT", self.ask(self.b).json()["detail"])
        self.assertEqual(3, len(self.requests))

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
            (httpx.Response(401, content=b"private provider detail"), 502, "AI_PROVIDER_AUTH_REJECTED"),
            (httpx.Response(403, json={"code": "AccessDenied", "message": "private provider detail"}), 502, "AI_PROVIDER_REJECTED"),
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

    def test_all_ai_routes_stop_at_cutoff_without_consuming_attempts(self):
        cutoff = self.now + 1
        model = replace(self.settings.model, cutoff_at=cutoff, user_limit=5, project_limit=5)
        self.client = self.start_client(replace(self.settings, model=model))
        routes = (
            (self.ask, {"message": "Toast the bread first.", "proposedAction": None}),
            (self.prepare, {"tasks": []}),
            (self.discover, DISCOVERY_RESULT),
            (self.organize, RECIPE_DRAFT),
        )
        self.now = cutoff - 0.001
        for post, content in routes:
            with self.subTest(route=post.__name__, now=self.now):
                self.provider = lambda _, content=content: httpx.Response(200, json=provider_completion(content))
                response = post(self.a)
                self.assertEqual(200, response.status_code, response.text)

        for now in (cutoff, cutoff + 86400):
            self.now = now
            for post, _ in routes:
                with self.subTest(route=post.__name__, now=now):
                    response = post(self.a)
                    self.assertEqual((503, {"detail": "AI_DISABLED"}), (response.status_code, response.json()))
                    self.assertEqual(401, post({}).status_code)
        self.assertEqual(200, self.client.get("/v1/auth/me", headers=self.a).status_code)
        self.assertEqual(200, self.client.get("/v1/sync/pull", headers=self.a).status_code)
        self.assertEqual(4, len(self.requests))
        with self.client.app.state.store.transaction() as db:
            self.assertEqual(4, db.execute("SELECT COUNT(*) FROM ai_attempts").fetchone()[0])
            counts = [row[0] for row in db.execute("SELECT count FROM limits WHERE bucket LIKE 'ai:%'")]
            self.assertEqual([4, 4], counts)

    def test_cutoff_between_reservation_and_dispatch_releases_only_unsent_attempt(self):
        cutoff = self.now + 1
        model = replace(self.settings.model, cutoff_at=cutoff)
        self.client = self.start_client(replace(self.settings, model=model))
        self.assertEqual(200, self.ask(self.a).status_code)
        store = self.client.app.state.store
        transaction = store.transaction

        @contextmanager
        def cross_cutoff_after_write():
            with transaction() as db:
                yield db
                changed = db.total_changes > 0
            if changed:
                self.now = cutoff

        payload = question()
        with patch.object(store, "transaction", cross_cutoff_after_write):
            response = self.ask(self.a, payload)
        self.assertEqual((503, {"detail": "AI_DISABLED"}), (response.status_code, response.json()))
        self.assertEqual(1, len(self.requests))
        with transaction() as db:
            self.assertEqual(1, db.execute("SELECT COUNT(*) FROM ai_attempts").fetchone()[0])
            counts = [row[0] for row in db.execute("SELECT count FROM limits WHERE bucket LIKE 'ai:%'")]
            self.assertEqual([1, 1], counts)
        self.client = self.start_client(replace(self.settings, model=replace(model, cutoff_at=cutoff + 1)))
        self.assertEqual(200, self.ask(self.a, payload).status_code)
        self.assertEqual("AI_USER_LIMIT", self.ask(self.a).json()["detail"])

    def test_model_environment_is_disabled_by_default_and_rejects_bad_values(self):
        base = {
            "AI_ENABLED": "true", "DASHSCOPE_BASE_URL": "https://workspace-test.cn-beijing.maas.aliyuncs.com/compatible-mode/v1/",
            "DASHSCOPE_API_KEY": "fixture-model-key", "AI_DAILY_LIMIT_PER_USER": "2", "AI_DAILY_LIMIT_GLOBAL": "3",
        }
        valid = base | {"AI_CUTOFF_AT": "2026-12-31T23:59:00+08:00"}
        self.assertIsNone(ModelSettings.environment({}))
        self.assertEqual(1_798_732_740, ModelSettings.environment(valid).cutoff_at)
        self.assertIsNone(ModelSettings.environment(base))
        for field, value in [("AI_ENABLED", "false"), ("AI_DAILY_LIMIT_PER_USER", "0"), ("DASHSCOPE_API_KEY", ""),
                             ("DASHSCOPE_BASE_URL", "https://example.invalid/compatible-mode/v1/")]:
            self.assertIsNone(ModelSettings.environment(valid | {field: value}))
        for overrides in ({}, {"AI_CUTOFF_AT": ""}, {"AI_CUTOFF_AT": "2026-12-31T23:59:00"},
                          {"AI_CUTOFF_AT": "2026-12-31T15:59:00Z"}, {"AI_CUTOFF_AT": "2026-02-30T23:59:00+08:00"}):
            with self.subTest(overrides=overrides), patch.dict("os.environ", base | overrides | {
                "ACCOUNT_DB": str(self.settings.database), "ACCOUNT_CODE_SECRET": self.settings.code_secret,
            }, clear=True):
                self.assertIsNone(Settings.environment().model)
