"""Account, personal-data and authenticated cooking-question service."""
from contextlib import asynccontextmanager, contextmanager
from dataclasses import dataclass
from datetime import date
from email.message import EmailMessage
from pathlib import Path
import hashlib
import hmac
import json
import logging
import os
import re
import secrets
import smtplib
import sqlite3
import ssl
import time
import uuid

from fastapi import FastAPI, Depends, Header, HTTPException, Request
from fastapi.responses import JSONResponse
from fastapi.exceptions import RequestValidationError
from starlette.concurrency import run_in_threadpool
from pydantic import BaseModel, ConfigDict, Field, field_validator
from email_validator import validate_email, EmailNotValidError
from pwdlib import PasswordHash

from model_api import (AI_PATH, AI_REQUEST_LIMIT, DISCOVERY_PATH, PREPARATION_PATH, RECIPE_STEPS_PATH,
                       VISION_REQUEST_LIMIT, VISION_VERSIONS,
                       INGREDIENT_VOICE_PATH, IngredientVoiceRequest, ingredient_voice_content,
                       CookingRequest, DiscoveryRequest, ModelFailure, ModelSettings, ModelStudio,
                       PreparationRequest, RecipeStepsRequest, cooking_content, discovery_content,
                       model_reply, preparation_content, recipe_steps_content)

PASSWORDS = PasswordHash.recommended()
DUMMY_HASH = PASSWORDS.hash("A dummy password for timing parity")
SESSION_SECONDS = 30 * 24 * 3600
DAY_SECONDS = 24 * 3600
BEIJING_OFFSET = 8 * 3600
AI_STATUS_PATH = "/v1/ai/status"
AI_LOG = logging.getLogger("uvicorn.error.group26.ai")


@dataclass(frozen=True)
class Settings:
    database: Path
    code_secret: str
    smtp_host: str = "smtp.gmail.com"
    smtp_port: int = 587
    smtp_user: str = ""
    smtp_password: str = ""
    smtp_from: str = ""
    model: ModelSettings | None = None

    @classmethod
    def environment(cls):
        secret = os.environ.get("ACCOUNT_CODE_SECRET", "")
        if len(secret) < 32:
            raise RuntimeError("Set ACCOUNT_CODE_SECRET to at least 32 random characters")
        return cls(Path(os.environ.get("ACCOUNT_DB", ".local/accounts.sqlite3")), secret,
                   os.environ.get("SMTP_HOST", "smtp.gmail.com"), int(os.environ.get("SMTP_PORT", "587")),
                   os.environ.get("SMTP_USER", ""), os.environ.get("SMTP_PASSWORD", ""),
                   os.environ.get("SMTP_FROM", ""), ModelSettings.environment(os.environ))


def send_mail(settings, recipient, code, purpose):
    if not all((settings.smtp_user, settings.smtp_password, settings.smtp_from)):
        raise RuntimeError("SMTP is not configured")
    message = EmailMessage()
    message["From"] = settings.smtp_from
    message["To"] = recipient
    message["Subject"] = "AI-Assisted Cooking verification code"
    label = "create your account" if purpose == "register" else "reset your password"
    message.set_content(f"Your code to {label} is {code}. It expires in 10 minutes.\n"
                        "If you did not request this, ignore this email. Do not share the code.")
    context = ssl.create_default_context()
    if settings.smtp_port == 465:
        connection = smtplib.SMTP_SSL(settings.smtp_host, settings.smtp_port, timeout=15, context=context)
    else:
        connection = smtplib.SMTP(settings.smtp_host, settings.smtp_port, timeout=15)
    with connection as client:
        if settings.smtp_port != 465:
            client.starttls(context=context)
        client.login(settings.smtp_user, settings.smtp_password)
        client.send_message(message)


class Store:
    def __init__(self, path):
        self.path = Path(path)
        self.path.parent.mkdir(parents=True, exist_ok=True)
        with self.transaction() as db:
            if db.execute("PRAGMA user_version").fetchone()[0] > 2:
                raise RuntimeError("Unsupported account database schema")
            # executescript commits the surrounding transaction before starting the script.
            # Start a new transaction in the script so creation and migration are atomic.
            db.executescript("""
            BEGIN IMMEDIATE;
            CREATE TABLE IF NOT EXISTS users(id TEXT PRIMARY KEY, email TEXT NOT NULL UNIQUE, password TEXT NOT NULL);
            CREATE TABLE IF NOT EXISTS sessions(hash TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id), expires INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS codes(id TEXT PRIMARY KEY, email TEXT NOT NULL, purpose TEXT NOT NULL,
                hash TEXT NOT NULL, expires INTEGER NOT NULL, attempts INTEGER NOT NULL DEFAULT 0, used INTEGER NOT NULL DEFAULT 0);
            CREATE TABLE IF NOT EXISTS limits(bucket TEXT PRIMARY KEY, start INTEGER NOT NULL, count INTEGER NOT NULL);
            CREATE TABLE IF NOT EXISTS ai_attempts(user_id TEXT NOT NULL REFERENCES users(id), request_id TEXT NOT NULL,
                started INTEGER NOT NULL, PRIMARY KEY(user_id,request_id));
            CREATE INDEX IF NOT EXISTS ai_attempts_started ON ai_attempts(started);
            CREATE TABLE IF NOT EXISTS records(user_id TEXT NOT NULL REFERENCES users(id), kind TEXT NOT NULL, id TEXT NOT NULL,
                payload TEXT, version INTEGER NOT NULL, PRIMARY KEY(user_id,kind,id));
            CREATE TABLE IF NOT EXISTS changes(version INTEGER PRIMARY KEY AUTOINCREMENT, user_id TEXT NOT NULL,
                kind TEXT NOT NULL, id TEXT NOT NULL, payload TEXT);
            CREATE INDEX IF NOT EXISTS changes_user ON changes(user_id,version);
            CREATE TABLE IF NOT EXISTS operations(user_id TEXT NOT NULL, id TEXT NOT NULL, fingerprint TEXT NOT NULL,
                version INTEGER NOT NULL, PRIMARY KEY(user_id,id));
            """)
            if "name_key" not in {r["name"] for r in db.execute("PRAGMA table_info(records)")}:
                db.execute("ALTER TABLE records ADD COLUMN name_key TEXT")
            db.execute("CREATE UNIQUE INDEX IF NOT EXISTS personal_recipe_names ON records(user_id,name_key) WHERE kind='personal_recipe' AND payload IS NOT NULL")
            db.execute("PRAGMA user_version=2")

    @contextmanager
    def transaction(self):
        db = sqlite3.connect(self.path, timeout=10, isolation_level=None)
        db.row_factory = sqlite3.Row
        db.execute("PRAGMA foreign_keys=ON")
        try:
            db.execute("BEGIN IMMEDIATE")
            yield db
            db.commit()
        except BaseException:
            db.rollback()
            raise
        finally:
            db.close()

    def limit(self, bucket, maximum, window, now):
        with self.transaction() as db:
            row = db.execute("SELECT * FROM limits WHERE bucket=?", (bucket,)).fetchone()
            start, count = (now, 0) if row is None or now >= row["start"] + window else (row["start"], row["count"])
            if count >= maximum:
                raise HTTPException(429, "RATE_LIMITED", headers={"Retry-After": str(start + window - now)})
            db.execute("INSERT OR REPLACE INTO limits VALUES(?,?,?)", (bucket, start, count + 1))


class Wire(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)


class EmailInput(Wire):
    email: str = Field(max_length=254)

    @field_validator("email")
    @classmethod
    def normalize(cls, value):
        try:
            return validate_email(value.strip(), check_deliverability=False).normalized.casefold()
        except EmailNotValidError:
            raise ValueError("INVALID_EMAIL")


class CodeInput(EmailInput):
    purpose: str = Field(pattern="^(register|reset_password)$")


class LoginInput(EmailInput):
    password: str = Field(min_length=1, max_length=128)


class VerifiedInput(LoginInput):
    password: str = Field(min_length=8, max_length=20)
    challengeId: str = Field(min_length=1, max_length=64)
    code: str = Field(pattern="^[0-9]{6}$")


def normalized_name(value):
    return re.sub(r"\s+", " ", value.strip()).translate(str.maketrans("ABCDEFGHIJKLMNOPQRSTUVWXYZ", "abcdefghijklmnopqrstuvwxyz"))


def recipe_signature(recipe):
    def clean(value):
        return re.sub(r"\s+", " ", value.strip())
    ingredients = sorted((clean(row["name"]), clean(row["amount"])) for row in recipe["ingredients"])
    steps = [(clean(row["instruction"]), row.get("timerSeconds"), clean(row.get("startCondition") or ""),
              clean(row.get("heatSetting") or ""), clean(row.get("completionCue") or "")) for row in recipe["steps"]]
    return ingredients, steps


def validate_personal(payload, record_id):
    def need(condition):
        if not condition:
            raise ValueError("Invalid personal recipe")
    try:
        need(set(payload) == {"schemaVersion", "recipeSnapshotJson", "originalSnapshotJson", "contentVersion", "createdAt", "updatedAt"})
        need(type(payload["schemaVersion"]) is int and payload["schemaVersion"] == 1)
        need(isinstance(payload["contentVersion"], str) and payload["contentVersion"].strip())
        need(all(type(payload[k]) is int and 0 <= payload[k] <= 9223372036854775807 for k in ("createdAt", "updatedAt")))
        recipe = json.loads(payload["recipeSnapshotJson"])
        original = json.loads(payload["originalSnapshotJson"])
        need(recipe["id"] == record_id and record_id.startswith("personal-"))
        need(original["id"] and not original["id"].startswith("personal-"))
        need(normalized_name(recipe["title"]))
        for snapshot in (recipe, original):
            need(isinstance(snapshot["ingredients"], list) and isinstance(snapshot["steps"], list) and snapshot["steps"])
            for row in snapshot["ingredients"]:
                need(isinstance(row["name"], str) and row["name"].strip() and isinstance(row["amount"], str))
            step_ids = [row["id"] for row in snapshot["steps"]]
            need(all(isinstance(s, str) and s for s in step_ids) and len(set(step_ids)) == len(step_ids))
            for row in snapshot["steps"]:
                need(isinstance(row["instruction"], str) and row["instruction"].strip())
                need(all(row.get(key) is None or isinstance(row[key], str) for key in ("heatSetting", "completionCue")))
                seconds = row.get("timerSeconds")
                need(seconds is None or (type(seconds) is int and 0 < seconds <= 2147483647 and isinstance(row.get("startCondition"), str) and row["startCondition"].strip()))
        ingredient_ids = [r["id"] for r in recipe["ingredients"]]
        need(all(isinstance(i, str) and i for i in ingredient_ids) and len(set(ingredient_ids)) == len(ingredient_ids))
        need(recipe_signature(recipe) != recipe_signature(original))
        return normalized_name(recipe["title"])
    except (AssertionError, KeyError, TypeError, ValueError, AttributeError):
        raise HTTPException(422, "INVALID_PERSONAL_RECIPE") from None


def validate_meal_plan(record_id, payload):
    try:
        slot = re.fullmatch(r"([0-9]{4}-[0-9]{2}-[0-9]{2}):(BREAKFAST|LUNCH|DINNER)", record_id)
        if slot is None:
            raise ValueError
        date.fromisoformat(slot[1])
        if payload is None:
            return
        if set(payload) != {"recipeSnapshotJson"}:
            raise ValueError
        recipe = json.loads(payload["recipeSnapshotJson"])
        if not all(isinstance(recipe.get(key), str) and recipe[key].strip() for key in ("id", "title")):
            raise ValueError
        ingredients = recipe["ingredients"]
        if (not isinstance(ingredients, list)
                or not all(isinstance(row.get("name"), str) and isinstance(row.get("amount", ""), str) for row in ingredients)
                or not any(row["name"].strip() for row in ingredients)):
            raise ValueError
    except (ValueError, KeyError, TypeError, AttributeError, RecursionError):
        raise HTTPException(422, "INVALID_MEAL_PLAN_SLOT") from None


HISTORY_TIME_FIELDS = {
    "recipe_browse_history": ("lastViewedAtEpochMillis",),
    "recipe_cooking_history": ("lastStartedAt", "lastCompletedAt"),
}


class Operation(Wire):
    operationId: str = Field(min_length=1, max_length=100)
    kind: str = Field(pattern="^(favorite|preferences|shopping_entry|shopping_group|personal_recipe|meal_plan_slot|recipe_browse_history|recipe_cooking_history|ingredient_search_template|recipe_recommendation_feedback)$")
    recordId: str = Field(min_length=1, max_length=1024)
    payload: dict | None
    insertOnly: bool = False

    def validate_payload(self):
        p = self.payload
        if self.kind == "recipe_recommendation_feedback":
            if not self.recordId.strip() or p is None or set(p) != {"lessRecommended"} or type(p["lessRecommended"]) is not bool:
                raise HTTPException(422, "INVALID_RECOMMENDATION_FEEDBACK")
            return
        if self.kind == "ingredient_search_template":
            if not self.recordId.strip() or p is not None and not valid_search_template(self.recordId, p):
                raise HTTPException(422, "INVALID_SEARCH_TEMPLATE")
            return
        history_fields = HISTORY_TIME_FIELDS.get(self.kind)
        if history_fields:
            if (not isinstance(p, dict) or set(p) != set(history_fields)
                    or any(type(p[field]) is not int or not 0 <= p[field] <= 253402300799999 for field in history_fields)
                    or not any(p.values())):
                detail = "INVALID_BROWSE_HISTORY" if self.kind == "recipe_browse_history" else "INVALID_COOKING_HISTORY"
                raise HTTPException(422, detail)
            return
        if p is None:
            if self.kind == "meal_plan_slot":
                validate_meal_plan(self.recordId, p)
            return
        encoded = json.dumps(p, ensure_ascii=False)
        if len(encoded.encode()) > 524288:
            raise HTTPException(413, "RECORD_TOO_LARGE")
        if self.kind == "meal_plan_slot":
            validate_meal_plan(self.recordId, p)
            return
        def string(key, nullable=False):
            return (p.get(key) is None and nullable) or isinstance(p.get(key), str)
        def integer(key):
            return type(p.get(key)) is int and 0 <= p[key] <= 9223372036854775807
        valid = False
        if self.kind == "personal_recipe":
            validate_personal(p, self.recordId)
            return
        if self.kind == "favorite":
            try:
                snapshot = json.loads(p["recipeSnapshotJson"])
                valid = (set(p) == {"recipeSnapshotJson", "savedAtEpochMillis"} and integer("savedAtEpochMillis")
                         and snapshot["id"] == self.recordId and bool(snapshot["title"].strip())
                         and (snapshot.get("rawInstructions") or snapshot.get("steps")))
            except (ValueError, KeyError, TypeError, AttributeError):
                pass
        elif self.kind == "preferences":
            lists = {"flavors", "diets", "cuisines", "requiredIngredients", "excludedIngredients", "specialRequirements", "difficulties"}
            requirements = {"VEGETARIAN", "VEGAN", "PESCATARIAN", "HALAL_FRIENDLY", "KOSHER_FRIENDLY", "JAIN_DIET",
                            "DAIRY_FREE", "NO_ADDED_SUGAR", "HAS_PROTEIN_SOURCE", "NO_PROCESSED_MEAT", "ALCOHOL_FREE"}
            valid = (self.recordId == "settings" and set(p) == lists | {"time", "defaultCategory", "defaultArea"}
                     and string("time") and string("defaultCategory", True) and string("defaultArea", True)
                     and all(isinstance(p[k], list) and len(p[k]) <= 200 and all(isinstance(v, str) and len(v) <= 200 for v in p[k]) for k in lists)
                     and set(p["specialRequirements"]) <= requirements)
        elif self.kind == "shopping_entry":
            valid = (set(p) == {"id", "name", "amount", "recipeId", "recipeTitle", "originalName", "originalAmount", "addedAt"}
                     and p.get("id") == self.recordId and all(string(k) for k in ("id", "name", "amount", "originalName", "originalAmount"))
                     and bool(p["name"].strip()) and string("recipeId", True) and string("recipeTitle", True) and integer("addedAt"))
        elif self.kind == "shopping_group":
            valid = set(p) == {"purchased", "addedAt"} and type(p.get("purchased")) is bool and integer("addedAt")
        if not valid:
            raise HTTPException(422, "INVALID_RECORD")


def valid_search_template(record_id, data):
    def text(value, limit):
        return (isinstance(value, str) and bool(value.strip())
                and len(value.encode("utf-16-le", errors="surrogatepass")) // 2 <= limit)

    if set(data) != {"id", "name", "minutes", "inclusive", "cuisine", "flavors", "excludedIngredients"}:
        return False
    name, minutes, cuisine = data["name"], data["minutes"], data["cuisine"]
    flavors, exclusions = data["flavors"], data["excludedIngredients"]
    return (data["id"] == record_id and text(record_id, 1024) and text(name, 60) and name == name.strip()
            and (minutes is None or type(minutes) is int and 1 <= minutes <= 1440)
            and type(data["inclusive"]) is bool and (cuisine is None or text(cuisine, 40))
            and isinstance(flavors, list) and len(flavors) <= 4
            and all(isinstance(value, str) and value in {"Sweet", "Salty", "Sour", "Spicy"} for value in flavors)
            and isinstance(exclusions, list) and len(exclusions) <= 12 and all(text(value, 40) for value in exclusions)
            and bool(minutes or cuisine or flavors or exclusions))


class PushInput(Wire):
    operations: list[Operation] = Field(max_length=100)


def digest(value):
    return hashlib.sha256(value.encode()).hexdigest()


def create_app(settings=None, mailer=None, clock=time.time, *, model_transport=None):
    settings = settings or Settings.environment()
    store = Store(settings.database)
    mailer = mailer or (lambda recipient, code, purpose: send_mail(settings, recipient, code, purpose))
    @asynccontextmanager
    async def lifespan(app):
        model = ModelStudio(settings.model, model_transport) if settings.model is not None else None
        app.state.model = model
        # ponytail: Keep the result for this service process so a restart or new credentials require fresh evidence.
        app.state.ai_verification = None
        try:
            yield
        finally:
            if model is not None:
                await model.close()

    app = FastAPI(title="Group 26 accounts", docs_url=None, redoc_url=None, openapi_url=None, lifespan=lifespan)
    app.state.model = None
    app.state.ai_verification = None
    app.state.store = store

    @app.exception_handler(RequestValidationError)
    async def invalid_input(request, error):
        # Pydantic's default error payload can echo submitted passwords.
        return JSONResponse({"detail": "INVALID_INPUT"}, status_code=422)

    @app.exception_handler(HTTPException)
    async def http_error(request, error):
        body = error.detail if isinstance(error.detail, dict) else {"detail": error.detail}
        return JSONResponse(body, status_code=error.status_code, headers=error.headers)

    @app.middleware("http")
    async def bounds(request, call_next):
        if request.method == "POST":
            ai_paths = {AI_PATH, PREPARATION_PATH, DISCOVERY_PATH, RECIPE_STEPS_PATH, INGREDIENT_VOICE_PATH}
            path = request.url.path.rstrip("/")
            limit = VISION_REQUEST_LIMIT if path == AI_PATH else AI_REQUEST_LIMIT if path in ai_paths else 2 * 1024 * 1024
            data = bytearray()
            async for chunk in request.stream():
                if len(data) + len(chunk) > limit:
                    return JSONResponse({"detail": "REQUEST_TOO_LARGE"}, 413, headers={"Cache-Control": "no-store"})
                data.extend(chunk)
            if path == AI_PATH and len(data) > AI_REQUEST_LIMIT:
                try:
                    root = json.loads(data)
                    vision = isinstance(root, dict) and root.get("promptVersion") in VISION_VERSIONS
                except (ValueError, TypeError, RecursionError):
                    vision = False
                if not vision:
                    return JSONResponse({"detail": "REQUEST_TOO_LARGE"}, 413, headers={"Cache-Control": "no-store"})
            request._body = bytes(data)
        response = await call_next(request)
        response.headers["Cache-Control"] = "no-store"
        return response

    def code_hash(challenge, code):
        return hmac.new(settings.code_secret.encode(), f"{challenge}:{code}".encode(), hashlib.sha256).hexdigest()

    def identity(authorization: str = Header(default="")):
        token = authorization.removeprefix("Bearer ") if authorization.startswith("Bearer ") else ""
        if not token or len(token) > 256:
            raise HTTPException(401, "SESSION_INVALID")
        with store.transaction() as db:
            row = db.execute("SELECT users.id,users.email,sessions.expires FROM sessions JOIN users ON users.id=sessions.user_id WHERE hash=? AND expires>?",
                             (digest(token), int(clock()))).fetchone()
        if row is None:
            raise HTTPException(401, "SESSION_INVALID")
        return dict(row) | {"sessionHash": digest(token)}

    def still_authenticated(db, user):
        if not db.execute("SELECT 1 FROM sessions WHERE hash=? AND user_id=? AND expires>?",
                          (user["sessionHash"], user["id"], int(clock()))).fetchone():
            raise HTTPException(401, "SESSION_INVALID")

    def reserve_ai(user, request_id, model_settings):
        with store.transaction() as db:
            still_authenticated(db, user)
            now = clock()
            if model_settings.expired(now):
                raise HTTPException(503, "AI_DISABLED")
            now = int(now)
            day = (now + BEIJING_OFFSET) // DAY_SECONDS * DAY_SECONDS - BEIJING_OFFSET
            db.execute("DELETE FROM ai_attempts WHERE started<=?", (now - 2 * DAY_SECONDS,))
            if db.execute("SELECT 1 FROM ai_attempts WHERE user_id=? AND request_id=?",
                          (user["id"], request_id.lower())).fetchone():
                raise HTTPException(409, "AI_DUPLICATE_REQUEST")
            buckets = (("ai:user:" + user["id"], model_settings.user_limit, "AI_USER_LIMIT"),
                       ("ai:project", model_settings.project_limit, "AI_PROJECT_LIMIT"))
            for bucket, maximum, error in buckets:
                row = db.execute("SELECT count FROM limits WHERE bucket=? AND start=?", (bucket, day)).fetchone()
                count = row["count"] if row else 0
                if count >= maximum:
                    raise HTTPException(429, error, headers={"Retry-After": str(day + DAY_SECONDS - now)})
                db.execute("INSERT OR REPLACE INTO limits VALUES(?,?,?)", (bucket, day, count + 1))
            db.execute("INSERT INTO ai_attempts VALUES(?,?,?)", (user["id"], request_id.lower(), now))
            return now, day

    def release_ai(user, request_id, started, day):
        with store.transaction() as db:
            deleted = db.execute("DELETE FROM ai_attempts WHERE user_id=? AND request_id=? AND started=?",
                                 (user["id"], request_id.lower(), started)).rowcount
            if deleted:
                db.execute("UPDATE limits SET count=count-1 WHERE bucket IN (?, ?) AND start=?",
                           ("ai:user:" + user["id"], "ai:project", day))

    def session(db, user):
        token = secrets.token_urlsafe(32)
        expires = int(clock()) + SESSION_SECONDS
        db.execute("INSERT INTO sessions VALUES(?,?,?)", (digest(token), user["id"], expires))
        return {"userId": user["id"], "email": user["email"], "token": token, "expiresAt": expires}

    def consume_code(db, body, purpose):
        row = db.execute("SELECT * FROM codes WHERE id=? AND email=? AND purpose=?", (body.challengeId, body.email, purpose)).fetchone()
        if row is None or row["used"] or row["expires"] <= int(clock()) or row["attempts"] >= 5:
            return False
        db.execute("UPDATE codes SET attempts=attempts+1 WHERE id=?", (row["id"],))
        if not hmac.compare_digest(row["hash"], code_hash(row["id"], body.code)):
            return False
        db.execute("UPDATE codes SET used=1 WHERE id=?", (row["id"],))
        return True

    @app.get("/health")
    def health():
        return {"status": "ok", "service": "accounts", "maxSyncVersion": 6, "maxDiscoveryVersion": 3,
                "mailConfigured": bool(settings.smtp_user and settings.smtp_password and settings.smtp_from)}

    @app.get(AI_STATUS_PATH, dependencies=[Depends(identity)])
    def ai_status():
        model = app.state.model
        if model is None:
            configuration = "UNAVAILABLE"
        elif model.settings.expired(clock()):
            configuration = "EXPIRED"
        else:
            configuration = "CONFIGURED"
        return {"configuration": configuration, "verification": app.state.ai_verification}

    async def run_ai(body, user, validate_content, *, request: Request | None = None):
        model = app.state.model
        if model is None:
            raise HTTPException(503, "AI_DISABLED")
        started = time.monotonic()
        outcome, usage = "FAILED", None
        attempted_model = False
        try:
            data = body.provider_body()
            reserved_at, day = await run_in_threadpool(reserve_ai, user, body.requestId, model.settings)
            # The cutoff can pass between committing the reservation and starting the provider call.
            if model.settings.expired(clock()):
                await run_in_threadpool(release_ai, user, body.requestId, reserved_at, day)
                raise HTTPException(503, "AI_DISABLED")
            client_timeout = body.timeoutMs / 1000
            upstream_timeout = min(client_timeout, 25)
            if body.operation == "prepareRecipe" and client_timeout > 30:
                # Leave time for the backend response to reach the app.
                upstream_timeout = min(45, client_timeout - 5)
            attempted_model = True
            reply = model_reply(await model.complete(data, upstream_timeout), body, validate_content)
            outcome, usage = "OK", reply["usage"]
            app.state.ai_verification = {"succeeded": True, "checkedAt": int(clock())}
            return reply
        except ModelFailure as error:
            outcome = error.code
            if attempted_model:
                app.state.ai_verification = {"succeeded": False, "checkedAt": int(clock()), "errorCode": error.code}
            reason = error.invalid_response_reason
            if reason is not None:
                if request is not None:
                    request.state.ai_invalid_response_reason = reason
                if body.operation in {"prepareChecklist", "prepareRecipe"}:
                    details = f" stage={error.format_stage.value}" if error.format_stage is not None else ""
                    if error.format_field is not None:
                        details += f" field={error.format_field}"
                    AI_LOG.info("ai validation request_id=%s operation=%s reason=%s%s",
                                body.requestId, body.operation, reason.value, details)
            raise HTTPException(error.status, error.code) from None
        except HTTPException as error:
            outcome = error.detail
            raise
        finally:
            AI_LOG.info("ai request_id=%s operation=%s result=%s elapsed_ms=%d usage=%s", body.requestId, body.operation, outcome,
                        int((time.monotonic() - started) * 1000), usage)

    @app.post(AI_PATH)
    async def ask_cooking(body: CookingRequest, user=Depends(identity)):
        return await run_ai(body, user, cooking_content)

    @app.post(PREPARATION_PATH)
    async def prepare_checklist(body: PreparationRequest, user=Depends(identity)):
        return await run_ai(body, user, preparation_content)

    @app.post(DISCOVERY_PATH)
    async def extract_ingredients(body: DiscoveryRequest, user=Depends(identity)):
        return await run_ai(body, user, discovery_content)

    @app.post(INGREDIENT_VOICE_PATH)
    async def interpret_ingredients(body: IngredientVoiceRequest, user=Depends(identity)):
        return await run_ai(body, user, ingredient_voice_content)

    @app.post(RECIPE_STEPS_PATH)
    async def prepare_recipe(body: RecipeStepsRequest, request: Request, user=Depends(identity)):
        return await run_ai(body, user, recipe_steps_content, request=request)

    @app.post("/v1/auth/code")
    def request_code(body: CodeInput, request: Request):
        now = int(clock())
        ip = request.client.host if request.client else "unknown"
        store.limit("mail-ip:" + ip, 60, 3600, now)
        store.limit("mail-email:" + body.email, 10, 3600, now)
        store.limit("mail-cooldown:" + body.email, 1, 60, now)
        challenge, code = str(uuid.uuid4()), f"{secrets.randbelow(1000000):06d}"
        with store.transaction() as db:
            exists = db.execute("SELECT id FROM users WHERE email=?", (body.email,)).fetchone() is not None
            db.execute("UPDATE codes SET used=1 WHERE email=? AND purpose=?", (body.email, body.purpose))
            eligible = exists if body.purpose == "reset_password" else not exists
            if eligible:
                db.execute("INSERT INTO codes(id,email,purpose,hash,expires) VALUES(?,?,?,?,?)",
                           (challenge, body.email, body.purpose, code_hash(challenge, code), now + 600))
        if eligible:
            try:
                mailer(body.email, code, body.purpose)
            except Exception:
                with store.transaction() as db:
                    db.execute("UPDATE codes SET used=1 WHERE id=?", (challenge,))
                raise HTTPException(503, "MAIL_UNAVAILABLE") from None
        return {"challengeId": challenge, "retryAfterSeconds": 60}

    @app.post("/v1/auth/register")
    def register(body: VerifiedInput):
        with store.transaction() as db:
            valid = consume_code(db, body, "register")
            exists = db.execute("SELECT id FROM users WHERE email=?", (body.email,)).fetchone()
            if valid and not exists:
                user = {"id": str(uuid.uuid4()), "email": body.email}
                db.execute("INSERT INTO users VALUES(?,?,?)", (user["id"], body.email, PASSWORDS.hash(body.password)))
                return session(db, user)
        raise HTTPException(400, "CODE_INVALID_OR_ACCOUNT_EXISTS")

    @app.post("/v1/auth/login")
    def login(body: LoginInput, request: Request):
        ip = request.client.host if request.client else "unknown"
        bucket = "login:" + ip + ":" + body.email
        store.limit(bucket, 10, 900, int(clock()))
        store.limit("login-ip:" + ip, 100, 900, int(clock()))
        with store.transaction() as db:
            user = db.execute("SELECT * FROM users WHERE email=?", (body.email,)).fetchone()
        valid = PASSWORDS.verify(body.password, user["password"] if user else DUMMY_HASH)
        if user is None or not valid:
            raise HTTPException(401, "INVALID_CREDENTIALS")
        with store.transaction() as db:
            # A concurrent password reset must invalidate this login too.
            current = db.execute("SELECT password FROM users WHERE id=?", (user["id"],)).fetchone()
            if current["password"] != user["password"]:
                raise HTTPException(401, "INVALID_CREDENTIALS")
            db.execute("DELETE FROM limits WHERE bucket=?", (bucket,))
            return session(db, user)

    @app.get("/v1/auth/me")
    def me(user=Depends(identity)):
        return {"userId": user["id"], "email": user["email"], "expiresAt": user["expires"]}

    @app.post("/v1/auth/password-reset")
    def reset(body: VerifiedInput):
        with store.transaction() as db:
            valid = consume_code(db, body, "reset_password")
            if valid:
                db.execute("UPDATE users SET password=? WHERE email=?", (PASSWORDS.hash(body.password), body.email))
                db.execute("DELETE FROM sessions WHERE user_id IN (SELECT id FROM users WHERE email=?)", (body.email,))
        if not valid:
            raise HTTPException(400, "CODE_INVALID")
        return {"ok": True}

    @app.post("/v1/auth/logout")
    def logout(authorization: str = Header(default="")):
        with store.transaction() as db:
            db.execute("DELETE FROM sessions WHERE hash=?", (digest(authorization.removeprefix("Bearer ")),))
        return {"ok": True}

    @app.post("/v1/sync/push")
    def push(body: PushInput, user=Depends(identity)):
        for op in body.operations:
            op.validate_payload()
        acknowledgements = []
        with store.transaction() as db:
            still_authenticated(db, user)
            for op in body.operations:
                fingerprint = digest(json.dumps(op.model_dump(), sort_keys=True, ensure_ascii=False))
                old = db.execute("SELECT fingerprint,version FROM operations WHERE user_id=? AND id=?", (user["id"], op.operationId)).fetchone()
                if old:
                    if old["fingerprint"] != fingerprint:
                        raise HTTPException(409, "OPERATION_ID_REUSED")
                    version = old["version"]
                else:
                    existing = db.execute("SELECT version,payload FROM records WHERE user_id=? AND kind=? AND id=?", (user["id"], op.kind, op.recordId)).fetchone()
                    name_key = None
                    if op.kind == "personal_recipe" and op.payload is not None:
                        def conflict(code):
                            raise HTTPException(409, {"detail": code, "operationId": op.operationId, "recordId": op.recordId})
                        if existing and existing["payload"] is None:
                            conflict("PERSONAL_RECIPE_DELETED")
                        name_key = validate_personal(op.payload, op.recordId)
                        if db.execute("SELECT 1 FROM records WHERE user_id=? AND kind='personal_recipe' AND name_key=? AND id<>? AND payload IS NOT NULL",
                                      (user["id"], name_key, op.recordId)).fetchone():
                            conflict("PERSONAL_RECIPE_NAME_CONFLICT")
                        if existing:
                            before = json.loads(existing["payload"])
                            if before["originalSnapshotJson"] != op.payload["originalSnapshotJson"] or before["createdAt"] != op.payload["createdAt"]:
                                conflict("PERSONAL_RECIPE_SOURCE_CHANGED")
                    payload_value = op.payload
                    unchanged_history = False
                    history_fields = HISTORY_TIME_FIELDS.get(op.kind)
                    if history_fields:
                        previous = json.loads(existing["payload"]) if existing else {}
                        now = int(clock() * 1000)
                        payload_value = {field: max(previous.get(field, 0), min(op.payload[field], now))
                                         for field in history_fields}
                        unchanged_history = previous == payload_value
                    deleted_template = op.kind == "ingredient_search_template" and existing and existing["payload"] is None
                    if (op.insertOnly and existing) or unchanged_history or deleted_template:
                        version = existing["version"]
                    else:
                        payload = None if payload_value is None else json.dumps(payload_value, ensure_ascii=False)
                        version = db.execute("INSERT INTO changes(user_id,kind,id,payload) VALUES(?,?,?,?)", (user["id"], op.kind, op.recordId, payload)).lastrowid
                        db.execute("INSERT INTO records(user_id,kind,id,payload,version,name_key) VALUES(?,?,?,?,?,?) "
                                   "ON CONFLICT(user_id,kind,id) DO UPDATE SET payload=excluded.payload,version=excluded.version,name_key=excluded.name_key",
                                   (user["id"], op.kind, op.recordId, payload, version, name_key))
                    db.execute("INSERT INTO operations VALUES(?,?,?,?)", (user["id"], op.operationId, fingerprint, version))
                record = db.execute("SELECT * FROM records WHERE user_id=? AND kind=? AND id=?", (user["id"], op.kind, op.recordId)).fetchone()
                acknowledgements.append({"operationId": op.operationId, "record": {
                    "kind": record["kind"], "recordId": record["id"], "version": record["version"],
                    "payload": json.loads(record["payload"]) if record["payload"] else None}})
        return {"acknowledged": acknowledgements}

    @app.get("/v1/sync/pull")
    def pull(cursor: int = 0, syncVersion: int = 1, user=Depends(identity)):
        if cursor < 0 or cursor > 9223372036854775807:
            raise HTTPException(422, "INVALID_CURSOR")
        with store.transaction() as db:
            still_authenticated(db, user)
            rows = db.execute("""SELECT * FROM changes WHERE user_id=? AND version>?
                AND (? >= 2 OR kind <> 'personal_recipe') AND (? >= 3 OR kind <> 'meal_plan_slot')
                AND (? >= 4 OR kind <> 'recipe_browse_history')
                AND (? >= 5 OR kind <> 'recipe_cooking_history')
                AND (? >= 6 OR kind NOT IN ('ingredient_search_template', 'recipe_recommendation_feedback'))
                ORDER BY version LIMIT 101""",
                (user["id"], cursor, syncVersion, syncVersion, syncVersion, syncVersion, syncVersion)).fetchall()
        page, size = [], 0
        for row in rows[:100]:
            size += len((row["payload"] or "").encode()) + 4096
            if page and size > 1_800_000:
                break
            page.append(row)
        return {"changes": [{"kind": r["kind"], "recordId": r["id"], "payload": json.loads(r["payload"]) if r["payload"] else None,
                              "version": r["version"]} for r in page],
                "cursor": page[-1]["version"] if page else cursor, "hasMore": len(rows) > len(page)}

    return app
