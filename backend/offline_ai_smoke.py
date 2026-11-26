"""Run the real account/AI routes with temporary data and an offline provider for Android tests."""
import argparse
import json
from pathlib import Path
import tempfile

from fastapi.testclient import TestClient
import httpx
import uvicorn

from model_api import ModelSettings
from service import Settings, create_app
from test_model_api import organized_step, provider_completion

EMAILS = ("alice@example.com", "bob@example.com", "steps-alice@example.com", "steps-bob@example.com")
PASSWORD = "phase one fixture"
EDITED_CASSEROLE_STEP = "Preheat the oven to 350° F and set out the baking pan."


def organized_fixture(payload):
    if payload["title"] not in {"Teriyaki Chicken Casserole", "Rigatoni with fennel sausage sauce"}:
        return httpx.Response(400)
    lines = [line for line in payload["paragraphs"] if line["text"].strip()]
    if not lines:
        return httpx.Response(400)
    steps = [organized_step(line["text"].strip(), line["id"], line["text"].strip()) for line in lines]
    if payload["title"] == "Teriyaki Chicken Casserole":
        if not steps[0]["quote"]["text"].startswith("Preheat oven to 350° F."):
            return httpx.Response(400)
        steps[0]["instruction"] = "Preheat the oven to 350° F and spray the baking pan."
    else:
        pasta = next((step for step in steps if "cook for 12-14 minutes" in step["quote"]["text"]), None)
        if pasta is None:
            return httpx.Response(400)
        pasta.update(minSeconds=720, maxSeconds=840, durationEvidence="EXPLICIT")
    return httpx.Response(200, json=provider_completion({"steps": steps, "checks": ["Compare the draft with the full source."]}))


def discovery_fixture_schema(draft, prompt, priority=(), exclusions=()):
    if '"flavors"' in prompt:
        draft["flavors"] = []
    if '"priorityIngredients"' in prompt:
        draft["priorityIngredients"] = list(priority)
        draft["excludedIngredients"] = list(exclusions)
    return draft


def start(port):
    def provider(request):
        if (str(request.url) != endpoint or request.headers.get("Authorization") != "Bearer offline-fixture"
                or request.method != "POST"):
            return httpx.Response(400)
        body = json.loads(request.content)
        payload = json.loads(body["messages"][1]["content"])
        if "question" in payload:
            answer = {"message": f"Offline model: {payload['currentInstruction']}", "proposedAction": None}
            if '"memoryQuotes"' in body["messages"][0]["content"]:
                answer["memoryQuotes"] = []
            return httpx.Response(200, json=provider_completion(answer))
        if "description" in payload:
            text = "I have tomatoes and garlic. Italian, within twenty minutes."
            with_conditions = text + " Use garlic first, without onion."
            if payload in ({"description": text}, {"description": with_conditions}):
                draft = {"ingredients": [{"name": "tomatoes", "quote": "I have tomatoes"},
                                         {"name": "garlic", "quote": "and garlic"}],
                         "timeLimit": {"minutes": 20, "inclusive": True, "quote": "within twenty minutes"},
                         "cuisine": {"name": "Italian", "quote": "Italian"}, "unapplied": []}
            elif payload == {"description": "tomato and garlic"}:
                draft = {"ingredients": [{"name": "tomato", "quote": "tomato"}, {"name": "garlic", "quote": "garlic"}],
                         "timeLimit": None, "cuisine": None, "unapplied": []}
            else:
                return httpx.Response(400)
            priority, exclusions = (), ()
            if payload == {"description": with_conditions}:
                priority = ({"name": "garlic", "quote": "Use garlic first"},)
                exclusions = ({"name": "onion", "quote": "without onion"},)
            return httpx.Response(200, json=provider_completion(
                discovery_fixture_schema(draft, body["messages"][0]["content"], priority, exclusions)))
        if body["max_tokens"] != 4096:
            return httpx.Response(400)
        if "paragraphs" in payload:
            return organized_fixture(payload)
        if payload["title"] == "Phase two personal soup":
            if (payload["ingredients"] != [{"id": "ingredient:0", "name": "Onion", "amount": "3"}]
                    or payload["steps"] != [{"id": "cut", "instruction": "Dice three onions."}]):
                return httpx.Response(400)
            tasks = [{"group": "PREPARATION", "action": "CUT", "text": "Dice three onions for prep",
                      "ingredientIds": ["ingredient:0"], "sources": [{"stepId": "cut", "quote": "Dice three onions."}]}]
        elif payload["title"] == "Garden tomato soup":
            step = payload["steps"][0]
            tasks = [{"group": "EQUIPMENT", "action": "READY_TOOL", "text": "Set out a pan for prep",
                      "ingredientIds": [], "sources": [{"stepId": step["id"], "quote": "in a pan"}]}]
        elif payload["title"] == "Teriyaki Chicken Casserole":
            step = payload["steps"][0]
            if step["instruction"] != EDITED_CASSEROLE_STEP:
                return httpx.Response(400)
            tasks = [{"group": "EQUIPMENT", "action": "READY_TOOL", "text": "Set out the baking pan",
                      "ingredientIds": [], "sources": [{"stepId": step["id"], "quote": "set out the baking pan"}]}]
        else:
            return httpx.Response(400)
        return httpx.Response(200, json=provider_completion({"tasks": tasks}))

    with tempfile.TemporaryDirectory(prefix="group26-ai-") as directory:
        endpoint = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"
        settings = Settings(Path(directory) / "test.sqlite3", "fixture-code-secret-" * 3,
                            model=ModelSettings(endpoint, "offline-fixture", 3, 10))
        mail = {}
        app = create_app(settings, lambda email, code, _: mail.update({email: code}),
                         model_transport=httpx.MockTransport(provider))
        with TestClient(app) as client:
            for email in EMAILS:
                challenge = client.post("/v1/auth/code", json={"email": email, "purpose": "register"})
                challenge.raise_for_status()
                created = client.post("/v1/auth/register", json={"email": email, "password": PASSWORD,
                    "challengeId": challenge.json()["challengeId"], "code": mail[email]})
                created.raise_for_status()
        # Keep the adb reverse connection alive while the test traverses several screens.
        uvicorn.run(app, host="127.0.0.1", port=port, timeout_keep_alive=60)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=18028)
    start(parser.parse_args().port)
