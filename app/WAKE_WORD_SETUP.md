# Hey Cookie wake word assets

The Android library is based on [sherpa-onnx v2.0.3](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.3) (Apache-2.0). `app/libs/sherpa-onnx-2.0.3-kws.aar` was made from the official `sherpa-onnx-2.0.3.aar` by retaining its classes and metadata plus `libonnxruntime.so` and `libsherpa-onnx-jni.so` for `arm64-v8a` and `x86_64`. The original AAR's published SHA-256 is `4c766e2e74c9d33d595338c21fe3b305c73ba45d47e96a235675c33142a2ec50`. The trimmed AAR's SHA-256 is `cdbfe3276b115e02967c84d2e0edb204612459f7881c1f20cb1e504662e7eccf`.

The files in `app/src/main/assets/kws/` come from the [English GigaSpeech KWS model](https://github.com/k2-fsa/sherpa-onnx/releases/tag/kws-models). Its README declares Apache-2.0. Only the int8 encoder, decoder, joiner and `tokens.txt` are packaged. `hey_cookie.txt` contains the BPE tokens for `HEY COOKIE` using the model's token vocabulary and the upstream [keyword format](https://k2-fsa.github.io/sherpa/onnx/kws/index.html).

Wake-word detection runs only while the cooking page is foregrounded. Android `SpeechRecognizer` still handles full speech transcription. The packaged native library supports 64-bit ARM phones and x86-64 emulators; other ABIs require adding the corresponding official native libraries.

The detector uses eight active search paths and a keyword boost of `3.0` to retain softer/quickly spoken candidates, with an acoustic threshold of `0.35` to reject similar phrases. A half-second microphone buffer accommodates decoder/GC stalls without waiting to fill the buffer. Cancellation only ends its own listening round, so a late initializer cannot disable a newly started listener.

To try it, open a recipe and enter the cooking page, then allow microphone access. While no voice interaction is active, say "Hey Cookie", wait for the beep and the recording state, then speak the request. The existing Use voice button remains available for manual input. Wake-word listening pauses during speech recognition and text-to-speech and stops when the cooking page leaves the foreground.

`CookieModelSmokeTest` checks model/JNI loading, cancellation during initialization, and streaming detection of normal/fast/slow synthesized wake phrases at several volume levels, plus similar phrases, silence and noise. The 16 kHz mono PCM fixtures under `app/src/androidTest/assets/wake/` were generated with the Windows Microsoft Zira Desktop voice at rates `0`, `3` and `-2`. The negative sample says "Hey Google. Hey cooking. The cookie is ready. Set a timer for two minutes." These test assets are excluded from the production APK.

The model and JNI loading were tested on a Pixel 9 x86-64 emulator. Synthesized samples do not establish accuracy for real accents, distant/very quiet speech or kitchen noise; microphone handoff still needs live audio on the target phone or an emulator with a working microphone. The debug APK includes both supported ABIs and is about 80 MiB.
