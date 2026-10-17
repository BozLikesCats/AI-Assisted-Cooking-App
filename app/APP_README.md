# AI-assisted Cooking — Week 06 UI prototype

Open **this directory** (`Group_26/app`) in Android Studio. It is the Gradle project root; its `app/` child is the application module.

## Build and run

1. Select JDK 17 as the Gradle JVM.
2. Use Android SDK platform 36 and Build Tools 35.0.0. Minimum runtime is API 26; device validation currently uses API 36.
3. Let Android Studio create ignored `local.properties` with your SDK path.
4. Sync Gradle and run the `app` configuration on an emulator.

From this directory, with JAVA_HOME pointing to JDK 17:

```powershell
.\gradlew.bat assembleDebug lintDebug testDebugUnitTest
.\gradlew.bat connectedDebugAndroidTest
```

On macOS/Linux use `sh ./gradlew` (or mark the wrapper executable). Versions are pinned in `gradle/libs.versions.toml`. The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`; build outputs, IDE files and machine-specific paths are ignored.

## Android Studio Run button is disabled

The Android project is one directory below the repository root:

```text
Group_26/                 repository and course documents
  app/                    OPEN THIS directory in Android Studio
    settings.gradle.kts
    gradlew.bat
    app/                  application module, not the directory to open
      build.gradle.kts
      src/
```

1. Choose **File → Open**, select `Group_26/app`, and open it as a project. Use a new window if another project is already open.
2. In **Settings → Build, Execution, Deployment → Build Tools → Gradle**, choose JDK 17 as the Gradle JDK. On the current development machine it is listed as `ms-17`. The IDE's bundled JDK and the Gradle JDK are separate settings.
3. Wait for Gradle sync to finish. If it did not start, use **File → Sync Project with Gradle Files**.
4. Select the generated **app** configuration and a device, then press Run. The window should identify the Android project as **AI-assisted Cooking**.
5. If sync succeeded but the configuration is missing, use **Run → Edit Configurations → + → Android App**, select the imported application module, and keep **Launch: Default Activity**. An empty Module selector means the Android project has not been successfully imported; fix sync first.

On 2026-10-13, the disabled Run button was traced to the repository root being opened as a plain Java module (`Group_26.iml`) without a linked Gradle project. Rebuilding the actual Android project succeeded; installing its APK and launching `com.group26.aicooking/.MainActivity` on the existing API 36 phone emulator returned `Status: ok`. Local IDE settings for the correct project select the installed JDK 17 and remain ignored by Git.

On the same machine, an attempt to open the correct project through `studio64.exe` returned exit code 6 with `DirectoryLock$CannotActivateException` and a local socket connection error. The running IDE did not receive the request. In this situation, use **File → Open inside the existing Android Studio window** and select the project directory above; launching the executable again does not establish that the project was opened. Gradle sync and the generated app run configuration still need to be confirmed in the IDE.

## Implemented now

- Home, recipe search/category filtering, recipe details, cooking walkthrough, preferences and ingredient suggestions.
- Shared components, six routes, back navigation and loading/empty/error/retry states.
- Four original fixed recipe fixtures and original Compose Canvas illustrations.
- Explicit cooking-step and timer-preview confirmations. Explain/Repeat/preset answers never advance a step.
- In-memory preference editing and simple ingredient-name matching against fixtures.
- ViewModels retain choices during navigation and rotation.

Every screen identifies the sample-data prototype. AI replies are preset, the timer is a static preview and voice buttons explain that voice is not connected. The data layer can call TheMealDB, but the current screens still use fixed fixtures and make no HTTP requests. No microphone, alarm or notification permission is required. Cold launch/process death resets in-memory choices.

Connecting TheMealDB results to the UI, real LLM calls, AI enrichment/review, Room-backed favorites, STT/TTS, real countdowns and background speech remain scheduled work.

## Explore TheMealDB responses

Normal unit tests use fixed JSON and do not require a network. `TheMealDbLiveApiTest` is an optional exploratory test that calls the real public API, prints each raw JSON response, and then verifies that Retrofit can convert it to the matching DTO. It covers name and first-letter search, ID and random lookup, category/area/ingredient lists, all three free filters, meal images and ingredient images.

In Android Studio, open `TheMealDbLiveApiTest.kt`, set the test run configuration environment variable `THEMEALDB_LIVE_TESTS=true`, and run the class. Expand a test's **Standard output** to see its JSON.

From PowerShell in this directory:

```powershell
$env:THEMEALDB_LIVE_TESTS = "true"
.\gradlew.bat :app:testDebugUnitTest --tests "*TheMealDbLiveApiTest" --rerun-tasks --info
Remove-Item Env:THEMEALDB_LIVE_TESTS
```

The live tests are skipped during an ordinary build so temporary network or service failures do not make stable unit tests fail. They use the public development key `1`; TheMealDB states that a supporter key is required before public app-store release.

## Demonstrate

1. Home → Browse recipes → search `tomato` → Garden tomato soup → Start cooking.
2. Explain / Repeat: Step 1 stays selected. Complete step → Cancel: no movement. Complete step → Confirm: Step 2.
3. Confirm timer condition → Yes, preview timer → Preview timer ending: Step 2 remains selected. No countdown or audio runs.
4. Home → What can I cook? → add `tomato` or `garlic` → Find sample recipes → choose a result.
5. Preferences → choose options → Save preferences: session-only feedback is shown.
6. Recipes → unmatched search → empty state. Preview loading error → Try again → recovery.

## Reproduce screenshots

Gradle connected tests can uninstall the app and remove its screenshots. Build both APKs and use the helper to retain evidence on an existing emulator:

```powershell
.\gradlew.bat assembleDebug assembleDebugAndroidTest
python tools/verify_ui.py --adb "<SDK>/platform-tools/adb.exe" --device emulator-5554 --output ../docs_we_add/assets/week-06/phone
python tools/verify_ui.py --adb "<SDK>/platform-tools/adb.exe" --device emulator-5554 --output ../docs_we_add/assets/week-06/phone --large-font
```

The helper installs this project's debug/test APKs, temporarily enables the soft-keyboard setting, optionally sets font scale to 1.3, runs tests and exports original PNGs. It restores settings in `finally`. Substitute your SDK path and emulator serial. Python 3 standard library is sufficient.

See [UI design and evidence](../docs_we_add/week-06-ui-design.md), [full development plan](../docs_we_add/development-plan.md) and [dependency notes](THIRD_PARTY.md).
