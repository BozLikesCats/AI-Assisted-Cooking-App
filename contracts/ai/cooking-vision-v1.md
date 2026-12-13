# Cooking photo questions

The production account route remains `POST /v1/ai/askCooking`. Requests with a current photo use
`cooking-session-v4-vision-v1`, with the existing `-bilingual` suffix when needed. Ordinary text
questions keep `cooking-session-v4` and its existing controls and compatibility behavior.

The app captures a photo first. The user types or dictates a question and explicitly sends it.
Dictating a photo question fills the editor; it does not automatically upload the photo.

## Images and ordering

The existing input adds `images`, containing one current photo and zero to two earlier photos.
Each entry has `imageId`, `sessionId`, `previewId`, `stepId`, `capturedAt` (Unix milliseconds),
`role` (`history` or `current`), `mediaType` (`image/jpeg`) and `dataBase64` (without a data URL prefix).
IDs are UUIDs for images and cooking sessions. The preview and step must match the request context.
All images must come from the same cooking session. IDs must be unique and the current image is last.
Earlier images are in capture order, oldest first.

The backend sends separate text and `image_url` content blocks to the provider. Encoded image data
does not appear in the text payload or text conversation history. Each image is preceded by its metadata.

Images have a maximum edge of 1280 pixels and a maximum encoded JPEG file size of 160 KiB.
The Android encoder starts at quality 85 and reduces quality/size as needed. Requests are capped at
1 MiB including Base64 and JSON; the provider request has an additional 64 KiB allowance for its prompt.
Ordinary AI requests and provider responses retain the existing 256 KiB limit. The reverse proxy must
accept at least 1 MiB; the repository's 2 MiB deployment sample already does.

## State and retries

Only the latest two submitted images per step are kept, as compressed bytes in the existing cooking
ViewModel. A photo is bound to a session and step when captured. Merely capturing or rejecting an invalid
question does not add history. A submission selects earlier images before adding the current image.
Duplicates are removed by imageId, not requestId.

Closing the camera, rotating, or normally backgrounding the activity does not clear the independent attachment
or image history. Switching steps clears an unsent attachment and selects that step's history; returning to an
earlier step restores its two most recent photos. Finishing, ending, restarting, signing out, or process death
clears photos. There is no disk storage, cloud image library, or cross-process session restoration.

Manual retry uses the exact original image IDs, image bytes, question and timer snapshot, with a new requestId
and retryOfRequestId. It does not select history again. Editing the question/attachment, changing step/session,
or changing timer status invalidates an old retry. A countdown tick does not clear the photo history.

## Replies and errors

Reply fields remain `message`, optional `messageZh`, `memoryQuotes`, and `proposedAction`.
Visual replies must have `proposedAction: null`, checked by both server and app. Replies describe current
observations, visible changes, and a short suggestion in the existing chat. Blurred, obstructed, or incomparable
photos require an explicit uncertainty statement and a useful retake suggestion.

Explicit local controls such as starting a timer or moving to the next step do not upload a photo or add photo
history. Timer controls preserve the current attachment; changing steps clears it. Pure text controls are unchanged.
An old backend's 422 fails the photo request explicitly and preserves the input; the app never silently removes images
and calls a text model. This failure does not change the cached compatibility behavior of later text requests.

## Verification

From `backend`, using its configured Python environment:

```powershell
.\build\venv\Scripts\python.exe -m unittest -v test_service test_model_api test_cooking_vision
```

From `app`:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.group26.aicooking.CookingPhotoEncoderTest,com.group26.aicooking.CookingPhotoUiTest"
```

`CookingPhotoTest` checks history, retry identity, local controls, action rejection and late-result isolation.
`AccountCookingCompatibilityTest` checks that photo failures never discard images or poison text compatibility.
The backend tests inspect actual JPEG bytes in multi-image provider content blocks, validate corrupt/oversized
images and confirm that response limits stay unchanged. Device tests exercise actual Bitmap encoding and the
capture → question editor → send → history flow. These controlled responses verify the integration, not model quality.

For a real-provider check, configure the existing private account AI environment, then provide JPEGs within the
limits above (history oldest first). These commands make actual model calls and print the validated reply and usage:

```powershell
.\build\venv\Scripts\python.exe vision_smoke.py current.jpg
.\build\venv\Scripts\python.exe vision_smoke.py current.jpg --history earlier1.jpg earlier2.jpg --question "Are the onions more translucent now?"
```

Repeat the three-image case with a visibly different current image to assess whether the observation follows the
pixels rather than the question alone. Record clarity, identity/order, reply format and latency before rollout.
Missing credentials or an invalid/expired configuration stops the check before sending a request.

The existing model's published visual-input support and payload format are described in
[Model Studio model documentation](https://help.aliyun.com/zh/model-studio/text-generation-model/)
and [image understanding documentation](https://help.aliyun.com/zh/model-studio/vision/).
Deploy the updated backend before distributing the photo-enabled Android app.
