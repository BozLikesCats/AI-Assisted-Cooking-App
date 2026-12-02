import unittest
import json
from model_api import IngredientVoiceRequest, ingredient_voice_content


def request(language="zh-CN", text="请添加番茄", previous=None, version="ingredient-voice-v2", specified=None):
    return IngredientVoiceRequest.model_validate({
        "schemaVersion": 1, "requestId": "00000000-0000-0000-0000-000000000001",
        "operation": "interpretIngredients", "promptVersion": version,
        "context": {"inputRevision": 1},
        "input": {"transcript": text, "language": language, "previousIngredients": previous or [],
                  **({"specifiedAttributes": specified} if specified is not None else {})},
    })


class IngredientVoiceTests(unittest.TestCase):
    def test_native_output_and_canonical_catalogue_names(self):
        for language, text, display in (("zh-CN", "请添加番茄", "番茄"), ("en-US", "Add tomato", "tomato")):
            with self.subTest(language=language):
                req = request(language, text)
                result = {"ingredients": [{"name": "tomato", "displayName": display}]}
                self.assertEqual(result, ingredient_voice_content(result, req))
                self.assertEqual({"transcript": text, "language": language, "previousIngredients": []},
                                 json.loads(json.loads(req.provider_body())["messages"][1]["content"]))

    def test_search_contract_keeps_unspecified_and_unrestricted_distinct(self):
        req = request(text="十五到二十分钟，可以不限制菜系", version="ingredient-voice-v3", specified=["ingredients"])
        criteria = {"ingredients": None, "cuisines": [], "time": {"minMinutes": 15, "maxMinutes": 20},
                    "difficulties": None, "flavors": None, "diets": None}
        self.assertEqual(criteria, ingredient_voice_content(criteria, req))
        payload = json.loads(json.loads(req.provider_body())["messages"][1]["content"])
        self.assertEqual(["ingredients"], payload["specifiedAttributes"])
        for invalid in ({**criteria, "time": {"minMinutes": 30, "maxMinutes": 20}},
                        {**criteria, "time": {"minMinutes": None, "maxMinutes": "20"}},
                        {**criteria, "diets": ["Unrecognized diet"]}, {**criteria, "results": []}):
            with self.assertRaises(ValueError):
                ingredient_voice_content(invalid, req)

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
