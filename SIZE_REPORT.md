# Size report

## Status: measured (1.0.0 baseline, 1.1.0 current)

Measured on the release APKs built on the owner's PC (1.0.0: `dist\archive\app-release-1.0.0-1-20261201-133206.apk`,
1.1.0: `dist\app-release.apk`). Both are signed with APK Signature Scheme v2 by the same certificate
(SHA-256 `6d9264c5…87b4d9`), contain no native code and request no permissions. The 184 asset files of the
1.1.0 APK are byte-identical to `app/src/main/assets` in this repository.

| Version | Date | Build | ABI | APK bytes | MiB | Δ vs previous | Notes |
|---|---|---|---|---|---|---|---|
| 1.0.0 (1) | 2026-12-01 | release, R8 + resource shrinking | universal (no native code) | 324,873 | 0.310 | — | baseline |
| 1.1.0 (2) | 2026-12-05 | release, R8 + resource shrinking | universal (no native code) | 391,121 | 0.373 | +66,248 (+20.4 %) | + answer keys (42.6 KiB), check UI, parser (+7.3 KiB DEX) |

**Budget:** 1.1.0 + 10 % = **430,000 bytes (0.41 MiB)**. A release above it, or any single part growing by more than
10 % without a new feature to explain it, is investigated before publishing.

### 1.1.0 breakdown (measured)

| Part | In the APK (compressed) | Raw | Δ vs 1.0.0 |
|---|---|---|---|
| `assets/lessons` (91 lessons) | 188.6 KiB | 462.6 KiB | 0 |
| `classes.dex` | 76.6 KiB | 165.2 KiB | +7.3 KiB |
| `assets/answers` (91 answer keys, new) | 42.6 KiB | 110.0 KiB | +42.6 KiB |
| `resources.arsc` | 25.9 KiB | 25.9 KiB | +2.1 KiB |
| `res/` | 10.1 KiB | 28.9 KiB | 0 |
| `assets/lesson` (`lesson.css`, `lesson.js`) | 6.1 KiB | 20.1 KiB | +1.9 KiB |
| `AndroidManifest.xml`, `META-INF`, `kotlin-tooling-metadata.json` | 1.4 KiB | 3.7 KiB | 0 |
| ZIP headers and the APK Signature Scheme v2 block | 30.7 KiB | | +10.8 KiB (182 more ZIP entries) |
| **Total APK** | **382.0 KiB (391,121 bytes)** | | **+64.7 KiB** |

### 1.0.0 breakdown (measured)

| Part | In the APK (compressed) | Raw |
|---|---|---|
| `assets/lessons` (91 lessons) | 188.6 KiB | 462.6 KiB |
| `classes.dex` (all Kotlin code + used stdlib after R8) | 69.3 KiB | 150.4 KiB |
| `resources.arsc` (strings EN/BG, colours, styles) | 23.8 KiB | 23.8 KiB |
| `res/` (layouts, vector icons) | 10.1 KiB | 28.9 KiB |
| `assets/lesson` (`lesson.css`, `lesson.js`) | 4.2 KiB | 13.6 KiB |
| `AndroidManifest.xml`, `META-INF`, `kotlin-tooling-metadata.json` | 1.4 KiB | 3.7 KiB |
| ZIP headers and the APK Signature Scheme v2 block | 19.9 KiB | |
| **Total APK** | **317.3 KiB (324,873 bytes)** | |

## Expected contributors (estimate made before the first build)

| Part | Expected size | Why |
|---|---|---|
| Lesson files (`assets/lessons`, 91 × Markdown, 0.69 MB raw) | ~0.15–0.25 MB compressed | the course content; text compresses well |
| Answer keys (`assets/answers`, 91 × text, 0.11 MB raw, since 1.1.0) | ~0.08–0.12 MB compressed (measured: 0.04 MB) | plain UTF-8 text |
| App code (Kotlin, ~2,800 lines incl. generated glyph data) + Kotlin stdlib after R8 | ~0.1–0.2 MB DEX | no AndroidX, no Compose, no third-party runtime libraries |
| Resources (layouts, 8 vector icons, strings EN/BG, colours) | < 0.1 MB | vector icons only, no images, no fonts |
| `lesson.css` / `lesson.js` | < 0.02 MB | |
| Native libraries | 0 | none — the APK runs on every ABI |

Expected total: well under 1 MiB — confirmed: 0.31 MiB (1.0.0), 0.37 MiB (1.1.0).

## Decisions that keep the APK small

- Android framework only: no AndroidX, Compose, Material Components, coroutines, JSON or HTTP libraries (org.json and SQLite are part of Android).
- Lessons are rendered by the system WebView from the original Markdown; no bundled fonts or images.
- R8 full optimisation with one narrow keep rule (`LessonBridge` methods called from JavaScript); unused resources removed.
- Kotlin reflection metadata excluded from the APK (`kotlin/**`, `*.kotlin_module`) — the app does not use kotlin-reflect.

## How to measure

1. Run `build-release.bat`; read `dist/release-info.json`.
2. Android Studio → Build → Analyze APK… → `dist/app-release.apk` to see DEX / resources / assets.
3. Compare only builds with the same build type and settings.
