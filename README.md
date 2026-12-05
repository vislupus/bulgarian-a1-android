# Bulgarian A1 — companion app for the printed textbook

Android app (Kotlin) with the same 91 lessons as the printed book *"Български език за чужденци — ниво A1"*:
13 weeks, one lesson per day (Monday–Saturday new material, Sunday review). **Day N = page N of the book**,
so the app can be used next to the paper copy. No audio: reading and fill-in exercises only. Writing on paper
stays on paper — the "Write on paper" task of every lesson is meant for the notebook.

- English user interface by default; Bulgarian can be chosen in Settings (lesson content is the same in both).
- Answers to every `____` blank, every empty cell of an exercise table and every ☐ tick are saved on the phone as you type.
- **Check answers / Show answers** under the exercises of every lesson: correct fields turn green, wrong ones red, empty ones
  get a dashed line, and a short result says how many are right. *Show answers* writes the correct answer next to every field
  that is not yet right and opens the solutions of exercises without fields (stress marks, word order of lists …).
  Answers about yourself and translations into English are "free": they are not graded, an example is shown instead.
  Stress marks, letter case (except where it matters), punctuation and extra spaces are ignored; Latin letters typed by
  mistake get a hint to switch the keyboard.
- Daily check list per lesson (read aloud · did the exercises · wrote on paper); a day with all three ticks counts as completed.
- Works offline. No internet permission, no account, no ads, no analytics.

**Download:** the signed APK for Android 8.0+ is on the [Releases page](https://github.com/vislupus/bulgarian-a1-android/releases/latest).

<p align="center">
  <img src="docs/images/lesson-pages.png" alt="Lesson pages of days 1, 6, 12 (dark theme) and 44" width="100%">
</p>
<p align="center">
  <img src="docs/images/answer-check.png" alt="Lesson 24 after Check answers (light) and Show answers (dark)" width="560"><br>
  <sub>Lesson pages as rendered from the app's HTML/CSS at phone width (previews, not device screenshots).</sub>
</p>

| | |
|---|---|
| Application id | `com.vislupus.bulgariana1` (fixed after the first install) |
| Version | 1.1.0 (versionCode 2) — installs as an update over 1.0.0 |
| Android | 8.0 (API 26) and newer; target/compile SDK 35; portrait |
| Toolchain | Gradle 8.11.1 · AGP 8.7.3 · Kotlin 2.1.20 · JDK 21 (Android Studio JBR) · Java/Kotlin target 17 |
| UI profile | **Ultra-light native**: framework Activities/Views, no AndroidX; lesson pages rendered by the system WebView |
| Storage | SQLite (`progress.db`) + SharedPreferences (`settings.xml`) in app-private storage |

## Build the APK (Windows 11)

**Prerequisite (once):** Android Studio installed with its default Android SDK, including
*Android SDK Platform 35* and *Android SDK Build-Tools 34 or newer* (Settings › Languages & Frameworks › Android SDK).
The first build needs internet access to download Gradle and the build plugins (several hundred MB, stored in
`.build-local\` inside this project folder); later builds reuse them.

If the project came as a downloaded `.zip`, right-click the zip › Properties › **Unblock** before extracting; otherwise
Windows may show a security prompt for `build-release.bat`. Extract it to a normal folder (not inside the zip viewer).

**Build:** double-click **`build-release.bat`** in this folder. That's all. It

1. finds the JDK (Android Studio's JBR 21) and the Android SDK, writes `local.properties`;
2. keeps Gradle/Android/temp data inside `.build-local\` (only for this build process);
3. **first run only:** creates the app's permanent release key in `signing\` (random 256-bit password, RSA 3072, PKCS12, valid ~33 years) — no questions, no passwords to type; **later runs:** checks that the same key is still there and unchanged;
4. runs lint, the unit tests and the optimized (R8) signed release build;
5. checks the APK signature against the fingerprint recorded *before* the build, plus app id, version, SDK levels and the absence of native code;
6. publishes the verified file to **`dist\app-release.apk`** (with `.sha256` and `release-info.json`). If anything fails, the previous `dist\` release stays untouched.

`build-release.bat /nopause` does the same without waiting for a key press. Logs: `.build-local\logs\` (passwords are never printed or logged).

### ⚠ Back up the `signing` folder

After the first build, copy the whole `signing\` folder (or the whole project) to a private, preferably encrypted backup
(USB drive, password manager attachment). Android only installs an update over the app if it is signed with **the same key**.
If `signing\release.p12` or `signing\release.properties` is lost, the build stops with an explanation and **does not** create a
new key (a new key could never update the installed app). The folder is excluded from Git (`.gitignore`); only the public
`release-cert.sha256` and `signing-state.json` may be committed. `build-config.json` records the public certificate
fingerprint (`trustedCertificateSha256`, policy `existing`): a copy of the project without the `signing` folder stops
with an explanation instead of creating a different key.

## Install on the phone

Copy `dist\app-release.apk` to the phone (cable, cloud drive, e-mail) and open it; allow "Install unknown apps" for the
app you open it with. Or, with USB debugging: `adb install -r dist\app-release.apk`.
To **update**: increase `versionCode` (and `versionName`) in `build-config.json`, build, install over the old app — answers stay.

## Where things are

| Path | What |
|---|---|
| `build-release.bat`, `scripts\build-release.ps1` | one-click build (the only thing you need to run) |
| `build-config.json` | app id, version, SDK levels, pinned toolchain, signing policy (non-secret) |
| `CONFIG.md` | **what you can change and where** (colours, texts, defaults, lesson look) |
| `app\src\main\assets\lessons\` | the 91 lesson files (same Markdown as the textbook) |
| `app\src\main\assets\answers\` | answer keys `001.txt … 091.txt` (format: `CONFIG.md`) |
| `app\src\main\assets\lesson\` | `lesson.css` (look of lesson pages), `lesson.js` (saving and checking answers) |
| `app\src\main\java\com\vislupus\bulgariana1\` | Kotlin code: `domain/lesson` (Markdown parser + renderer, pure Kotlin), `data` (SQLite, assets, export), `ui` (screens), `config` |
| `app\src\test\` | JVM unit tests (parser, renderer, **all 91 lesson files and answer keys**, import validation, export format) |
| `signing\` | generated release/debug keys — **private** |
| `.build-local\` | generated caches, temp files, logs |
| `dist\` | verified release APK |
| `tools\dev\` | optional Python generators for icons and the day-6 letter shapes |
| `docs\images\` | pictures used in this README |

**On the phone**, data lives in the app's private storage: `databases/progress.db` (answers, reading positions) and
`shared_prefs/settings.xml`. Uninstalling the app or "Clear storage" deletes them — use **Settings › Export progress**
first (a readable, versioned JSON file you save wherever you like; **Import progress** restores it, after a confirmation,
in one transaction — a bad file changes nothing). Cloud backup is switched off because exercises ask for personal details
(name, address, phone); a user-started transfer to a new phone may copy progress.

## Development

Open the folder in Android Studio and use Run/Debug. Debug builds are installed as `com.vislupus.bulgariana1.debug`
(next to the release app) and are signed with a project-local debug key `signing\debug.p12`, created automatically on the
first debug build (never the global `~/.android/debug.keystore`). Run the unit tests with `gradlew test` or from Android Studio.
For the lesson pages, `chrome://inspect` works with debug builds (WebView debugging is enabled only when debuggable).

## Design notes

- **One lesson source:** the app reads the textbook's Markdown files directly (`LessonParser` → `LessonRenderer`), so
  the book and the app cannot drift apart. Sections are reordered for one narrow column (theory → key points →
  exercises → write on paper → tip); everything else matches the book.
- **Why a WebView for lessons:** inline answer fields inside sentences, tables and diagrams are natural in HTML and
  reproduce the book's look; the native screens (list, settings, navigation) are plain framework Views. The page is
  generated by the app, network loads are blocked, there is no file/content access, navigation is refused, and the
  JavaScript bridge only accepts answers for field ids that exist on the current page (random per-page token, length limit).
- **Colours:** one palette in `colors.xml` (light) / `values-night/colors.xml` (dark), passed to the pages as CSS variables.
- **Text size:** lesson text = phone font scale × in-app text size (80–160 %), so accessibility settings keep working.
- **Language:** English unless Bulgarian is chosen in the app (the phone's system language does not switch it).
- **Edge-to-edge:** Android 11+ draws behind the system bars with insets (required by target SDK 35 on Android 15);
  while the keyboard is open, the previous/next bar is hidden and the focused field stays visible.

## Verification record (2026-12-01, version 1.1.0)

The development environment could not reach Google's Maven repository or the Android SDK, so **no APK was built there**.
What was checked instead:

| Check | Result |
|---|---|
| All Kotlin sources (app + tests) compiled with the Kotlin compiler (2.0.21) against the API 35 `android.jar` and an `R` class generated from the real resources | **PASS** |
| JVM unit tests: parser, renderer, 91 real lesson files, answer-key parser, **every answer key fits its lesson's blanks** (also with stress marks off), import validator, JSON export/import (with real org.json) — 42 tests, run with English, Bulgarian and Arabic default locales | **PASS** |
| Answer check in Chrome, all 182 lesson pages (91 × light/dark): every one of the 6,956 accepted answers of the 2,379 graded fields is accepted by the page's own checker, nonsense and empty input are rejected, "Check answers" with the key's answers reports "All correct" in all 93 sections, a wrong answer turns red, "Show answers" opens all 35 solutions, no script errors, no horizontal overflow | **PASS** |
| `ProgressJsonCodecTest` (needs the org.json test dependency) | **PASS** in the Windows Gradle run (`testDebugUnitTest`) |
| All 91 lessons × light/dark rendered in Chrome at 360 px and 393 px phone width: no script errors, no horizontal overflow, saved answers restored | **PASS** |
| Resource XML well-formed, every `@string/@color/@dimen/@drawable/@style` reference resolves, EN/BG strings complete with matching placeholders | **PASS** |
| Colour contrast of all text/background pairs (light and dark) ≥ 4.5:1 | **PASS** |
| `scripts\build-release.ps1` parsed with a PowerShell grammar (syntax only) | **PASS** |
| First `build-release.bat` run on the owner's Windows 11 PC (JBR 21, build-tools 36.1.0): signing bootstrap, resources, Kotlin compile, unit tests (incl. `ProgressJsonCodecTest`), R8, signed `packageRelease` | **PASS** |
| Android lint on the Windows runs | **FAIL**, fixed: run 1 — `NewApi` (`android:accessibilityHeading`, API 28, in a `values/` style → moved to `values-v28/`); run 2 — 2 × `ByteOrderMark` (a literal U+FEFF inside string literals in `LessonParser.kt` and `ProgressJsonCodec.kt` → written as the `\uFEFF` escape, also in a test). Kotlin code re-checked against the API 26 `android.jar` (no unguarded newer APIs) |
| Version 1.0.0 after both fixes: lint, APK verification, publication to `dist\`, installed and used on the phone (owner's report) | **PASS** |
| Kotlin code re-checked against the API 26 `android.jar` after the answer check was added; no invisible characters (BOM, U+2028/2029, bidi marks) in any source file | **PASS** |
| Version 1.1.0 on the owner's PC: Gradle build, lint, unit tests, APK verification, publication to `dist\` (1.0.0 moved to `dist\archive\`) | **PASS** |
| 1.1.0 APK checked independently: versionCode 2, minSdk 26, targetSdk 35, no permissions, no native code, v2 signature by the same certificate as 1.0.0, all 184 asset files byte-identical to this repository, 391,121 bytes | **PASS** |
| 1.1.0 installed as an update over 1.0.0 on the phone, saved answers kept | **NOT RUN** (not reported yet) |
| `build-release.bat` on Windows: repeated run (same certificate), missing/corrupt key (must stop), moved project folder, build failure keeps previous `dist\`, paths with spaces/Cyrillic | **NOT RUN** |
| Install and use on the Redmi Note 8 Pro: TalkBack, large text, keyboard, dark mode, export/import, update over an older version | **NOT RUN** |

Please run `build-release.bat` once and report the first lines of any error (or the final summary) — fixes are then quick.
