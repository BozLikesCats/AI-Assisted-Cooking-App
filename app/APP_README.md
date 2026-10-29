# AI-assisted Cooking — Android app

Open **`Group_26/app`** in Android Studio. This is the Gradle project root; its `app/` child is the application module.

## Build and run

1. Select **JDK 17** as the Gradle JVM and install Android SDK platform 36. The minimum device API is 26.
2. Let Android Studio create ignored `local.properties` with your SDK path.
3. Sync Gradle and run the **app** configuration on an emulator or device.

From this directory, with `JAVA_HOME` pointing to JDK 17, run offline checks in a PowerShell session:

```powershell
$env:THEMEALDB_LIVE_TESTS = "false"
$env:CUISINE_LIVE_TESTS = "false"
$env:PANTRY_LIVE_TESTS = "false"
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

On macOS/Linux use `sh ./gradlew`. Dependencies are pinned in `gradle/libs.versions.toml`. The APK is at `app/build/outputs/apk/debug/app-debug.apk`; reports are under `app/build/reports/`. Build outputs, IDE settings and machine-specific paths are ignored. See [dependency and licence notes](THIRD_PARTY.md).

## Android Studio Run button is disabled

Open `Group_26/app`, not the repository root or `Group_26/app/app`. Choose JDK 17 under **Settings → Build, Execution, Deployment → Build Tools → Gradle**, then **File → Sync Project with Gradle Files**. Select the generated **app** configuration and a device. If the configuration is missing after a successful sync, create an **Android App** run configuration using the imported application module. An empty Module selector means the Gradle project has not been imported successfully.

## Current behaviour

- Browse searches TheMealDB by name and category. Saved cuisines filter candidates; time and diet selections classify recipes as passing current rules, needing confirmation, or excluded.
- Ingredients queries independently from Browse. Add food, then choose Find to combine ingredient candidates with saved preferences and show matching and missing ingredient names.
- Checks run in batches of 20, up to 60 candidates. Continue manually; failed batches can be retried. Time and nutrition data may be missing, so uncertain results are labelled explicitly.
- Preferences are saved for the current session. Flavour sorting and advanced preference fields are not applied. Rotation and navigation retain state; process death resets it.
- Opening a recipe preserves its source instructions. Review and confirm the steps before entering Cooking. Missing original text cannot start a cooking session.
- Cooking supports manual step controls, timers, voice input and explicit AI questions. AI never advances a step automatically. Current AI setup and limitations are in [App-to-model direct API](../docs/alpha-direct-api.md); the production app does not use the Python gateway.
- Saved remains a labelled empty screen. Room repositories exist, but favourites and preference persistence are not connected to these screens.
- Settings → Developer tools → Prototype states provides isolated demonstrations using fixed dependencies.

Recipe searches do not require a model key. Network failures never fall back to sample recipes. Existing ingredients are matched by name, not quantity; missing ingredient counts do not verify amounts or dietary certification.

## Offline device checks

`IsolatedTestRunner` installs fixed recipe, AI and device dependencies before an Activity starts. With an idle test emulator running:

```powershell
$runId = "offline-" + [guid]::NewGuid().ToString("N")
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.runId=$runId"
```

Use `-Pandroid.testInstrumentationRunnerArguments.class=package.Test#method` to select a test. Optional screenshot checks use `tools/verify_ui.py`; write output under `app/build/reports/ui`, and supply `--adb`, `--device` and `--output`. The helper restores display and keyboard settings. `tools/check_process_restore.py` separately checks loss of session state after process death; Activity recreation is a different check.

## Optional real-service verification

Normal tests do not call real services. `CuisineLiveTest` and `PantryLiveTest` each require their corresponding environment flag above to be explicitly set to `true`. Each allows at most 12 read-only JSON requests, stops on failure, and does not call AI or download images. A skipped or failed live check is not evidence of online success.

`TheMealDbLiveApiTest` is a separate exploratory suite, enabled only by `THEMEALDB_LIVE_TESTS=true`; it includes image requests and is not part of the bounded preference checks. Never enable it inadvertently during offline validation. Restore the flags to `false` after any intentional live run.
