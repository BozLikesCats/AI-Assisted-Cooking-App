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
