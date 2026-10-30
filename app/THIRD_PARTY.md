# Dependencies and original work

The Week 06 UI code, fixture recipes, preset explanations and Compose Canvas illustrations were prepared with Codex assistance for Group 26. Fixture timings are illustrative UI data, not verified cooking guidance. No code or images from Food-Recipes-App, SpeechAndText or openai-kotlin have been copied or integrated.

Versions are pinned in `gradle/libs.versions.toml`. On 2026-10-13, local Maven POM metadata for Material 3, Navigation Compose, Lifecycle ViewModel Compose, Activity Compose, Kotlin stdlib, Coroutines Android and AndroidX Test Runner declared Apache 2.0 licensing.

| Dependency | Use | Source and license |
|---|---|---|
| AndroidX Compose, Material 3, icons | UI, previews, icons and Compose tests | [AndroidX source](https://android.googlesource.com/platform/frameworks/support/), Apache 2.0 |
| Activity, Lifecycle, Navigation | Activity host, ViewModels and navigation | [AndroidX](https://developer.android.com/jetpack/androidx), Apache 2.0 |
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
| AndroidX Room runtime and KTX | 2.7.2 | Local favorites database and coroutine/Flow access | [AndroidX Room](https://developer.android.com/jetpack/androidx/releases/room), Apache 2.0 |
| AndroidX Room compiler and Gradle plugin | 2.7.2 | KSP database implementation generation and schema export | [AndroidX Room](https://developer.android.com/jetpack/androidx/releases/room), Apache 2.0 |
| Kotlin Symbol Processing | 2.1.20-1.0.32 | Runs Room's Kotlin code generator | [KSP](https://github.com/google/ksp), Apache 2.0 |
| Coil Compose and OkHttp network integration | 3.2.0 | Asynchronous recipe photos with memory/disk caching | [Coil](https://github.com/coil-kt/coil), Apache 2.0 |

Room 2.7.2 is intentionally aligned with the project's pinned Kotlin 2.1.20 toolchain. A validation attempt with Room 2.8.5 exposed a Kotlin/serialization binary incompatibility in the Room schema processor, so that combination was not retained. The declared Room testing artifact supports later DAO and migration tests; no production database or UI integration is claimed by this dependency inventory.

Browse loads recipe text and image URLs from [TheMealDB](https://www.themealdb.com/api.php). Details identify TheMealDB and preserve the original instructions and publication URL. Remote photos are served by TheMealDB; they are not the project's original fixture illustrations. Coil 3.2.0 matches the existing Kotlin 2.1.20 toolchain.

The 2026-10-30 production catalogue bundles a dated snapshot of 793 publicly accessible TheMealDB records for this educational project. Original source URLs, instructions and image URLs remain attached; image binaries are not bundled. Added time ranges and flavour classifications are project estimates and are labelled separately from previously verified publisher facts. See `docs/recipe-catalog-2026-10-30.md` for retrieval and transformation details.
