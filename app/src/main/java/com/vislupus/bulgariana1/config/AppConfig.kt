package com.vislupus.bulgariana1.config

/** App languages. English is the default, independent of the phone's system language. */
enum class AppLanguage(val tag: String) {
    ENGLISH("en"),
    BULGARIAN("bg");

    companion object {
        fun fromTag(tag: String?): AppLanguage? = entries.firstOrNull { it.tag == tag }
    }
}

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Typed behaviour defaults. This is the single source of truth for every value below;
 * see CONFIG.md for what each setting does and whether it needs a rebuild.
 * Colours live in res/values(-night)/colors.xml, sizes in res/values/dimens.xml,
 * texts in res/values(-bg)/strings.xml and the lesson look in assets/lesson/lesson.css.
 */
object AppConfig {
    // ---- User-changeable settings: defaults and allowed ranges ----
    val DEFAULT_LANGUAGE = AppLanguage.ENGLISH
    val DEFAULT_THEME = ThemeMode.SYSTEM

    /** Lesson text size in percent of the phone's own text size (system font scale is kept). */
    const val TEXT_SCALE_DEFAULT = 100
    const val TEXT_SCALE_MIN = 80
    const val TEXT_SCALE_MAX = 160
    const val TEXT_SCALE_STEP = 10

    /** Show the study-aid stress marks (´) in lessons, as in the printed book. */
    const val SHOW_STRESS_MARKS_DEFAULT = true

    // ---- Lesson pages ----
    /** Wait this long after the last keystroke before an answer is written to the database (ms). */
    const val ANSWER_SAVE_DEBOUNCE_MS = 400
    /** How often the reading position is reported while scrolling (ms). */
    const val SCROLL_REPORT_INTERVAL_MS = 500
    /** Longest accepted answer in one field (characters). */
    const val MAX_ANSWER_LENGTH = 300

    const val LESSON_ASSET_DIR = "lessons"
    /** Answer keys: answers/NNN.txt (NNN = lesson number); format in AnswerKeyParser. */
    const val ANSWER_ASSET_DIR = "answers"
    const val LESSON_CSS_ASSET = "lesson/lesson.css"
    const val LESSON_SCRIPT_ASSET = "lesson/lesson.js"

    // ---- Import / export of progress ----
    const val EXPORT_FILE_PREFIX = "bulgarian-a1-progress"
    const val IMPORT_MAX_BYTES = 2 * 1024 * 1024
    const val IMPORT_MAX_ANSWERS = 50_000
}
