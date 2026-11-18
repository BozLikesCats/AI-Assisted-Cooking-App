import json
from pathlib import Path
import tempfile
import unittest
import uuid

from fastapi.testclient import TestClient
from service import create_app, Settings, SESSION_SECONDS

PASSWORD = "test password 12"


class AccountServiceTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.now = 1_800_000_000
        self.mail = []
        self.settings = Settings(Path(self.directory.name) / "account.sqlite3", "test-secret-" * 4)
        self.app = create_app(self.settings, lambda email, code, purpose: self.mail.append((email, code, purpose)), lambda: self.now)
        self.client = TestClient(self.app)

    def tearDown(self):
        self.client.close()
        self.directory.cleanup()

    def verified(self, email="cook@example.com", purpose="register", password=PASSWORD):
        response = self.client.post("/v1/auth/code", json={"email": email, "purpose": purpose})
        self.assertEqual(200, response.status_code, response.text)
        return {"email": email, "password": password, "challengeId": response.json()["challengeId"], "code": self.mail[-1][1]}

    def register(self, email="cook@example.com"):
        response = self.client.post("/v1/auth/register", json=self.verified(email))
        self.assertEqual(200, response.status_code, response.text)
        return response.json()

    def auth(self, user):
        return {"Authorization": "Bearer " + user["token"]}

    def op(self, value=True, key="onion", operation_id=None, insert_only=False):
        return {"operationId": operation_id or str(uuid.uuid4()), "kind": "shopping_group", "recordId": key,
                "payload": None if value is None else {"purchased": value, "addedAt": 100}, "insertOnly": insert_only}

    def push(self, user, *operations):
        return self.client.post("/v1/sync/push", headers=self.auth(user), json={"operations": list(operations)})

    def pull(self, user, cursor=0):
        return self.client.get("/v1/sync/pull", headers=self.auth(user), params={"cursor": cursor})

    def test_registration_login_normalization_and_secret_storage(self):
        user = self.register("Cook@Example.com")
        self.assertEqual("cook@example.com", user["email"])
        self.assertEqual(200, self.client.get("/v1/auth/me", headers=self.auth(user)).status_code)
        self.assertEqual(200, self.client.post("/v1/auth/login", json={"email": " COOK@example.com ", "password": PASSWORD}).status_code)
        with self.app.state.store.transaction() as db:
            password = db.execute("SELECT password FROM users").fetchone()[0]
            tokens = db.execute("SELECT hash FROM sessions").fetchall()
            codes = db.execute("SELECT hash FROM codes").fetchall()
        self.assertTrue(password.startswith("$argon2id$"))
        self.assertNotEqual(password, PASSWORD)
        self.assertTrue(all(row[0] != user["token"] for row in tokens))
        self.assertTrue(all(row[0] != self.mail[-1][1] for row in codes))

    def test_code_reuse_wrong_purpose_expiry_and_attempt_limit(self):
        body = self.verified()
        self.assertEqual(400, self.client.post("/v1/auth/password-reset", json=body).status_code)
        wrong = body | {"code": "000000" if body["code"] != "000000" else "111111"}
        for _ in range(5):
            self.assertEqual(400, self.client.post("/v1/auth/register", json=wrong).status_code)
        self.assertEqual(400, self.client.post("/v1/auth/register", json=body).status_code)
        self.now += 61
        expired = self.verified("other@example.com")
        self.now += 601
        self.assertEqual(400, self.client.post("/v1/auth/register", json=expired).status_code)

    def test_successful_code_is_single_use_and_resend_invalidates_previous(self):
        old = self.verified()
        self.now += 61
        new = self.verified()
        self.assertEqual(400, self.client.post("/v1/auth/register", json=old).status_code)
        self.assertEqual(200, self.client.post("/v1/auth/register", json=new).status_code)
        self.assertEqual(400, self.client.post("/v1/auth/register", json=new).status_code)

    def test_reset_revokes_all_devices_and_requires_new_login(self):
        first = self.register()
        second = self.client.post("/v1/auth/login", json={"email": first["email"], "password": PASSWORD}).json()
        self.now += 61
        body = self.verified(purpose="reset_password", password=PASSWORD + " new")
        self.assertEqual(200, self.client.post("/v1/auth/password-reset", json=body).status_code)
        for user in (first, second):
            self.assertEqual(401, self.pull(user).status_code)
        self.assertEqual(401, self.client.post("/v1/auth/login", json={"email": first["email"], "password": PASSWORD}).status_code)
        self.assertEqual(200, self.client.post("/v1/auth/login", json={"email": first["email"], "password": body["password"]}).status_code)

    def test_password_bounds_apply_to_registration_and_reset_without_consuming_valid_codes(self):
        for length in (8, 20):
            with self.subTest(length=length):
                email = f"bounds{length}@example.com"
                body = self.verified(email, password="x" * length)
                for invalid in (7, 21):
                    response = self.client.post("/v1/auth/register", json=body | {"password": "x" * invalid})
                    self.assertEqual(422, response.status_code)
                    self.assertNotIn("x" * invalid, response.text)
                self.assertEqual(200, self.client.post("/v1/auth/register", json=body).status_code)
                self.now += 61
                reset = self.verified(email, purpose="reset_password", password="y" * length)
                for invalid in (7, 21):
                    self.assertEqual(422, self.client.post("/v1/auth/password-reset", json=reset | {"password": "y" * invalid}).status_code)
                self.assertEqual(200, self.client.post("/v1/auth/password-reset", json=reset).status_code)
                self.assertEqual(200, self.client.post("/v1/auth/login", json={"email": email, "password": reset["password"]}).status_code)

    def test_logout_idempotency_expiry_and_multiple_devices(self):
        first = self.register()
        second = self.client.post("/v1/auth/login", json={"email": first["email"], "password": PASSWORD}).json()
        for _ in range(2):
            self.assertEqual(200, self.client.post("/v1/auth/logout", headers=self.auth(first)).status_code)
        self.assertEqual(401, self.pull(first).status_code)
        self.assertEqual(200, self.pull(second).status_code)
        self.now += SESSION_SECONDS
        self.assertEqual(401, self.pull(second).status_code)

    def test_account_isolation_even_with_identical_record_and_operation_ids(self):
        a, b = self.register(), self.register("other@example.com")
        self.assertEqual(200, self.push(a, self.op(True, operation_id="same")).status_code)
        self.assertEqual([], self.pull(b).json()["changes"])
        self.assertEqual(200, self.push(b, self.op(False, operation_id="same")).status_code)
        self.assertTrue(self.pull(a).json()["changes"][-1]["payload"]["purchased"])
        self.assertFalse(self.pull(b).json()["changes"][-1]["payload"]["purchased"])
        self.assertEqual(422, self.client.post("/v1/sync/push", headers=self.auth(a), json={"userId": b["userId"], "operations": []}).status_code)
        self.assertEqual(401, self.client.get("/v1/sync/pull").status_code)

    def test_server_order_replay_and_tombstones_do_not_resurrect_data(self):
        user = self.register()
        first, deleted = self.op(True), self.op(None)
        self.push(user, first)
        self.push(user, deleted)
        replay = self.push(user, first)
        self.assertIsNone(replay.json()["acknowledged"][0]["record"]["payload"])
        changes = self.pull(user).json()["changes"]
        self.assertEqual(2, len(changes))
        self.assertIsNone(changes[-1]["payload"])
        self.assertEqual(409, self.push(user, first | {"payload": {"purchased": False, "addedAt": 100}}).status_code)

    def test_import_keeps_existing_records_including_deletions(self):
        user = self.register()
        self.push(user, self.op(None))
        imported = self.push(user, self.op(True, insert_only=True))
        self.assertIsNone(imported.json()["acknowledged"][0]["record"]["payload"])
        self.assertEqual(1, len(self.pull(user).json()["changes"]))

    def test_atomic_batch_rejects_changed_operation_identity(self):
        user = self.register()
        previous = self.op(operation_id="reuse")
        self.push(user, previous)
        response = self.push(user, self.op(key="new"), previous | {"recordId": "different"})
        self.assertEqual(409, response.status_code)
        self.assertEqual(["onion"], [r["recordId"] for r in self.pull(user).json()["changes"]])

    def test_pagination_and_restart_keep_sync_and_sessions(self):
        user = self.register()
        self.push(user, *(self.op(key=str(i)) for i in range(100)))
        self.push(user, self.op(key="101"))
        page = self.pull(user).json()
        self.assertTrue(page["hasMore"])
        self.client.close()
        self.client = TestClient(create_app(self.settings, lambda *args: None, lambda: self.now))
        next_page = self.pull(user, page["cursor"]).json()
        self.assertEqual(1, len(next_page["changes"]))
        self.assertFalse(next_page["hasMore"])

    def test_validation_rate_limits_and_errors_do_not_echo_passwords(self):
        response = self.client.post("/v1/auth/register", json={"email": "bad", "password": PASSWORD})
        self.assertEqual(422, response.status_code)
        self.assertNotIn(PASSWORD, response.text)
        self.verified()
        self.assertEqual(429, self.client.post("/v1/auth/code", json={"email": "cook@example.com", "purpose": "register"}).status_code)
        for _ in range(10):
            self.assertEqual(401, self.client.post("/v1/auth/login", json={"email": "cook@example.com", "password": PASSWORD}).status_code)
        self.assertEqual(429, self.client.post("/v1/auth/login", json={"email": "cook@example.com", "password": PASSWORD}).status_code)

    def test_invalid_payload_is_rejected_before_any_batch_is_applied(self):
        user = self.register()
        response = self.push(user, self.op(key="valid"), self.op() | {"payload": {"purchased": "yes", "addedAt": 100}})
        self.assertEqual(422, response.status_code)
        self.assertEqual([], self.pull(user).json()["changes"])
        self.assertEqual(422, self.pull(user, 2**63).status_code)

    def test_mail_failure_invalidates_code_without_creating_an_account(self):
        attempted = []
        def failing_mail(email, code, purpose):
            attempted.append(code)
            raise OSError("SMTP unavailable")
        self.client.close()
        self.client = TestClient(create_app(self.settings, failing_mail, lambda: self.now))
        response = self.client.post("/v1/auth/code", json={"email": "cook@example.com", "purpose": "register"})
        self.assertEqual(503, response.status_code)
        self.assertNotIn(attempted[0], response.text)
        with self.app.state.store.transaction() as db:
            self.assertEqual(0, db.execute("SELECT COUNT(*) FROM users").fetchone()[0])
            self.assertEqual(1, db.execute("SELECT used FROM codes").fetchone()[0])


if __name__ == "__main__":
    unittest.main()
