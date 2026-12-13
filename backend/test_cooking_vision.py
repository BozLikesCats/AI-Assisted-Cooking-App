import base64
import copy
import io
import json
import unittest
import uuid

from PIL import Image
from pydantic import ValidationError

from model_api import CookingRequest, VISION_IMAGE_LIMIT, cooking_content
from test_model_api import vision_question


class CookingVisionTest(unittest.TestCase):
    def test_step_changes_and_paused_resumed_timer_history_are_valid_context(self):
        payload = vision_question()
        payload["input"]["recentActions"] = [{"type": action, "stepId": "first"}
            for action in ("TIMER_PAUSED", "TIMER_RESUMED", "STEP_CHANGED")]
        request = CookingRequest.model_validate(payload)
        text = json.loads(request.provider_body())["messages"][1]["content"][0]["text"]
        self.assertEqual(payload["input"]["recentActions"], json.loads(text)["recentActions"])

    def test_pixels_are_content_blocks_with_ordered_metadata_not_text_json(self):
        for count in (1, 3):
            payload = vision_question(count)
            request = CookingRequest.model_validate(payload)
            body = json.loads(request.provider_body())
            blocks = body["messages"][1]["content"]
            self.assertNotIn("images", json.loads(blocks[0]["text"]))
            for index, image in enumerate(payload["input"]["images"]):
                metadata = json.loads(blocks[1 + index * 2]["text"])
                self.assertEqual(image["imageId"], metadata["imageId"])
                self.assertEqual("current" if index == count - 1 else "history", metadata["role"])
                self.assertNotIn("dataBase64", metadata)
                self.assertEqual("data:image/jpeg;base64," + image["dataBase64"],
                                 blocks[2 + index * 2]["image_url"]["url"])
            prompt = body["messages"][0]["content"]
            self.assertNotIn("There is no image or video evidence", prompt)
            self.assertIn("Always set proposedAction to null", prompt)

    def test_rejects_missing_excess_duplicate_and_mismatched_photos(self):
        cases = [vision_question(0), vision_question(4)]
        for field, value in (("imageId", None), ("sessionId", str(uuid.uuid4())), ("stepId", "other"),
                             ("previewId", "other"), ("role", "current")):
            payload = vision_question(3)
            payload["input"]["images"][0][field] = value or payload["input"]["images"][-1][field]
            cases.append(payload)
        legacy = vision_question()
        legacy["promptVersion"] = "cooking-session-v4"
        cases.append(legacy)
        for payload in cases:
            with self.subTest(payload_id=payload["requestId"]), self.assertRaises(ValidationError):
                CookingRequest.model_validate(payload)

    def test_validates_real_jpeg_pixels_size_and_encoding(self):
        buffer = io.BytesIO()
        Image.new("RGB", (1281, 1)).save(buffer, "JPEG")
        png = io.BytesIO()
        Image.new("RGB", (2, 2)).save(png, "PNG")
        invalid = ["not base64", base64.b64encode(b"not an image").decode(),
                   base64.b64encode(b"x" * (VISION_IMAGE_LIMIT + 1)).decode(),
                   base64.b64encode(buffer.getvalue()).decode(), base64.b64encode(png.getvalue()).decode()]
        for encoded in invalid:
            payload = vision_question()
            payload["input"]["images"][0]["dataBase64"] = encoded
            with self.subTest(length=len(encoded)), self.assertRaises(ValidationError):
                CookingRequest.model_validate(payload)
        payload = vision_question()
        jpeg = base64.b64decode(payload["input"]["images"][0]["dataBase64"])
        payload["input"]["images"][0]["dataBase64"] = base64.b64encode(jpeg[:-50]).decode()
        with self.assertRaises(ValidationError):
            CookingRequest.model_validate(payload)

    def test_vision_answers_preserve_bilingual_memory_but_cannot_control_cooking(self):
        payload = vision_question(3)
        payload["promptVersion"] += "-bilingual"
        request = CookingRequest.model_validate(payload)
        content = {"message": "The current image is blurred. Retake it from above.",
                   "messageZh": "当前照片模糊，请从上方重新拍摄。", "proposedAction": None, "memoryQuotes": []}
        self.assertEqual(content, cooking_content(copy.deepcopy(content), request))
        for action in ({"type": "NEXT_STEP"}, {"type": "START_TIMER"}):
            with self.assertRaises(ValueError):
                cooking_content(content | {"proposedAction": action}, request)
