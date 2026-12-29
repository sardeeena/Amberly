# Dependency Audit

Researched on **December 29, 2026** against official release notes (`developer.android.com`, `gradle.org`, `kotlinlang.org`, `github.com/coil-kt/coil`, `github.com/google/ksp`).

| Dependency | Installed Version | Latest Stable Version | Action | Compatibility Notes |
|---|---|---|---|---|
| Android Gradle Plugin | `9.1.1` | `9.5.3` | Retained | AGP 9.5.3 requires Gradle 9.6.0+. Current project toolchain is pre-pinned and tested in AI Studio Build (`9.1.1` + `Gradle 9.3.1`). |
| Gradle Wrapper | `9.3.1` | `9.9.4` | Retained | Retained to match AGP `9.1.1` and platform incremental builder compatibility. |
| Kotlin | `2.4.21` | `2.5.0` | Retained | Kotlin 2.5.0 requires paired KSP & Compose compiler alignment; retaining `2.4.21` preserves verified build stability. |
| KSP | `2.3.14` | Tied to Kotlin minor | Enabled | Enabled exclusively for `androidx.room:room-compiler`. |
| Compose BOM | `2026.06.01` | `2026.12.00` | Retained | Verified compatible with Kotlin `2.4.21` and Material 3 APIs used here. |
| Navigation Compose | `2.8.9` | `2.9.7` (Nav 2) / `1.2.x` (Nav 3) | Enabled | Active navigation library. Nav 3 migration can be evaluated in a future milestone alongside Kotlin `2.5.x`. |
| Room (`runtime`, `ktx`, `compiler`) | `2.7.0` | `3.0.3` | Enabled | Enabled for local offline persistence. Room 3.0 introduces major API changes and is deferred to a dedicated migration PR. |
| DataStore Preferences | `1.1.7` | `1.3.0` | Enabled | Enabled for persistent app settings. |
| Coil Compose | `2.7.0` | `2.7.0` (2.x) / `3.7.0` (3.x) | Enabled | `2.7.0` is the latest stable 2.x release for Android-only apps; Coil 3 (`io.coil-kt.coil3`) is a KMP package migration deferred until needed. |
| Firebase BOM / AI / App Check | `35.1.0` | Not required | Commented out | Unused — prototype forbids backend/Firebase. |
| Retrofit / OkHttp / Moshi | `2.12.0` / `4.10.0` / `1.15.2` | Not required | Commented out | Unused — prototype operates completely offline with zero network calls. |
| Robolectric | `4.16.1` | `4.16.1` (template pin) | Active | Keep `@Config(sdk = [36])` pinned on Robolectric tests (API 37 not yet supported by Robolectric 4.16.1). |

## Official References

- AGP Release Notes: https://developer.android.com/build/releases/gradle-plugin
- Gradle Releases: https://gradle.org/releases/
- Kotlin Releases: https://kotlinlang.org/docs/releases.html
- Jetpack Releases: https://developer.android.com/jetpack/androidx/versions
- Coil Releases: https://github.com/coil-kt/coil/releases
- KSP Releases: https://github.com/google/ksp/releases
