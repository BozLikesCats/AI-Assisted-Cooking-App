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
$env:PREFERENCE_DATA_LIVE_TESTS = "false"
$env:RECIPE_COVERAGE_LIVE_TESTS = "false"
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

On macOS/Linux use `sh ./gradlew`. Dependencies are pinned in `gradle/libs.versions.toml`. The APK is at `app/build/outputs/apk/debug/app-debug.apk`; reports are under `app/build/reports/`. Build outputs, IDE settings and machine-specific paths are ignored. See [dependency and licence notes](THIRD_PARTY.md).

## Android Studio Run button is disabled

Open `Group_26/app`, not the repository root or `Group_26/app/app`. Choose JDK 17 under **Settings → Build, Execution, Deployment → Build Tools → Gradle**, then **File → Sync Project with Gradle Files**. Select the generated **app** configuration and a device. If the configuration is missing after a successful sync, create an **Android App** run configuration using the imported application module. An empty Module selector means the Gradle project has not been imported successfully.

## Current behaviour

- Production Browse searches the bundled, dated TheMealDB catalogue (793 recipes captured on 2026-10-30) by name and category. Country/area aliases are normalized into 64 saved cuisine options, including the existing Mediterranean option for explicitly named recipes. This is a catalogue snapshot, not an automatic live feed or network-error fallback.
- Ingredients queries independently from Browse. Add food, then choose Find to combine ingredient candidates with saved preferences and show matching and missing ingredient names.
- Production catalogue checks automatically traverse every candidate in batches of 20; the former first-60 limit applies only to legacy remote/test sources. Recheck catalogue reruns the saved conditions against this snapshot. Updating the underlying catalogue requires the explicit collection/packaging commands below.
- Time uses verified total minutes when present, otherwise a clearly labelled estimated range. Flavour is a real filter: a recipe must match at least one selected taste. A completed assessment with none of the selected tastes is excluded; missing flavour evidence on legacy records needs confirmation. Ingredients still orders matching results by missing and available ingredient counts. All selected dietary rules must pass; missing nutrition and ambiguous ingredients remain unverified.
- Preferences are loaded from Room before recipe queries start. A failed read shows a retry screen and never silently applies default filters. Saving writes to Room first; only a successful write updates Browse and Ingredients. Loading an empty database uses defaults without creating a row.
- Leaving Preferences with unsaved changes (toolbar or system Back) offers Save & leave, Leave without saving, or Keep editing. Saving exits only after the write succeeds; a failed save keeps the dialog and draft for retry. Leaving without saving restores the last saved choices. Unchanged or reverted choices leave immediately. Drafts and the exit dialog survive Activity recreation, but not process death. Clear selections only changes the four-field draft until Save succeeds. Saving disables edits and duplicate submissions. Existing advanced preference fields are retained in storage but remain unapplied to searches.
- Opening a recipe preserves its source instructions. Review and confirm the steps before entering Cooking. Missing original text cannot start a cooking session.
- Cooking supports manual step controls, timers, English voice commands and explicit AI questions. Use the fixed **Use voice** button, say **Next step**, wait for the confirmation prompt, then say **Yes** to advance. Other commands include **Previous step**, **I'm done**, **Repeat this step**, and **Explain this step**. Local step controls work without a model key; explanations and questions use the existing AI setup. See [voice commands and stage-one verification](../docs/voice-step-interaction-stage1-2026-10-31.md). AI never advances a step automatically. Current AI setup and limitations are in [App-to-model direct API](../docs/alpha-direct-api.md); the production app does not use the Python gateway.
- Saved remains a labelled empty screen. The favourites repository is not connected to that screen; preference persistence is connected to the Preferences page.
- Settings → Developer tools → Prototype states provides isolated demonstrations using fixed dependencies.

Catalogue searches do not require a network or model key. Images and optional AI features still use their configured services. Existing ingredients are matched by name, not quantity; missing ingredient counts do not verify amounts or dietary certification. The legacy TheMealDbRecipeDataSource remains available for explicit live integration tests and still propagates network failures.

`VerifiedRecipeData` supplies reviewed facts for 20 TheMealDB recipes: 17 have publisher total time, eight have complete per-serving nutrition and five have explicit flavour evidence. The original five records are retained. Some matching methods have quantity, portion or ingredient-variant differences, so their nutrition is deliberately unavailable. Time follows the published recipe's starting conditions: the chicken hot-pot uses cooked chicken, and Bubble & Squeak uses cooked leftovers. Each fact has a source and review date, and is applied only when the fetched recipe's content fingerprint matches. Changed content or an outdated data version makes the facts unavailable. This is limited coverage, not estimated nutrition for the whole catalogue. The app's filters still use protein ≥20g and calories ≤400 kcal per documented serving. Lists and details show the portion, matched flavours, data coverage and source links; original instructions are unchanged. The complete matrix and field-specific gaps are in the [stage-two coverage record](../docs/preferences-coverage-stage2-2026-10-30.md).

## Offline device checks

Production catalogue collection, field semantics and update commands are documented in [the full catalogue record](../docs/recipe-catalog-2026-10-30.md). `CatalogRecipeDataSourceTest` exports an attribute/decision row for every recipe to `app/build/reports/catalog-enrichment-20261030/attributes.json`. `CatalogPreferencesUiTest` checks the production catalogue with isolated preferences and fixed AI/device dependencies.

Recipe details and Recipe check keep source information under the top-right three-dot menu → Recipe source. The dialog retains original recipe links, snapshot/version information and source tags; Recipe check also includes the original text. Source cards and disclosures no longer occupy the main page, and closing the dialog keeps the current recipe and scroll position.

`IsolatedTestRunner` installs fixed recipe, AI and device dependencies before an Activity starts. With an idle test emulator running:

```powershell
$runId = "offline-" + [guid]::NewGuid().ToString("N")
.\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.runId=$runId"
```

Use `-Pandroid.testInstrumentationRunnerArguments.class=package.Test#method` to select a test. Optional screenshot checks use `tools/verify_ui.py`; write output under `app/build/reports/ui`, and supply `--adb`, `--device` and `--output`. The helper restores display and keyboard settings. `tools/check_process_restore.py` separately checks loss of session state after process death; Activity recreation is a different check.

## Optional real-service verification

Normal tests do not call real services. `CuisineLiveTest` is the combined cuisine, pantry and supplementary-data check: enable only `PREFERENCE_DATA_LIVE_TESTS=true` and select `--tests "*CuisineLiveTest"`. It shares one limit of 12 serial read-only JSON requests across all checks, stops on failure, and does not call AI or download images. The old `CUISINE_LIVE_TESTS` flag also enables this same check. `PantryLiveTest` remains separately opt-in through `PANTRY_LIVE_TESTS`; do not enable it alongside the combined check. A skipped or failed live check is not evidence of online success.

`TheMealDbLiveApiTest` is a separate exploratory suite, enabled only by `THEMEALDB_LIVE_TESTS=true`; it includes image requests and is not part of the bounded preference checks. Never enable it inadvertently during offline validation. Restore the flags to `false` after any intentional live run.

`RecipeCoverageLiveTest` is a separate opt-in for the 20-record expansion. Set only `RECIPE_COVERAGE_LIVE_TESTS=true`, select `--tests "*RecipeCoverageLiveTest"`, and use a unique `RECIPE_COVERAGE_RUN_ID`. It makes 28 serial JSON GET requests with a hard ceiling of 32: one area list, four area filters, 20 details and three ingredient filters (butter, olive oil, salmon). Further checks reuse details; no images, model calls, automatic retries or fixture updates occur. Restore its flag to `false` afterward. `--offline` controls Gradle dependency resolution; it does not disable an explicitly enabled HTTP test. A currently listed area can have no candidates: Indian returned empty during source review; no replacement area is inferred.

Normal offline checks keep all five live flags false. `RecipeCoverageIntegrationTest` verifies source-bound facts, cache reuse, time/nutrition judgments and ingredient ordering. `IngredientCoverageTest` checks reviewed aliases without approving ambiguous mixtures. `RecipeCoverageUiTest` uses a terminal HTTP interceptor and the same test JSON asset as JVM tests; the production APK does not contain this catalog.

## Preference persistence checks

`PreferencesPersistenceTest` covers delayed and failed storage operations, explicit retry, duplicate submission, cancellation and saved-only restoration. `PreferencesPersistenceUiTest` checks startup query gating, restored initial query conditions, recreation during save, failure propagation and prototype isolation with injected repositories. Room tests use separate databases and also check malformed JSON and preservation of favourite snapshots.

Production dependencies use the existing Room database v1. Fixed dependencies and isolated prototype pages use independent memory stores. No database migration, extra dependency, model call, or persistence of cooking sessions/API credentials is included.

`tools/check_preference_restore.py` verifies a real background process kill and relaunch, all four saved preference groups, discarded unsaved edits, and restored conditions on Browse and Ingredients. It refuses any AVD other than the dedicated `Group26PreferencesStage1`, requires airplane mode with Wi-Fi off, checks the installed APK hash, and never clears app data. Supply `--adb`, `--device`, `--output`, and a unique `--run-id`. Reports belong under `app/build/reports/preferences-persistence`. Activity recreation and injected memory stores alone are not proof of production persistence.
