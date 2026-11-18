import asyncio
import unittest

from fastapi.responses import JSONResponse
import httpx

from phase5_ai_smoke import OrderedCalls, ROUTES


class OrderedCallsTest(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.forwarded = []
        self.status = 200
        self.started = asyncio.Event()
        self.release = asyncio.Event()
        self.release.set()

        async def app(scope, receive, send):
            self.forwarded.append(scope["path"])
            self.started.set()
            await self.release.wait()
            await JSONResponse({"requestId": "fixture-id", "content": {"secret": "excluded"}},
                               status_code=self.status)(scope, receive, send)

        self.gate = OrderedCalls(app)
        self.client = await self.enterAsyncContext(httpx.AsyncClient(
            transport=httpx.ASGITransport(app=self.gate), base_url="http://127.0.0.1"))

    async def test_four_ordered_calls_use_each_slot_once_and_report_metadata(self):
        for path in ROUTES:
            self.gate.arm(path)
            self.assertEqual(200, (await self.client.post(path)).status_code)
        self.assertEqual(list(ROUTES), self.forwarded)
        self.assertEqual(4, len(self.gate.records))
        self.assertNotIn("content", self.gate.records[0])
        self.assertEqual("fixture-id", self.gate.records[0]["requestId"])
        with self.assertRaises(RuntimeError):
            self.gate.arm(ROUTES[0])
        self.assertEqual(409, (await self.client.post(ROUTES[0])).status_code)
        self.assertEqual(4, len(self.forwarded))

    async def test_unexpected_operation_stops_the_run(self):
        self.gate.arm(ROUTES[0])
        self.assertEqual(409, (await self.client.post(ROUTES[1])).status_code)
        self.assertEqual(409, (await self.client.post(ROUTES[0])).status_code)
        self.assertEqual([], self.forwarded)

    async def test_concurrent_duplicate_is_rejected_before_forwarding(self):
        self.release.clear()
        self.gate.arm(ROUTES[0])
        first = asyncio.create_task(self.client.post(ROUTES[0]))
        try:
            await asyncio.wait_for(self.started.wait(), 2)
            self.assertEqual(409, (await self.client.post(ROUTES[0])).status_code)
        finally:
            self.release.set()
        self.assertEqual(200, (await first).status_code)
        self.assertEqual([ROUTES[0]], self.forwarded)
        with self.assertRaises(RuntimeError):
            self.gate.arm(ROUTES[1])

    async def test_failure_blocks_remaining_operations(self):
        self.status = 504
        self.gate.arm(ROUTES[0])
        self.assertEqual(504, (await self.client.post(ROUTES[0])).status_code)
        self.assertEqual(409, (await self.client.post(ROUTES[1])).status_code)
        with self.assertRaises(RuntimeError):
            self.gate.arm(ROUTES[1])
        self.assertEqual([ROUTES[0]], self.forwarded)
