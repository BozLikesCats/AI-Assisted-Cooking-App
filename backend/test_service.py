import json
from pathlib import Path
import tempfile
import unittest
import uuid

from fastapi.testclient import TestClient
from service import create_app, Settings, Store, SESSION_SECONDS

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

    def test_browse_history_merges_devices_and_preserves_old_clients(self):
        user = self.register()
        def browse(viewed):
            return {"operationId": str(uuid.uuid4()), "kind": "recipe_browse_history", "recordId": "recipe-1",
                    "payload": {"lastViewedAtEpochMillis": viewed}, "insertOnly": False}
        latest = self.now * 1000 - 1000
        first = browse(latest)
        response = self.push(user, first)
        self.assertEqual(200, response.status_code, response.text)
        initial = response.json()["acknowledged"][0]["record"]
        for op in (browse(latest - 10000), first):
            response = self.push(user, op)
            self.assertEqual(initial, response.json()["acknowledged"][0]["record"])
        self.assertEqual([], self.pull(user).json()["changes"])
        changes = self.client.get("/v1/sync/pull", headers=self.auth(user), params={"syncVersion": 4}).json()["changes"]
        self.assertEqual([initial], changes)
        other = self.register("other@example.com")
        self.assertEqual([], self.client.get("/v1/sync/pull", headers=self.auth(other), params={"syncVersion": 4}).json()["changes"])
        self.assertEqual(6, self.client.get("/health").json()["maxSyncVersion"])
        future = self.push(user, browse(self.now * 1000 + 100000)).json()["acknowledged"][0]["record"]
        self.assertEqual(self.now * 1000, future["payload"]["lastViewedAtEpochMillis"])
        for invalid in (None, True, -1, 0, "1000"):
            op = browse(invalid)
            self.assertEqual(422, self.push(user, op).status_code)

    def test_templates_and_recommendation_feedback_sync_between_devices(self):
        first = self.register()
        second = self.client.post("/v1/auth/login", json={"email": "cook@example.com", "password": PASSWORD}).json()
        other = self.register("other@example.com")

        def operation(kind, record_id, payload):
            return {"operationId": str(uuid.uuid4()), "kind": kind, "recordId": record_id, "payload": payload}

        def pull(user, version):
            return self.client.get("/v1/sync/pull", headers=self.auth(user),
                                   params={"syncVersion": version}).json()["changes"]

        template_kind = "ingredient_search_template"
        feedback_kind = "recipe_recommendation_feedback"
        template = {"id": "weekday", "name": "工作日晚饭", "minutes": 30, "inclusive": False,
                    "cuisine": "Italian", "flavors": ["Spicy"], "excludedIngredients": ["香菜"]}
        result = self.push(first, operation(template_kind, "weekday", template),
                           operation(feedback_kind, "recipe-1", {"lessRecommended": True}))
        self.assertEqual(200, result.status_code, result.text)
        self.assertEqual([template, {"lessRecommended": True}], [row["payload"] for row in pull(second, 6)])
        self.assertEqual([], pull(second, 5))
        self.assertEqual([], pull(other, 6))
        self.assertEqual(200, self.push(second, operation(feedback_kind, "recipe-1", {"lessRecommended": False}),
                                       operation(template_kind, "weekday", None)).status_code)
        stale_edit = self.push(first, operation(template_kind, "weekday", template | {"name": "旧设备的编辑"}))
        self.assertEqual(200, stale_edit.status_code, stale_edit.text)
        self.assertIsNone(stale_edit.json()["acknowledged"][0]["record"]["payload"])
        self.assertEqual([{"lessRecommended": False}, None], [row["payload"] for row in pull(first, 6)][-2:])
        invalid = self.push(first, operation(template_kind, "weekday", template | {"priorityIngredients": ["番茄"]}))
        self.assertEqual(422, invalid.status_code)

    def test_cooking_history_merges_milestones_and_keeps_v4_browse_compatible(self):
        user = self.register()
        device_b = self.client.post("/v1/auth/login",
                                    json={"email": "cook@example.com", "password": PASSWORD}).json()
        def history(started, completed):
            return {"operationId": str(uuid.uuid4()), "kind": "recipe_cooking_history", "recordId": "recipe-1",
                    "payload": {"lastStartedAt": started, "lastCompletedAt": completed}}
        def changes(client, version):
            response = self.client.get("/v1/sync/pull", headers=self.auth(client), params={"syncVersion": version})
            self.assertEqual(200, response.status_code, response.text)
            return response.json()["changes"]
        browse = {"operationId": str(uuid.uuid4()), "kind": "recipe_browse_history", "recordId": "recipe-1",
                  "payload": {"lastViewedAtEpochMillis": 800}}
        completion = history(0, 300)
        self.assertEqual(200, self.push(user, browse, completion).status_code)
        retry = self.push(device_b, history(500, 0))
        expected = retry.json()["acknowledged"][0]["record"]
        self.assertEqual({"lastStartedAt": 500, "lastCompletedAt": 300}, expected["payload"])
        retry = self.push(user, history(200, 250), completion)
        self.assertEqual([expected, expected], [ack["record"] for ack in retry.json()["acknowledged"]])
        self.assertEqual(["recipe_browse_history"], [row["kind"] for row in changes(device_b, 4)])
        self.assertEqual(expected, changes(device_b, 5)[-1])
        other = self.register("other@example.com")
        self.assertEqual([], changes(other, 5))
        for invalid in (history(0, 0), history(True, 200), history(100, -1)):
            self.assertEqual(422, self.push(user, invalid).status_code)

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


    def personal_op(self, title="My soup", recipe_id=None, amount="2"):
        recipe_id = recipe_id or "personal-" + str(uuid.uuid4())
        original = {"id": "source-soup", "title": "Soup", "ingredients": [{"id": "onion", "name": "Onion", "amount": "1"}],
                    "steps": [{"id": "s1", "instruction": "Cut the onion.", "timerSeconds": None, "startCondition": None}]}
        recipe = original | {"id": recipe_id, "title": title, "ingredients": [{"id": "onion", "name": "Onion", "amount": amount}]}
        return {"operationId": str(uuid.uuid4()), "kind": "personal_recipe", "recordId": recipe_id, "insertOnly": False,
                "payload": {"schemaVersion": 1, "recipeSnapshotJson": json.dumps(recipe), "originalSnapshotJson": json.dumps(original),
                            "contentVersion": str(uuid.uuid4()), "createdAt": 1, "updatedAt": 2}}

    def test_schema_one_migration_keeps_accounts_sessions_and_pending_history(self):
        user = self.register()
        old_op = self.op()
        self.assertEqual(200, self.push(user, old_op).status_code)
        with self.app.state.store.transaction() as db:
            before = [tuple(row) for row in db.execute("SELECT * FROM users")]
            db.execute("DROP INDEX personal_recipe_names")
            db.execute("ALTER TABLE records DROP COLUMN name_key")
            db.execute("PRAGMA user_version=1")
        store = Store(self.settings.database)
        Store(self.settings.database)  # Startup migration is idempotent.
        with store.transaction() as db:
            self.assertEqual(2, db.execute("PRAGMA user_version").fetchone()[0])
            self.assertEqual(before, [tuple(row) for row in db.execute("SELECT * FROM users")])
            self.assertEqual(1, db.execute("SELECT COUNT(*) FROM changes").fetchone()[0])
            self.assertEqual(1, db.execute("SELECT COUNT(*) FROM operations").fetchone()[0])
        self.assertEqual(200, self.client.get("/v1/auth/me", headers=self.auth(user)).status_code)
        self.assertEqual(200, self.push(user, old_op, self.personal_op()).status_code)

    def test_personal_name_uniqueness_rename_and_account_isolation(self):
        a = self.register(); b = self.register("other@example.com")
        first = self.personal_op("My Soup")
        self.assertEqual(200, self.push(a, first).status_code)
        duplicate = self.personal_op("  my   soup  ")
        rejected = self.push(a, duplicate)
        self.assertEqual(409, rejected.status_code)
        self.assertEqual(duplicate["operationId"], rejected.json()["operationId"])
        self.assertEqual(200, self.push(b, duplicate).status_code)
        second = self.personal_op("Another soup")
        self.assertEqual(200, self.push(a, second).status_code)
        rename = self.personal_op("MY SOUP", second["recordId"])
        self.assertEqual(409, self.push(a, rename).status_code)
        same_record = self.personal_op("My Soup", first["recordId"], "3")
        self.assertEqual(200, self.push(a, same_record).status_code)

    def test_personal_validation_requires_actual_recipe_change_and_keeps_source(self):
        user = self.register()
        unchanged = self.personal_op("Different name only", amount="1")
        self.assertEqual(422, self.push(user, unchanged).status_code)
        valid = self.personal_op()
        self.assertEqual(200, self.push(user, valid).status_code)
        changed_source = self.personal_op(recipe_id=valid["recordId"])
        original = json.loads(changed_source["payload"]["originalSnapshotJson"])
        original["title"] = "Different source"
        changed_source["payload"]["originalSnapshotJson"] = json.dumps(original)
        self.assertEqual(409, self.push(user, changed_source).status_code)

    def test_personal_validation_accepts_step_cues_as_the_only_change(self):
        user = self.register()
        operation = self.personal_op(amount="1")
        recipe = json.loads(operation["payload"]["recipeSnapshotJson"])
        recipe["steps"][0].update(heatSetting="Low heat", completionCue="Onions are translucent")
        operation["payload"]["recipeSnapshotJson"] = json.dumps(recipe)
        self.assertEqual(200, self.push(user, operation).status_code)

        malformed = self.personal_op("Another soup", amount="1")
        recipe["id"] = malformed["recordId"]
        recipe["steps"][0]["heatSetting"] = 180
        malformed["payload"]["recipeSnapshotJson"] = json.dumps(recipe)
        self.assertEqual(422, self.push(user, malformed).status_code)

    def test_personal_conflict_rolls_back_batch_and_old_clients_skip_new_records(self):
        user = self.register()
        personal = self.personal_op()
        self.assertEqual(200, self.push(user, personal).status_code)
        rejected = self.push(user, self.op(key="not-committed"), self.personal_op())
        self.assertEqual(409, rejected.status_code)
        self.assertEqual([], self.pull(user).json()["changes"])
        response = self.client.get("/v1/sync/pull?syncVersion=2", headers=self.auth(user))
        self.assertEqual([personal["recordId"]], [r["recordId"] for r in response.json()["changes"]])
        self.assertEqual(200, self.push(user, self.op(key="delivered-after-conflict")).status_code)
        self.assertEqual(1, len(self.pull(user).json()["changes"]))

    def test_meal_slots_sync_independently_and_are_hidden_from_older_clients(self):
        user = self.register()
        recipe = {"id": "soup", "title": "Soup", "ingredients": [{"name": "onion", "amount": "200 g"}]}
        first = {"operationId": "first", "kind": "meal_plan_slot", "recordId": "2026-11-23:LUNCH",
                 "payload": {"recipeSnapshotJson": json.dumps(recipe)}}
        second = first | {"operationId": "second", "recordId": "2026-11-25:DINNER"}
        invalid = first | {"operationId": "bad", "recordId": "2026-02-30:LUNCH", "payload": None}
        self.assertEqual(422, self.push(user, first, invalid).status_code)
        self.assertEqual(200, self.push(user, first, second, self.op()).status_code)
        deleted = first | {"operationId": "delete", "payload": None}
        self.assertEqual(200, self.push(user, deleted).status_code)
        self.assertIsNone(self.push(user, first).json()["acknowledged"][0]["record"]["payload"])

        def pull(version):
            reply = self.client.get("/v1/sync/pull", headers=self.auth(user), params={"syncVersion": version})
            self.assertEqual(200, reply.status_code)
            return reply.json()["changes"]

        self.assertEqual(["shopping_group"], [row["kind"] for row in pull(2)])
        slots = {row["recordId"]: row["payload"] for row in pull(3) if row["kind"] == "meal_plan_slot"}
        self.assertEqual({first["recordId"]: None, second["recordId"]: second["payload"]}, slots)

    def test_personal_deletion_releases_name_but_stale_edits_cannot_resurrect(self):
        user = self.register()
        original = self.personal_op()
        self.assertEqual(200, self.push(user, original).status_code)
        deletion = original | {"operationId": str(uuid.uuid4()), "payload": None}
        self.assertEqual(200, self.push(user, deletion).status_code)
        replay = self.push(user, original)
        self.assertEqual(200, replay.status_code)
        self.assertIsNone(replay.json()["acknowledged"][0]["record"]["payload"])
        self.assertEqual(409, self.push(user, self.personal_op(recipe_id=original["recordId"])).status_code)
        self.assertEqual(200, self.push(user, self.personal_op()).status_code)
        restarted = create_app(self.settings, lambda *args: None, lambda: self.now)
        with restarted.state.store.transaction() as db:
            self.assertEqual(2, db.execute("PRAGMA user_version").fetchone()[0])
            self.assertEqual(1, db.execute("SELECT COUNT(*) FROM records WHERE name_key='my soup' AND payload IS NOT NULL").fetchone()[0])


if __name__ == "__main__":
    unittest.main()
