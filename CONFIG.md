# Configuration

Everything you would normally want to change lives in the files below — no need to search the code.
"Rebuild" = run `build-release.bat` again and install the new APK. "Runtime" = the user changes it in the app.

## App identity, version, SDK levels — `build-config.json`

| Key | Value | Notes |
|---|---|---|
| `app.applicationId` | `com.vislupus.bulgariana1` | **Do not change after the app is installed** — a different id is a different app (no update, data not carried over). |
| `app.versionCode` | `1` | Increase by 1 for every version you install on the phone (Android refuses lower or equal codes as updates). |
| `app.versionName` | `1.0.0` | Shown in Settings › About. |
| `android.compileSdk` / `targetSdk` / `minSdk` | 35 / 35 / 26 | Android 8.0+ supported. |
| `android.buildToolsMinimum` | 34.0.0 | Newest installed build-tools ≥ this are used. |
| `toolchain.*` | Gradle 8.11.1, AGP 8.7.3, Kotlin 2.1.20, JDK 21 preferred (17–23 accepted) | Pinned; the build checks the wrapper version. |
| `release.gradleTasks` | lintRelease, testDebugUnitTest, assembleRelease | Checks run before every release. |
| `signing.*` | managed by the build | `policy` changes from `create-new-on-first-build` to `existing` after the first build, and `trustedCertificateSha256` is filled in. **Do not edit by hand.** |

The app's display name is the `app_name` string (below). The visible launcher name is "Bulgarian A1" (English) / "Български A1" (Bulgarian).

## Behaviour defaults — `app/src/main/java/com/vislupus/bulgariana1/config/AppConfig.kt` (rebuild)

| Setting | Default | Allowed | Runtime-changeable |
|---|---|---|---|
| `DEFAULT_LANGUAGE` | English | English, Bulgarian | yes (Settings › App language) |
| `DEFAULT_THEME` | System | System, Light, Dark | yes (Settings › Theme) |
| `TEXT_SCALE_DEFAULT` / `MIN` / `MAX` / `STEP` | 100 / 80 / 160 / 10 % | percent of the phone's own text size | yes (Settings, or ⋮ menu in a lesson) |
| `SHOW_STRESS_MARKS_DEFAULT` | true | true/false | yes (Settings › Stress marks) |
| `ANSWER_SAVE_DEBOUNCE_MS` | 400 ms | > 0 | no |
| `SCROLL_REPORT_INTERVAL_MS` | 500 ms | > 0 | no |
| `MAX_ANSWER_LENGTH` | 300 characters per field | > 0 | no |
| `IMPORT_MAX_BYTES` / `IMPORT_MAX_ANSWERS` | 2 MiB / 50,000 | > 0 | no |
| `EXPORT_FILE_PREFIX` | `bulgarian-a1-progress` | file-name text | no |

User choices are stored in the app's private `settings.xml`; damaged or unknown values fall back to these defaults. Settings › "Reset settings to defaults" restores them.

## Colours — `app/src/main/res/values/colors.xml` (light) and `values-night/colors.xml` (dark) — rebuild

One palette for the native screens **and** the lesson pages: every colour is passed to the lesson page as a CSS variable (`input_bg` → `--input-bg`). Each entry has a comment saying where it is used. All text/background pairs meet WCAG contrast 4.5:1 — keep that when changing them.

## Sizes — `app/src/main/res/values/dimens.xml` (rebuild)

Spacing, top-bar height, 48 dp touch target, corner radius, text sizes of the native screens (in sp, so the phone's text-size setting still applies).

## Lesson page look — `app/src/main/assets/lesson/lesson.css` (rebuild)

Fonts, spacing, tabs, tables, answer fields, diagrams. Colours are variables (see above), sizes are relative (`em`) so the text-size setting scales everything.

## Texts — `app/src/main/res/values/strings.xml` (English) and `values-bg/strings.xml` (Bulgarian) — rebuild

All UI texts, accessibility labels and plurals. Keep the same names and the same `%1$d`/`%1$s` placeholders in both files.

## Lessons — `app/src/main/assets/lessons/001_*.md … 091_*.md` (rebuild)

The same Markdown files as the printed textbook (front matter, `<!-- PAGE n · LEFT/RIGHT COLUMN -->` markers, `## sections`, `____` blanks, `☐` ticks, ```` ```схема ```` and other diagram blocks). On the phone the sections are shown in one column: theory → key points → "and more" → exercises → check yourself → write on paper → tip.

Answers are attached to *section title + position of the field inside that section*. If you change a lesson, answers in the changed sections may move to other fields; other sections are not affected. The unit test `AllLessonsTest` checks every lesson file on each build.

## Answer keys — `app/src/main/assets/answers/001.txt … 091.txt` (rebuild)

One file per lesson, plain UTF-8 text. Lines:

| Line | Meaning |
|---|---|
| `# …` | comment |
| `## УПРАЖНЕНИЯ · Exercises` | the exercise section (matched by the Bulgarian part of the lesson's `##` title) |
| `3. ходя \| вървя / ходя пеша` | answers for the blanks of exercise 3, in order; `\|` separates blanks, `/` separates accepted alternatives (the first one is shown) |
| `3. [case] б \| г` | letter case matters (`[case]`) · `[set]` = the words may come in any order |
| `3. * \| * Казвам се Том.` | free answer (not graded); text after `* ` is shown as an example |
| `3. се \| —` | `—` = nothing belongs in this blank: empty counts as correct |
| `5. = ма́ма · вода́` | solution of exercise 5, shown with "Show answers" (`**bold**` allowed) |
| `- В \| Н` / `= text` | answers / solution for blanks outside numbered exercises (e.g. the final test) |

Comparison ignores stress marks, quotes, punctuation, extra spaces and letter case (unless `[case]`).
`AllLessonsTest` fails the build if a key does not fit its lesson (wrong number of answers for an exercise, unknown
exercise or section); in the app a section whose key does not fit simply shows no check buttons.

## Icons — `app/src/main/res/drawable/` (rebuild)

Selected Lucide icons as vector drawables (see `tools/dev/README.md` to regenerate). Launcher icon: `ic_launcher_foreground.xml` + `launcher_background` colour.

## Backup rules — `app/src/main/res/xml/data_extraction_rules.xml`

No cloud backup; a user-started device-to-device transfer may copy progress and settings. Recommended way to keep a copy: Settings › Export progress.
