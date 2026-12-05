# Size report

## Status: baseline NOT yet measured

The release APK has not been built yet (the development environment had no access to the Android
SDK or Google's Maven repository). The **first run of `build-release.bat`** prints the exact size
and writes it to `dist/release-info.json` (`bytes`, `mebibytes`). Copy those numbers into the table
below and set the budget from them.

| Version | Date | Build | ABI | APK bytes | MiB | Δ vs previous | Notes |
|---|---|---|---|---|---|---|---|
| 1.0.0 (1) | 2026-12-01 | release, R8 + resource shrinking | universal (no native code) | _fill in from dist\release-info.json_ | _fill in_ | — | baseline |
| 1.1.0 (2) | — | release, R8 + resource shrinking | universal | _fill in_ | _fill in_ | _fill in_ | + answer keys, check UI |

**Budget:** set after the first measured build (suggested: baseline + 10 %; investigate anything larger).

## Expected contributors (estimate, not a measurement)

| Part | Expected size | Why |
|---|---|---|
| Lesson files (`assets/lessons`, 91 × Markdown, 0.69 MB raw) | ~0.15–0.25 MB compressed | the course content; text compresses well |
| Answer keys (`assets/answers`, 91 × text, 0.37 MB raw, since 1.1.0) | ~0.08–0.12 MB compressed | plain UTF-8 text |
| App code (Kotlin, ~2,800 lines incl. generated glyph data) + Kotlin stdlib after R8 | ~0.1–0.2 MB DEX | no AndroidX, no Compose, no third-party runtime libraries |
| Resources (layouts, 8 vector icons, strings EN/BG, colours) | < 0.1 MB | vector icons only, no images, no fonts |
| `lesson.css` / `lesson.js` | < 0.02 MB | |
| Native libraries | 0 | none — the APK runs on every ABI |

Expected total: well under 1 MiB. This is an estimate only.

## Decisions that keep the APK small

- Android framework only: no AndroidX, Compose, Material Components, coroutines, JSON or HTTP libraries (org.json and SQLite are part of Android).
- Lessons are rendered by the system WebView from the original Markdown; no bundled fonts or images.
- R8 full optimisation with one narrow keep rule (`LessonBridge` methods called from JavaScript); unused resources removed.
- Kotlin reflection metadata excluded from the APK (`kotlin/**`, `*.kotlin_module`) — the app does not use kotlin-reflect.

## How to measure

1. Run `build-release.bat`; read `dist/release-info.json`.
2. Android Studio → Build → Analyze APK… → `dist/app-release.apk` to see DEX / resources / assets.
3. Compare only builds with the same build type and settings.
