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
from test_model_api import completion

EMAILS = ("alice@example.com", "bob@example.com")
PASSWORD = "phase one fixture"


def start(port):
    def provider(request):
        if (str(request.url) != endpoint or request.headers.get("Authorization") != "Bearer offline-fixture"
                or request.method != "POST"):
            return httpx.Response(400)
        body = json.loads(request.content)
        current = json.loads(body["messages"][1]["content"])["currentInstruction"]
        return httpx.Response(200, json=completion(f"Offline model: {current}"))

    with tempfile.TemporaryDirectory(prefix="group26-ai-") as directory:
        endpoint = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"
        settings = Settings(Path(directory) / "test.sqlite3", "fixture-code-secret-" * 3,
                            model=ModelSettings(endpoint, "offline-fixture", 1, 2))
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
        uvicorn.run(app, host="127.0.0.1", port=port)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=18028)
    start(parser.parse_args().port)
