"""Local SQLite budget. Only committed reservations may reach the provider."""

import json
import sqlite3
from contextlib import contextmanager
from datetime import datetime, timezone
from pathlib import Path

STATES = ("WAITING", "ACTIVE", "CANCELLED", "FINISHED")
QUESTION = "Explain the current step and the submitted timer state."
MODEL = "qwen3.8-flash"


def now():
    return datetime.now(timezone.utc).isoformat()


class BudgetDenied(Exception):
    pass


class Ledger:
    def __init__(self, path):
        self.path = Path(path).resolve()
        self.faulted = False

    @contextmanager
    def transaction(self, create=False):
        if self.faulted:
            raise BudgetDenied("Ledger unavailable; local review required")
        connection = None
        try:
            if create:
                self.path.parent.mkdir(parents=True, exist_ok=True)
            connection = sqlite3.connect(self.path.as_uri() + ("?mode=rwc" if create else "?mode=rw"),
                                         uri=True, timeout=5, isolation_level=None)
            connection.row_factory = sqlite3.Row
            connection.execute("PRAGMA foreign_keys=ON")
            connection.execute("PRAGMA synchronous=FULL")
            connection.execute("BEGIN IMMEDIATE")
            yield connection
            connection.commit()
        except (sqlite3.Error, OSError):
            self.faulted = True
            raise BudgetDenied("Ledger unavailable; local review required") from None
        finally:
            if connection is not None:
                connection.close()  # An uncommitted transaction rolls back.

    def prepare(self, round_id, states=STATES, limit=4):
        if not round_id or len(round_id) > 100 or not states or len(set(states)) != len(states):
            raise ValueError("Specify a unique round ID and timer states")
        if any(s not in STATES for s in states) or not 1 <= limit <= min(4, len(states)):
            raise ValueError("At most four calls, one per allowed state")
        with self.transaction(create=True) as db:
            db.execute("""CREATE TABLE IF NOT EXISTS rounds (
                id TEXT PRIMARY KEY, created_utc TEXT NOT NULL, model TEXT NOT NULL,
                region TEXT NOT NULL, max_calls INTEGER NOT NULL, states TEXT NOT NULL,
                extra_budget_yuan INTEGER NOT NULL CHECK(extra_budget_yuan=0),
                authorization TEXT, quota_check TEXT, status TEXT NOT NULL, reason TEXT,
                scope TEXT)""")
            db.execute("""CREATE TABLE IF NOT EXISTS attempts (
                request_id TEXT PRIMARY KEY, round_id TEXT NOT NULL REFERENCES rounds(id),
                timer_state TEXT NOT NULL, reserved_utc TEXT NOT NULL, outcome TEXT NOT NULL,
                request_json TEXT NOT NULL, response_json TEXT, model TEXT,
                finish_reason TEXT, usage_json TEXT, elapsed_ms INTEGER, completed_utc TEXT,
                UNIQUE(round_id,timer_state))""")
            db.execute("CREATE UNIQUE INDEX IF NOT EXISTS one_active_round ON rounds(status) WHERE status='ACTIVE'")
            if db.execute("SELECT 1 FROM rounds WHERE id=?", (round_id,)).fetchone():
                raise BudgetDenied("Round ID already exists; no reset or overwrite")
            db.execute("INSERT INTO rounds VALUES (?,?,?,?,?,?,0,NULL,NULL,'PREPARED',NULL,NULL)",
                       (round_id, now(), MODEL, "Beijing", limit, json.dumps(list(states))))

    def authorize(self, round_id, authorization, quota_check):
        if not authorization.strip() or not quota_check.strip():
            raise BudgetDenied("Explicit new authorization and verified free-quota protection are required")
        with self.transaction() as db:
            row = self._round(db, round_id)
            if row["status"] != "PREPARED":
                raise BudgetDenied("Only an unused prepared round can be authorized")
            if db.execute("SELECT 1 FROM rounds WHERE status='ACTIVE'").fetchone() or db.execute(
                    "SELECT 1 FROM attempts WHERE outcome='RESERVED'").fetchone():
                raise BudgetDenied("Another round or unresolved reservation requires local review")
            db.execute("UPDATE rounds SET authorization=?,quota_check=?,status='ACTIVE' WHERE id=?",
                       (authorization, quota_check, round_id))

    @staticmethod
    def _round(db, round_id):
        row = db.execute("SELECT * FROM rounds WHERE id=?", (round_id,)).fetchone()
        if row is None:
            raise BudgetDenied("No authorized round")
        return row

    def startup(self, round_id):
        # A new server cannot silently resume an in-flight/uncertain call after a crash.
        with self.transaction() as db:
            if db.execute("PRAGMA quick_check").fetchone()[0] != "ok":
                self.faulted = True
                raise BudgetDenied("Ledger integrity check failed")
            self._round(db, round_id)
            pending = db.execute("SELECT 1 FROM attempts WHERE outcome='RESERVED'").fetchone()
            if pending:
                db.execute("UPDATE rounds SET status='STOPPED',reason='Unfinished reservation found at startup' WHERE status='ACTIVE'")
                db.execute("UPDATE attempts SET outcome='UNCERTAIN',completed_utc=? WHERE outcome='RESERVED'", (now(),))
        if pending:
            raise BudgetDenied("Unfinished reservation; rounds stopped, no refund")

    def reserve(self, round_id, request):
        wire = request.model_dump()
        item, context = wire["input"], wire["context"]
        if item["question"] != QUESTION or item["timerSeconds"] != 120 or not item["startCondition"]:
            raise BudgetDenied("Outside the authorized 120-second test/question scope")
        # The accepted source, snapshot and step must stay fixed; ticks and semantic generations may change.
        scope = json.dumps({"context": {k: context[k] for k in
                           ("sourceKey", "sourceVersion", "previewId", "stepId", "draftRevision")},
                           "input": {k: item[k] for k in ("title", "rawText", "currentInstruction",
                                     "timerSeconds", "startCondition", "ingredients", "steps")}}, sort_keys=True)
        with self.transaction() as db:
            row = self._round(db, round_id)
            if row["status"] != "ACTIVE" or not row["authorization"] or not row["quota_check"]:
                raise BudgetDenied("No active authorized round; live calls disabled")
            if item["timerStatus"] not in json.loads(row["states"]):
                raise BudgetDenied("Timer state is not authorized")
            if row["scope"] is not None and row["scope"] != scope:
                raise BudgetDenied("The accepted snapshot or step changed")
            if db.execute("SELECT 1 FROM attempts WHERE request_id=?", (wire["requestId"],)).fetchone():
                raise BudgetDenied("Request ID already reserved; no repeat")
            if db.execute("SELECT 1 FROM attempts WHERE round_id=? AND timer_state=?",
                          (round_id, item["timerStatus"])).fetchone():
                raise BudgetDenied("Timer state already reserved; no repeat")
            if db.execute("SELECT COUNT(*) FROM attempts WHERE round_id=?", (round_id,)).fetchone()[0] >= row["max_calls"]:
                raise BudgetDenied("Authorized calls exhausted")
            if db.execute("SELECT 1 FROM attempts WHERE outcome='RESERVED'").fetchone():
                raise BudgetDenied("One provider call is already in progress")
            db.execute("UPDATE rounds SET scope=? WHERE id=?", (scope, round_id))
            db.execute("""INSERT INTO attempts(request_id,round_id,timer_state,reserved_utc,outcome,request_json)
                          VALUES (?,?,?,?,'RESERVED',?)""",
                       (wire["requestId"], round_id, item["timerStatus"], now(), json.dumps(wire, ensure_ascii=False)))

    def finish(self, round_id, request_id, outcome, elapsed_ms, response=None):
        with self.transaction() as db:
            record = db.execute("SELECT outcome FROM attempts WHERE request_id=? AND round_id=?",
                                (request_id, round_id)).fetchone()
            if record is None or record[0] != "RESERVED":
                raise BudgetDenied("Reservation became uncertain; local review required")
            response = response or {}
            db.execute("""UPDATE attempts SET outcome=?,elapsed_ms=?,completed_utc=?,response_json=?,
                       model=?,finish_reason=?,usage_json=? WHERE request_id=?""",
                       (outcome, elapsed_ms, now(), json.dumps(response, ensure_ascii=False), response.get("model"),
                        response.get("finishReason"), json.dumps(response.get("usage")), request_id))
            if outcome != "SUCCEEDED":
                db.execute("UPDATE rounds SET status='STOPPED',reason=? WHERE id=?", (outcome, round_id))
            else:
                row = self._round(db, round_id)
                used = db.execute("SELECT COUNT(*) FROM attempts WHERE round_id=?", (round_id,)).fetchone()[0]
                if used >= row["max_calls"]:
                    db.execute("UPDATE rounds SET status='COMPLETE',reason='All calls reserved; semantic sign-off remains manual' WHERE id=? AND status='ACTIVE'", (round_id,))

    def stop(self, round_id, reason):
        with self.transaction() as db:
            self._round(db, round_id)
            db.execute("UPDATE rounds SET status='STOPPED',reason=? WHERE id=?", (reason, round_id))

    def status(self, round_id):
        with self.transaction() as db:
            row = dict(self._round(db, round_id))
            row.pop("scope")
            row["attempts"] = [dict(r) for r in db.execute("""SELECT request_id,timer_state,reserved_utc,
                outcome,model,finish_reason,usage_json,elapsed_ms,completed_utc FROM attempts
                WHERE round_id=? ORDER BY reserved_utc""", (round_id,))]
            row["used"] = len(row["attempts"])
            return row

    def export(self, round_id):
        with self.transaction() as db:
            self._round(db, round_id)
            return [dict(r) for r in db.execute("SELECT * FROM attempts WHERE round_id=? ORDER BY reserved_utc", (round_id,))]
