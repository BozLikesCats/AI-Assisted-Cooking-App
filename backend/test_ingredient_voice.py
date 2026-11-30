import unittest
import json
from model_api import IngredientVoiceRequest, ingredient_voice_content


def request(language="zh-CN", text="请添加番茄", previous=None):
    return IngredientVoiceRequest.model_validate({
        "schemaVersion": 1, "requestId": "00000000-0000-0000-0000-000000000001",
        "operation": "interpretIngredients", "promptVersion": "ingredient-voice-v2",
        "context": {"inputRevision": 1},
        "input": {"transcript": text, "language": language, "previousIngredients": previous or []},
    })


class IngredientVoiceTests(unittest.TestCase):
    def test_native_output_and_canonical_catalogue_names(self):
        for language, text, display in (("zh-CN", "请添加番茄", "番茄"), ("en-US", "Add tomato", "tomato")):
            with self.subTest(language=language):
                req = request(language, text)
                result = {"ingredients": [{"name": "tomato", "displayName": display}]}
                self.assertEqual(result, ingredient_voice_content(result, req))
                self.assertEqual(req.input.model_dump(), json.loads(json.loads(req.provider_body())["messages"][1]["content"]))

    def test_rejects_foreign_input_and_context(self):
        for language, text, previous in (("zh-CN", "Add tomato", []), ("en-US", "添加番茄", []), ("zh-CN", "添加番茄", ["tomato"])):
            with self.assertRaises(ValueError):
                request(language, text, previous)

    def test_rejects_foreign_output_duplicates_and_old_schema(self):
        req = request()
        for invalid in ({"englishText": "Add tomatoes", "ingredients": []},
                        {"ingredients": [{"name": "tomato", "displayName": "tomato"}]},
                        {"ingredients": [{"name": "番茄", "displayName": "番茄"}]},
                        {"ingredients": [{"name": "tomato", "displayName": "番茄"}] * 2},
                        {"ingredients": [{"name": "tomato", "displayName": "番茄 tomato"}]}):
            with self.assertRaises(ValueError):
                ingredient_voice_content(invalid, req)
