# Stage one — English voice step interaction

Implemented against `main / 7684149485e2baa3a3808f954e09589e1ad69a55` (Space). This phase adds no SDK, network contract, database migration or timer voice commands.

## Using voice while cooking

The fixed bottom **Use voice** button starts one en-US input round and can interrupt step reading. The question area retains **Read aloud**, detailed status, rejected transcripts and the existing text/AI actions. Recording is disabled while an AI request runs; **Cancel AI request** remains available.

Wide, short windows arrange voice and step actions side by side. While the keyboard is visible in landscape Cooking, the title bar temporarily collapses to keep the voice controls and step button readable. Portrait keeps the vertical bottom area. The Space step card still wraps short text and caps long text with internal scrolling.

| Intent | Exact supported expressions |
| --- | --- |
| Next | `next`, `next step`, `go to the next step` |
| Previous | `previous step`, `go back`, `go to the previous step` |
| Complete this step | `done`, `I'm done`, `I am done`, `I have finished this step`, `I have completed this step`, `complete this step` |
| Read the full current instruction locally | `repeat`, `repeat this step`, `repeat the current step`, `read the current step` |
| Ask AI to explain | `explain`, `explain this step`, `explain the current step` |

Matching ignores case, extra whitespace, curly apostrophes and outside punctuation, and permits one `please` at each end. Only full expressions match. Questions such as `What should I do next?`, negations and compound commands remain ordinary questions. The complete transcript is retained; blank or over-1000-character input is rejected without truncation.

Local step controls and reading do not call the model and work when model configuration is missing or expired. Explanations and ordinary questions retain the existing request identity, context, retry, draft preservation and automatic spoken-answer rules. Ordinary `yes` and `no` are questions, not confirmation authority.

## Confirming a step

Say **Next step** or **I'm done** → a confirmation dialog opens and speaks its question → after successful playback, one confirmation round starts → say **Yes** to advance once. The new instruction is then read. On the last step, confirmation completes the session and reads **Cooking session complete.** once. **Previous step** uses the same confirmation flow; on the first step it only reads a boundary notice.

Confirmation accepts only `yes`, `confirm`, `yes confirm`, `yes continue`, or cancellation `no`, `cancel`, `no cancel`, with the same normalization. Other input stays in the dialog and is never sent to AI. **Confirm**, **Cancel** and **Confirm by voice** remain available. A button-opened step dialog does not start automatic recording. Timer-start dialogs keep their existing button-only behavior.

Only a successful completion callback from the bound confirmation prompt can start the automatic microphone round. Prompt playback has a 30-second deadline; confirmation recognition has a 10-second deadline from its actual start. Failure, cancellation, timeout and no-match stop the chain without retry. Automatic recognition never requests new permission; missing permission leaves the buttons and manual retry available.

**Stop voice** stops recording, playback and the automatic chain while retaining the pending dialog. Cancel preserves the step and timer. Only confirming a step change or completion cancels an active timer; the warning is included in the dialog and spoken prompt. Countdown ticks keep the round valid, while a timer status change invalidates it.

Pending actions have unique confirmation IDs. Voice rounds and speech also carry session, step and context identities. Each final transcript and playback completion is consumed once. Leaving the page, backgrounding the confirmation chain, Activity recreation, configuration changes and cancelling the action invalidate old callbacks. Returning never resumes automatic listening. Ordinary guidance and AI answers never start another recording round.

## Verification record

Synthetic speech verifies orchestration only; it does not establish real microphone, ASR, speaker or end-to-end model performance. Those checks remain for the later device integration phase.

Implementation is concentrated in `CookingVoiceIntent.kt` (pure full-expression parser), `CookingViewModel.kt` (existing step actions, bound rounds, speech purposes and deadlines), `VoiceController.kt` (one main-thread completion outcome per utterance), `CookingVoiceControls.kt` (page-owned device/permission/lifecycle orchestration), and `CookingScreen.kt`/`CookingApp.kt` (fixed actions, cooking-only confirmation UI and small-height window layout).

Offline JVM checks have 305 test records: **290 passed, 15 live tests skipped, 0 failures/errors**. `testDebugUnitTest`, `assembleDebug`, `assembleDebugAndroidTest` and `lintDebug` pass with Gradle `--offline` and all five live-test flags false. Lint reports **0 errors, 6 existing dependency-version warnings and 2 existing dependency hints**.

The instrumented checks use the read-only Pixel_Tablet AVD on Android 16 / API 36, overridden to a phone viewport at 420 dpi. The existing Medium_Phone emulator was retained at its original resolution/font. This covers one emulator/API, not a physical-device or full API compatibility matrix.

The final affected suite, **`ui-final-verified.txt`: 35/35 passed**, covers `CookingVoiceUiTest` (17), `AlphaCookingUiTest` (8), `DirectModelUiTest` (8), and two affected `PrototypeUiTest` cases. Together with the layout runs below, this is **44 successful instrumented executions, 35 distinct cases**. There are **no unresolved failures in the final offline checks**; the remaining verification boundaries are listed below. The Debug APK is ready for the next stage's full offline acceptance.

| Layout run | Viewport | Font scale | Result |
| --- | --- | --- | --- |
| `ui-acceptance-landscape-large.txt` | 914 × 411 dp | 1.8 | 3/3 passed |
| `ui-acceptance-landscape.txt` | 914 × 411 dp | 1.0 | 3/3 passed |
| `ui-acceptance-portrait-large.txt` | 411 × 914 dp | 1.8 | 3/3 passed |

Each layout run covers local command → spoken prompt → one confirmation → next-step reading, actual visible IME with fully visible buttons/minimum touch heights, and long/short step-card scrolling/reset. Metadata confirms `imeVisible: true`; screenshots are synthetic voice/model evidence. The layout matrix uses the same application APK as the final suite; later test-only changes synchronize keyboard hiding and DirectModelUiTest settings/save/send, recorded with both test-APK hashes in the receipt.

Representative screenshots: [portrait 1.0 confirmation](evidence/voice-step-interaction-stage1-2026-10-31/portrait-normal-confirmation.png), [portrait 1.0 keyboard](evidence/voice-step-interaction-stage1-2026-10-31/portrait-normal-keyboard.png), [portrait 1.8 confirmation](evidence/voice-step-interaction-stage1-2026-10-31/portrait-large-confirmation.png), [landscape 1.8 keyboard and fixed actions](evidence/voice-step-interaction-stage1-2026-10-31/landscape-large-keyboard.png). Each tracked image has its original JSON sidecar. Full logs and the remaining long-step, short-step, fallback and question/answer frames remain in the ignored local report directory `app/app/build/reports/voice-step-interaction-20261031`.

Earlier failed attempts are retained in the same report directory and excluded from acceptance totals. They include an initial AI-answer speech queuing regression (queued replies now wait for the running request to end), incorrect substring assertions, portrait-only fixture assumptions, real small-height footer/title-bar clipping, and settings/send test clicks racing keyboard layout changes. The final keyboard helper waits for IME dismissal; direct-request tests also require a new attempt before checking its result. `ui-http-synchronized.txt` separately passes all 401/429/503/malformed-response transitions without any live HTTP.

Real IME display is explicitly enabled only in the keyboard-layout case and reset afterward; other tests retain their hardware-keyboard environment. Hiding the keyboard leaves focus ownership with Compose rather than clearing the native AndroidComposeView. Direct-request cases assert the draft both before and after keyboard hiding; `ui-draft-final.txt` separately verifies editing, cancellation and the same running timer.

Still unverified: real microphone permission/ASR behavior, real TTS engine playback/completion quality, real-provider questions/answers, kitchen noise and speaker/ASR echo, other device/API/keyboard combinations, and the next stage's complete offline acceptance beyond the affected tests. Continuous listening, wake words, Chinese recognition, timer voice control and durable cooking sessions are outside this phase.

## Artifacts

The [tracked verification receipt](evidence/voice-step-interaction-stage1-2026-10-31/verification-receipt.json) contains source hashes, APK sizes/hashes, test identities, raw-log hashes and hashes of the selected images/sidecars. It records the original verification results; exporting this evidence does not represent a new test run. Generated APKs and raw reports remain in the ignored local build directory. The APK paths below are local outputs; build/run commands are in the [app guide](../app/APP_README.md#build-and-run).

`sourceSha256` identifies the verified working-tree bytes; `gitSourceSha256` identifies the repository source bytes after Git line-ending normalization. The source content is identical after CRLF/LF normalization.

| Artifact | SHA-256 |
| --- | --- |
| Debug: `app/app/build/outputs/apk/debug/app-debug.apk` | `77ec42b460a35e6e50107bcf095e8c5b8d6029d34ba5109d7202b3ba80fb80ba` |
| Test: `app/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | `bcfb91980633a51529e1233843336c60401057184e7f1e6c931aa2b9c60983c3` |
