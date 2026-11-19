# Dependencies and original work

The Week 06 UI code, fixture recipes, preset explanations and Compose Canvas illustrations were prepared with Codex assistance for Group 26. Later assistance also covered integration, debugging, tests, documentation and asset selection. Fixture timings are illustrative UI data, not verified cooking guidance. No code or images from Food-Recipes-App, SpeechAndText or openai-kotlin have been copied or integrated according to the project's attribution record; these were learning/design references. The direct Model Studio client is independent and openai-kotlin is not a project dependency.

The original overview/outline candidates, their existing capabilities and our independent implementations/additions are compared in [Technical Decisions](../docs/technical-decisions.md#reference-baseline-and-team-additions). Basic recipe and speech capabilities are identified as shared foundations; the comparison does not claim that reference application code was modified.

Versions are pinned in `gradle/libs.versions.toml`. On 2026-10-13, local Maven POM metadata for Material 3, Navigation Compose, Lifecycle ViewModel Compose, Activity Compose, Kotlin stdlib, Coroutines Android and AndroidX Test Runner declared Apache 2.0 licensing.

| Dependency | Use | Source and license |
|---|---|---|
| AndroidX Compose, Material 3, icons | UI, previews, icons and Compose tests | [AndroidX source](https://android.googlesource.com/platform/frameworks/support/), Apache 2.0 |
| Activity, Lifecycle, Navigation | Activity host, ViewModels and navigation | [AndroidX](https://developer.android.com/jetpack/androidx), Apache 2.0 |
| WorkManager 2.10.1 | Network-constrained account synchronization and retries | [AndroidX WorkManager](https://developer.android.com/jetpack/androidx/releases/work), Apache 2.0 |
| CameraX core, camera2, lifecycle, view 1.5.3 | Foreground camera capture; capture does not imply visual AI recognition | [AndroidX CameraX](https://developer.android.com/jetpack/androidx/releases/camera#1.5.3), Apache 2.0; no reference-app code copied |
| Kotlin / Compose compiler | Compilation | [Kotlin](https://github.com/JetBrains/kotlin), Apache 2.0 |
| Coroutines | StateFlow and asynchronous work | [Coroutines](https://github.com/Kotlin/kotlinx.coroutines), Apache 2.0 |
| AndroidX Test | Instrumented tests | [AndroidX Test](https://github.com/android/android-test), Apache 2.0 |
| JUnit 4 | JVM tests | [JUnit license](https://github.com/junit-team/junit4/blob/main/LICENSE-junit.txt); test-only dependency, check resolved-version notices before redistributing test artifacts |
| Gradle Wrapper | Reproducible builds | [Gradle](https://github.com/gradle/gradle), generated wrapper retains its Apache 2.0 notice |

This inventories direct dependencies, not every transitive dependency. Preserve applicable notices when distributing. The candidate repositories and future API/content terms still need evaluation before integration.

## Data-layer dependencies added on 2026-10-16

| Dependency | Version | Use | Source and license |
|---|---:|---|---|
| Retrofit | 3.0.0 | Type-safe TheMealDB HTTP interface | [Square Retrofit](https://github.com/square/retrofit), Apache 2.0 |
| Retrofit Kotlin serialization converter | 3.0.0 | Converts HTTP JSON responses to Kotlin DTOs | [Retrofit converters](https://github.com/square/retrofit/tree/trunk/retrofit-converters), Apache 2.0 |
| kotlinx.serialization JSON | 1.8.1 | Kotlin DTO serialization and tolerant TheMealDB JSON parsing | [Kotlin serialization](https://github.com/Kotlin/kotlinx.serialization), Apache 2.0 |
| AndroidX Room runtime and KTX | 2.7.2 / 2.8.5 declarations; 2.8.5 runtime recorded on 2026-11-05 | Preferences, favorite snapshots and Shopping with coroutine/Flow access | [AndroidX Room](https://developer.android.com/jetpack/androidx/releases/room), Apache 2.0 |
| AndroidX Room compiler and Gradle plugin | 2.7.2 | KSP database implementation generation and schema export | [AndroidX Room](https://developer.android.com/jetpack/androidx/releases/room), Apache 2.0 |
| Kotlin Symbol Processing | 2.1.20-1.0.32 | Runs Room's Kotlin code generator | [KSP](https://github.com/google/ksp), Apache 2.0 |
| Coil Compose and OkHttp network integration | 3.2.0 | Asynchronous recipe photos with memory/disk caching | [Coil](https://github.com/coil-kt/coil), Apache 2.0 |

The earlier schema-processor issue with Room 2.8.5 is historical. The current version catalogue declares `room = 2.7.2` and a second `roomKtx = 2.8.5`; compiler/plugin remain 2.7.2, while the recorded 5 November dependency check resolved runtime/KTX to 2.8.5. Room schema v4 and the account repositories are now connected. Dependency alignment remains a separate review item in [Technical Decisions](../docs/technical-decisions.md#9-future-improvements).

The production Browse source reads recipe text and image URLs from a local [TheMealDB](https://www.themealdb.com/api.php) snapshot. Details identify TheMealDB and preserve the original instructions and publication URL. Remote photos are served by TheMealDB; they are not the project's original fixture illustrations. Coil 3.2.0 is the declared image-loading dependency.

The 2026-10-30 production catalogue bundles a dated snapshot of 793 publicly accessible TheMealDB records for this educational project. Original source URLs, instructions and image URLs remain attached; image binaries are not bundled. Added time ranges and flavour classifications are project estimates and are labelled separately from previously verified publisher facts. See [catalogue decisions and update commands](../docs/technical-decisions.md#recipe-catalogue-and-matching) for retrieval and transformation details. This update does not constitute a new review of redistribution terms or a complete transitive-licence audit.

The Simplified Chinese presentation file was generated locally with the [Argos Translate English-to-Chinese language package](https://github.com/argosopentech/argospm-index) (1.9) using [CTranslate2](https://github.com/OpenNMT/CTranslate2). It includes a project glossary, four manually reviewed recipes and source-check flags for detected numerical and temperature differences. The app bundles the text and its source fingerprint. Translation weights and tools are development inputs.
