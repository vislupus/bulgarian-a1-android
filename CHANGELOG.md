# Changelog

## 1.1.0 (versionCode 2) — 2026-12-01

- **Check answers / Show answers** in every lesson. Answer keys for all 91 lessons (`assets/answers/NNN.txt`):
  2,379 graded blanks with accepted alternatives, 199 free answers (about yourself, translations into English) with
  examples, 35 solution texts for exercises without fields (stress, matching, "find the mistakes").
- Checking ignores stress marks, punctuation, quotes, extra spaces and (unless the exercise is about letters) letter case;
  word lists can be in any order where the exercise allows it; blanks that must stay empty count as correct when empty.
  Latin letters typed by mistake get a hint. Changing an answer clears its mark.
- New colours `ok`, `ok_bg`, `bad`, `bad_bg` (light and dark, contrast ≥ 4.5:1), new EN/BG texts.
- `build-config.json` now records the release certificate fingerprint (policy `existing`).
- Build: the literal BOM characters in the Kotlin sources are written as `\uFEFF` (lint `ByteOrderMark`); U+2028/2029 in
  the JSON quoting are escapes too.

## 1.0.0 (versionCode 1) — 2026-12-01

First version.

- All 91 lessons of the printed A1 textbook (13 weeks, Monday–Saturday new material, Sunday review), read directly from the same Markdown files that produce the book. Day N = textbook page N.
- Lesson pages styled like the book: week band, numbered title, yellow key box, blue section tabs, letter cards, diagrams, clocks, position pictures and the letter-style table of day 6; light and dark theme.
- Fill-in fields for every `____` blank, the empty cells of exercise tables and every ☐ tick box; answers are saved automatically on the phone (SQLite). Daily check list (read aloud / exercises / wrote on paper) marks a day as completed.
- Course list with a "Continue" card, progress per day and overall progress; previous/next navigation; the reading position of each lesson is remembered.
- Settings: app language English (default) or Bulgarian, theme (system/light/dark), lesson text size 80–160 % on top of the phone's own text size, stress marks on/off, help for typing in Cyrillic, export/import of progress (versioned JSON), delete all progress, reset settings.
- No internet permission, no accounts, no ads, no analytics; no cloud backup (exercises can contain personal details).
- One-click Windows build `build-release.bat` with automatic project-local signing key on the first run, lint, unit tests, release build, signature and APK checks, and publication to `dist/`.

Build fixes before the first release (same version, nothing was published yet):

- Lint `NewApi`: `android:accessibilityHeading` moved from the `SectionHeader` style in `values/` to `values-v28/` (API 26–27 use the same style without it).
- `build-release.ps1`: after a failed build every lint error is listed (Gradle shows only the first); empty stderr lines are no longer printed as `System.Management.Automation.RemoteException`.
- Lint `ByteOrderMark`: the invisible U+FEFF character used to strip a leading BOM from lesson and progress files is now written as the escape `\uFEFF` in the Kotlin sources (same behaviour).
