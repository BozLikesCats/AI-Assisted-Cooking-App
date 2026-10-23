"""Bounded Alpha askCooking gateway. Run behind HTTPS for Android access."""

import asyncio
import hmac
import json
import os
import re
import time
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Annotated, Literal
from urllib.parse import urlsplit

import httpx
from fastapi import FastAPI, HTTPException, Request
from pydantic import BaseModel, ConfigDict, Field, ValidationError, field_validator, model_validator
from rounds import BudgetDenied

ROOT = Path(__file__).resolve().parents[1]
MODEL = "qwen3.8-flash"
BODY_LIMIT = 262_144
OUTPUT_TOKENS = 1024
PROMPT = (ROOT / "contracts/ai/alpha-v1/askCooking.prompt.md").read_text(encoding="utf-8")
Revision = Annotated[int, Field(ge=0, le=2**63 - 1)]
Identifier = Annotated[str, Field(min_length=1, max_length=200)]


class WireModel(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")


class Context(WireModel):
    sourceKey: str | None = None
    sourceVersion: str | None = None
    inputRevision: Revision = 0
    draftRevision: Revision = 0
    previewId: Identifier
    stepId: Identifier
    contextGeneration: Revision = 0


class Ingredient(WireModel):
    name: str
    amount: str


class Step(WireModel):
    id: Identifier
    instruction: str


class Message(WireModel):
    role: Literal["user", "assistant"]
    text: str


class CookingInput(WireModel):
    question: str
    title: str
    rawText: str
    currentInstruction: str
    timerStatus: Literal["WAITING", "ACTIVE", "FINISHED", "CANCELLED"]
    timerIsDemonstration: bool
    timerSeconds: Annotated[int, Field(gt=0, le=2**31 - 1)] | None
    timerRemainingSeconds: Annotated[int, Field(ge=0, le=2**31 - 1)] | None
    startCondition: str | None
    ingredients: list[Ingredient]
    steps: Annotated[list[Step], Field(min_length=1, max_length=100)]
    history: Annotated[list[Message], Field(max_length=6)]

    @model_validator(mode="after")
    def check_snapshot(self):
        # Kotlin limits strings in UTF-16 code units, rather than Python code points.
        if not self.question.strip() or len(self.question.encode("utf-16-le")) // 2 > 1000:
            raise ValueError("Invalid question length")
        if len(self.rawText.encode("utf-16-le")) // 2 > 20_000 or self.timerIsDemonstration:
            raise ValueError("Invalid source or demonstration timer")
        remaining, duration = self.timerRemainingSeconds, self.timerSeconds
        if self.timerStatus == "WAITING":
            if remaining is not None:
                raise ValueError("A waiting timer has no remaining snapshot")
        elif (duration is None or remaining is None or remaining > duration
              or not self.startCondition or not self.startCondition.strip()):
            raise ValueError("Invalid started timer snapshot")
        if self.timerStatus == "FINISHED" and remaining != 0:
            raise ValueError("A finished timer must be zero")
        return self


class CookingRequest(WireModel):
    schemaVersion: Annotated[int, Field(ge=1, le=1)] = 1
    requestId: Identifier
    retryOfRequestId: Identifier | None = None
    operation: Literal["askCooking"]
    promptVersion: Literal["alpha-ask-v1"]
    timeoutMs: Annotated[int, Field(ge=1, le=30_000)] = 30_000
    context: Context
    input: CookingInput

    @model_validator(mode="after")
    def check_step(self):
        steps = self.input.steps
        if len({s.id for s in steps}) != len(steps):
            raise ValueError("Duplicate steps")
        current = [s for s in steps if s.id == self.context.stepId]
        if len(current) != 1 or current[0].instruction != self.input.currentInstruction:
            raise ValueError("Current step mismatch")
        return self


class Answer(WireModel):
    message: str
    proposedAction: None

    @field_validator("message")
    @classmethod
    def check_message(cls, value):
        if not value.strip() or len(value.encode("utf-16-le")) // 2 > 8000:
            raise ValueError("Invalid answer length")
        return value


class Usage(WireModel):
    inputTokens: Revision | None = None
    outputTokens: Revision | None = None


def strict_json(data):
    def pairs(items):
        result = {}
        for key, value in items:
            if key in result:
                raise ValueError("Duplicate JSON key")
            result[key] = value
        return result

    def reject_constant(_):
        raise ValueError("Non-JSON numeric constant")

    if isinstance(data, bytes):
        data = data.decode("utf-8", errors="strict")
    return json.loads(data, object_pairs_hook=pairs, parse_constant=reject_constant)


def provider_endpoint(base_url):
    url = urlsplit(base_url)
    host = url.hostname or ""
    if (url.scheme != "https" or url.username is not None or url.password is not None
            or url.port not in (None, 443) or url.query or url.fragment
            or url.path.rstrip("/") != "/compatible-mode/v1"
            or not (host == "dashscope.aliyuncs.com"
                    or re.fullmatch(r"[a-z0-9-]+\.cn-beijing\.maas\.aliyuncs\.com", host))):
        raise ValueError("Use the Beijing Model Studio Base URL without credentials")
    return base_url.rstrip("/") + "/chat/completions"


def read_setting(name):
    """Read just the named setting; do not enumerate or print credentials."""
    value = os.environ.get(name)
    if value or os.name != "nt":
        return value or ""
    import winreg
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, "Environment") as key:
            return winreg.QueryValueEx(key, name)[0]
    except FileNotFoundError:
        return ""


def response_envelope(payload, request):
    choices = payload["choices"]
    if not isinstance(choices, list) or len(choices) != 1:
        raise ValueError("Expected one completion")
    choice = choices[0]
    message = choice["message"]
    if (choice["finish_reason"] != "stop" or message.get("refusal")
            or message.get("tool_calls") or message.get("function_call")):
        raise ValueError("Incomplete, refused or action-bearing generation")
    answer = Answer.model_validate(strict_json(message["content"]))
    model = payload["model"]
    if not isinstance(model, str) or not model.strip() or len(model) > 200:
        raise ValueError("Missing actual model identity")
    usage = payload.get("usage")
    result = {name: getattr(request, name) for name in
              ("schemaVersion", "requestId", "operation", "promptVersion")}
    result.update(context=request.context.model_dump(), model=model, finishReason="stop",
                  content=answer.model_dump())
    if usage is not None:
        result["usage"] = Usage(inputTokens=usage.get("prompt_tokens"),
                                outputTokens=usage.get("completion_tokens")).model_dump()
    return result


def create_app(*, api_key, base_url, access_token, attempt_file=None, transport=None,
               ledger=None, round_id=None, offline_evidence=None):
    endpoint = provider_endpoint(base_url)
    if (not api_key or api_key != api_key.strip() or "\n" in api_key or "\r" in api_key
            or len(access_token) < 16 or access_token == api_key):
        raise ValueError("Configure a provider key and a separate gateway access token")
    attempt_file = Path(attempt_file) if attempt_file is not None else None
    if sum((attempt_file is not None, ledger is not None, offline_evidence is not None)) > 1:
        raise ValueError("Select one explicit gateway mode")
    if offline_evidence is not None:
        if not isinstance(transport, httpx.MockTransport):
            raise ValueError("Offline gateway requires MockTransport; real network is forbidden")
        offline_evidence = Path(offline_evidence)
        offline_evidence.mkdir(parents=True, exist_ok=True)

    @asynccontextmanager
    async def lifespan(app):
        app.state.ledger_ready = False
        if ledger is not None:
            try:
                ledger.startup(round_id)
                app.state.ledger_ready = True
            except BudgetDenied:
                pass  # Health remains available; every live request fails closed.
        async with httpx.AsyncClient(transport=transport or httpx.AsyncHTTPTransport(retries=0),
                                     follow_redirects=False, trust_env=False, timeout=25) as client:
            app.state.provider = client
            yield

    app = FastAPI(lifespan=lifespan, docs_url=None, redoc_url=None, openapi_url=None)

    @app.get("/health")
    async def health():
        if attempt_file is not None:
            return {"status": "ok", "operation": "askCooking", "liveAttemptUsed": attempt_file.exists()}
        return {"status": "ok", "operation": "askCooking",
                "mode": ("offline-no-model" if offline_evidence is not None else
                         "controlled-live" if ledger is not None else "closed-no-model"),
                "ledgerReady": app.state.ledger_ready}

    @app.post("/v1/ai/askCooking")
    async def ask(request: Request):
        supplied = request.headers.get("authorization", "").encode("utf-8")
        if not hmac.compare_digest(supplied, ("Bearer " + access_token).encode("utf-8")):
            raise HTTPException(401, "Gateway access denied")
        if request.headers.get("content-type", "").split(";")[0].strip().lower() != "application/json":
            raise HTTPException(415, "Use application/json")
        try:
            async with asyncio.timeout(5):
                body = bytearray()
                async for chunk in request.stream():
                    body.extend(chunk)
                    if len(body) > BODY_LIMIT:
                        raise HTTPException(413, "Request exceeds size limit")
            data = CookingRequest.model_validate(strict_json(bytes(body)))
            remaining_ms = int(request.headers.get("x-timeout-ms", str(data.timeoutMs)))
            timeout = min(25.0, data.timeoutMs / 1000, remaining_ms / 1000)
            if timeout <= 0:
                raise ValueError("Expired request")
        except TimeoutError:
            raise HTTPException(408, "Request upload timed out") from None
        except (ValueError, UnicodeError, ValidationError, RecursionError):
            raise HTTPException(422, "Invalid Alpha cooking request") from None

        try:
            if ledger is not None:
                if not app.state.ledger_ready:
                    raise BudgetDenied("Ledger startup check failed; live calls disabled")
                ledger.reserve(round_id, data)
            elif attempt_file is not None:
                # Preserve the original single-attempt smoke runner and its spent marker.
                attempt_file.parent.mkdir(parents=True, exist_ok=True)
                with attempt_file.open("x", encoding="utf-8") as marker:
                    json.dump({"requestId": data.requestId, "model": MODEL,
                               "reservedUtc": datetime.now(timezone.utc).isoformat()}, marker)
                    marker.flush()
                    os.fsync(marker.fileno())
            elif offline_evidence is None:
                raise BudgetDenied("No authorized round; live calls disabled")
        except BudgetDenied as error:
            raise HTTPException(503 if ledger is not None and ledger.faulted else 429, str(error)) from None
        except FileExistsError:
            raise HTTPException(429, "Authorized live attempt already reserved; no retry") from None
        except OSError:
            raise HTTPException(503, "Cannot reserve the authorized attempt") from None

        started = time.monotonic()
        outcome, result = "INTERRUPTED", None
        try:
            async with asyncio.timeout(timeout):
                async with app.state.provider.stream("POST", endpoint, headers={
                    "Authorization": "Bearer " + api_key,
                    "Accept": "application/json",
                }, json={
                    "model": MODEL, "enable_thinking": False, "stream": False,
                    "max_tokens": OUTPUT_TOKENS, "response_format": {"type": "json_object"},
                    "messages": [{"role": "system", "content": PROMPT},
                                 {"role": "user", "content": json.dumps(data.input.model_dump(), ensure_ascii=False)}],
                }, timeout=timeout) as response:
                    if response.status_code != 200:
                        status = response.status_code if response.status_code in (401, 403, 429) else 502
                        raise HTTPException(status, "Model service rejected the request; no retry")
                    raw = bytearray()
                    async for chunk in response.aiter_bytes():
                        raw.extend(chunk)
                        if len(raw) > BODY_LIMIT:
                            raise HTTPException(502, "Model response exceeds size limit")
                result = response_envelope(strict_json(bytes(raw)), data)
                if ledger is not None and await request.is_disconnected():
                    raise HTTPException(499, "Client disconnected; local review required")
                if ledger is not None and (result["model"] != MODEL or
                        (result.get("usage", {}).get("outputTokens") or 0) > OUTPUT_TOKENS):
                    raise ValueError("Unexpected model or output usage")
                outcome = "SUCCEEDED"
                return result
        except HTTPException as error:
            outcome = "HTTP_" + str(error.status_code)
            raise
        except (TimeoutError, httpx.TimeoutException):
            outcome = "TIMEOUT"
            raise HTTPException(504, "Model request timed out; usage may have occurred; no retry") from None
        except httpx.HTTPError:
            outcome = "CONNECTION_FAILED"
            raise HTTPException(502, "Model connection failed; no retry") from None
        except (ValueError, TypeError, KeyError, AttributeError, RecursionError):
            outcome = "INVALID_RESPONSE"
            raise HTTPException(502, "Model response failed Alpha validation; no retry") from None
        except asyncio.CancelledError:
            outcome = "CANCELLED_OR_DISCONNECTED"
            raise
        except Exception:
            outcome = "INTERNAL_FAILURE"
            raise HTTPException(503, "Gateway stopped; local review required") from None
        finally:
            elapsed = round((time.monotonic() - started) * 1000)
            if ledger is not None:
                try:
                    ledger.finish(round_id, data.requestId, outcome, elapsed, result)
                except BudgetDenied:
                    app.state.ledger_ready = False
                    raise HTTPException(503, "Result could not be safely recorded; live calls disabled") from None
            if offline_evidence is not None:
                # Generated filenames prevent untrusted request IDs from selecting a path.
                import uuid
                record = {"mode": "offline-no-model", "createdUtc": datetime.now(timezone.utc).isoformat(),
                          "request": data.model_dump(), "response": result, "outcome": outcome,
                          "serverElapsedMs": elapsed, "realModelCalls": 0}
                try:
                    (offline_evidence / (uuid.uuid4().hex + ".json")).write_text(
                        json.dumps(record, ensure_ascii=False, indent=2), encoding="utf-8")
                except OSError:
                    raise HTTPException(503, "Offline evidence could not be recorded") from None

    return app


if __name__ == "__main__":
    raise SystemExit("Live calls are disabled by default. Use control.py; smoke_once.py keeps the original one-call limit.")
