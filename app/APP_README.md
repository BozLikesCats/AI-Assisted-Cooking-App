# AI-assisted Cooking

## Local preferences and saved recipes — 2026-10-25

The production app now uses the existing Room 2.7.2 dependency for device-local
storage. No account or server setup is required for these features.

- Preferences → choose options → **Save preferences** persists time, flavors,
  dietary preferences and cuisines. **Clear selections** changes the draft;
  save again to persist the reset. Loading/write failures show retry guidance
  without overwriting the last saved values. Preference-based search remains
  separate work; this update stores the choices without claiming filtering is connected.
- Recipe details → **Save recipe** stores the full recipe text, ingredients,
  source/version and metadata. **Saved** lists the copies and opens them offline.
  Images still use the existing image cache and may be unavailable offline.
- After checking/editing and confirming a recipe, the cooking page offers
  **Save recipe / Update saved recipe**. This explicitly stores the accepted
  steps, timer definitions, conditions and source provenance. Reopening it from
  Saved and choosing **Review & start** restores those edits for a new session.
  Network refreshes do not overwrite a saved copy. Removing a saved copy asks
  for confirmation and does not change an active cooking snapshot.

`CookingDatabase` creates `cooking.db` in Android's private database directory.
Version 1 has one `preferences` row and `saved_recipes` keyed by recipe ID;
repeated saves update that recipe instead of adding duplicates. The Room schema
is included under `app/schemas/`. Reads/writes are asynchronous; the Saved list
observes database changes. Future schema/payload changes require a migration;
destructive fallback is intentionally disabled. Clearing app data or uninstalling
removes this local data. There is no account/cloud synchronization or persistence
of an active timer, cooking position or unfinished review draft in this change.

Verification: 168 JVM tests passed, 12 optional live-API cases skipped; two API 36
emulator tests passed using real disk-backed Room and fixed network/device inputs.
They cover database close/reopen, duplicate saves, reset/removal, offline Saved
navigation and edited-step restoration into cooking. Three JVM tests also cover
read/write failures, edits during an in-flight save and snapshot serialization.
Debug/test APKs and Lint pass. Emulator screenshots and logs are local build
artifacts under `app/build/room-verification/`. Two existing search-test calls
were corrected to use the current `RecipeDataSource` adapter so the suite compiles.

Explicit prototype/test dependencies keep their isolated, nonpersistent mode;
the Room tests inject a separate database and clean up only that test database.

## Historical Week 06 prototype notes

Current scope: [P06 execution baseline](../docs_we_add/p06-execution-baseline.md), [complete approved plan](../docs_we_add/week-06-p06-plan.md), and [actual implementation/verification record](../docs_we_add/week-06-p06-progress.md). The expanded W6 implementation is in progress; visual/feedback samples and isolated scenarios are implemented, while the full behavior/layout acceptance is still being checked.

Open **this directory** (`Group_26/app`) in Android Studio. It is the Gradle project root; its `app/` child is the application module.

## Build and run

1. Select JDK 17 as the Gradle JVM.
2. Use Android SDK platform 36 and Build Tools 35.0.0. Minimum runtime is API 26; device validation currently uses API 36.
3. Let Android Studio create ignored `local.properties` with your SDK path.
4. Sync Gradle and run the `app` configuration on an emulator.

From this directory, with JAVA_HOME pointing to JDK 17:

```powershell
$previousLiveTests = $env:THEMEALDB_LIVE_TESTS
try {
    $env:THEMEALDB_LIVE_TESTS = "false"
    .\gradlew.bat --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
} finally {
    if ($null -eq $previousLiveTests) { Remove-Item Env:THEMEALDB_LIVE_TESTS -ErrorAction SilentlyContinue }
    else { $env:THEMEALDB_LIVE_TESTS = $previousLiveTests }
}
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

- Browse, What can I cook and Saved bottom navigation; Preferences/Settings top entries. Production Saved now uses Room as described above.
- Recipe search/category filtering, source-labelled details, local Review editing and cooking walkthrough.
- Shared components, real page frame, back navigation and loading/empty/error/retry states.
- Online Browse backed by TheMealDB, including name search, server categories, lazy detail lookup and recipe photos. Fixed recipes and Compose illustrations remain only for explicit tests/prototype scenarios.
- Explicit cooking-step and timer-preview confirmations. Explain/Repeat/preset answers never advance a step.
- Preference drafts with explicit local persistence; simple ingredient-name matching against recipes loaded in the session.
- ViewModels retain choices during navigation and rotation.
- Review keeps draft/source provenance by stable step ID. Confirmation hands an independent in-memory snapshot to Cooking; duplicate submissions preserve progress and a new edited demo requires replacement confirmation.
- Cooking offers a local visual sample, explicit pause/resume/close and feedback tied to one observation. Leaving or rotating pauses observation; feedback never changes the cooking step. Wide layouts depend on measured content space and font scale.
- Settings → Prototype states opens isolated normal/failure scenarios and timer, voice and permission component displays. They share production page components and page frames, but never the main-flow ViewModels.

Production Browse requests TheMealDB immediately, debounces name searches by 300 ms, and cancels superseded requests. Category-only results load full details when opened. Failures show retry controls and never fall back to local recipe samples. The source's exact instructions are preserved; nonempty source paragraphs seed the editable review without inferring times or timer conditions. Cold launch/process death resets in-memory choices.

AI preparation is a separate explicit action using the gateway configured in Settings. The online recipe list and manual review do not require that gateway. Saved recipes and preferences use Room; active-session persistence and background reminders remain separate work.

Online browsing uses the existing public educational API key. Initial Browse loads the API's default name-search collection, not the full database; name search and category selection make new requests. Ingredient matching currently uses the recipes loaded in the session, not a search of the full remote database. Unsaved recipe text is session-only; explicitly saved copies persist in Room, and Coil caches downloaded photos. API results do not provide a verified total cooking time.

Unit tests use an HTTP interceptor or injected fixed source. To opt into the real recipe/image service on an emulator while keeping AI, camera and voice substituted, install both APKs and run:

```powershell
adb shell am instrument -w -e onlineRecipes true -e runId online-recipes-unique-id -e class com.group26.aicooking.PrototypeUiTest#onlineRecipesSearchCategoryDetailsAndCooking com.group26.aicooking.test/com.group26.aicooking.IsolatedTestRunner
```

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

1. Browse → search `Arrabiata` → open an online recipe → Review & start → check the original instructions → Confirm & start demo.
2. Explain / Repeat: Step 1 stays selected. Complete step → Cancel: no movement. Complete step → Confirm: Step 2.
3. Confirm timer condition → Yes, preview timer → Preview timer ending: Step 2 remains selected. No countdown or audio runs.
4. Bottom What can I cook → add `tomato` or `garlic` → Find sample recipes → choose a result → Review.
5. Preferences → choose options → Save preferences: production saves on this device; isolated prototype dependencies remain session-only.
6. Browse → unmatched search → empty state. If the network request fails, restore connectivity and choose Try again. Isolated error demonstrations remain in Settings → Developer tools → Prototype states.

## Reproduce screenshots

Gradle connected tests can uninstall the app and remove its screenshots. Build both APKs and use the helper to retain evidence on an existing emulator:

```powershell
.\gradlew.bat assembleDebug assembleDebugAndroidTest
python tools/verify_ui.py --adb "<SDK>/platform-tools/adb.exe" --device emulator-5554 --output ../docs_we_add/assets/week-06-p06 --font-scale 1.0 --size-dp 360x800
```

The helper installs debug/test APKs and generates a unique run ID (or accepts a fresh `--run-id`). Both device and local screenshots are isolated by that ID; existing evidence is not overwritten. It records actual test counts, selected tests, source/APK hashes and per-page measurements, then restores font, size and keyboard settings in `finally`. Font scales 1.0/1.3/2.0 are supported; `--large-font` remains an alias for 1.3. `--class package.Test#method` selects a targeted check and `--kind layout` labels its purpose; this does not by itself prove layout coverage. Target window dimensions do not prove an adaptive-layout branch ran. Python standard library is sufficient.

For Gradle connected tests, supply a fresh `-Pandroid.testInstrumentationRunnerArguments.runId=<unique-id>`; they may uninstall the app and remove device evidence. Prefer the helper when preserving screenshots. Historical screenshot commands and results under `assets/week-06` describe the prior prototype.

To check actual process loss separately from Activity recreation, first install the current debug APK on the selected emulator, then run:

```powershell
python tools/check_process_restore.py --adb "<SDK>/platform-tools/adb.exe" --device emulator-5554 --output ../docs_we_add/assets/week-06-p06 --run-id "<fresh-run-id>"
```

This check navigates to an accepted demo, advances to step 2, backgrounds the app and kills only its background process. It verifies that the old PID disappears, the new process shows an expired-demo message, and the recovery action can reach Browse and create a new reviewed demo. It checks the installed APK hash, saves screenshots/UI hierarchies and restores display settings. It does not claim that old in-memory progress was persisted or restored. Use an idle test emulator, not a personal device or an emulator running another UI test.

See [UI design and historical evidence](../docs_we_add/week-06-ui-design.md), [current full W6 plan](../docs_we_add/week-06-p06-plan.md) and [dependency notes](THIRD_PARTY.md).
