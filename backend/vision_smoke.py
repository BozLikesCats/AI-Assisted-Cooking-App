"""Explicit real-provider check: one current JPEG and up to two earlier JPEGs."""
import argparse
import asyncio
import base64
import json
import os
from pathlib import Path
import time
import uuid

from model_api import CookingRequest, ModelSettings, ModelStudio, VISION_PROMPT_VERSION, cooking_content, model_reply


async def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("current", type=Path)
    parser.add_argument("--history", type=Path, nargs="*", default=[])
    parser.add_argument("--question", default="What is visible now, and what changed from the earlier photos?")
    args = parser.parse_args()
    if len(args.history) > 2:
        parser.error("At most two history images are allowed.")
    settings = ModelSettings.environment(os.environ)
    if settings is None or settings.expired(time.time()):
        parser.error("Configure the existing account AI environment, including a valid key, limits and cutoff. No request was sent.")
    session = str(uuid.uuid4())
    paths = [*args.history, args.current]
    images = [{"imageId": str(uuid.uuid4()), "sessionId": session, "previewId": "vision-smoke",
               "stepId": "observe", "capturedAt": int(path.stat().st_mtime * 1000),
               "role": "current" if index == len(paths) - 1 else "history", "mediaType": "image/jpeg",
               "dataBase64": base64.b64encode(path.read_bytes()).decode("ascii")}
              for index, path in enumerate(paths)]
    instruction = "Observe the current food and compare only visible changes with the earlier photos."
    request = CookingRequest.model_validate({"schemaVersion": 1, "requestId": str(uuid.uuid4()),
        "operation": "askCooking", "promptVersion": VISION_PROMPT_VERSION + "-bilingual",
        "context": {"previewId": "vision-smoke", "stepId": "observe", "contextGeneration": 1},
        "input": {"question": args.question, "title": "Cooking photo verification", "rawText": instruction,
                  "currentInstruction": instruction, "timerStatus": "WAITING", "timerIsDemonstration": False,
                  "timerRemainingSeconds": None, "startCondition": None, "timerSeconds": None,
                  "ingredients": [], "steps": [{"id": "observe", "instruction": instruction}],
                  "history": [], "currentStepNumber": 1, "images": images}})
    model = ModelStudio(settings)
    started = time.monotonic()
    try:
        reply = model_reply(await model.complete(request.provider_body(), 25), request, cooking_content)
        print(json.dumps({"images": len(images), "model": reply["model"],
                          "elapsedMs": int((time.monotonic() - started) * 1000),
                          "usage": reply["usage"], "content": reply["content"]}, ensure_ascii=False, indent=2))
    finally:
        await model.close()


if __name__ == "__main__":
    asyncio.run(main())
