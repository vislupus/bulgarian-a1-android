package com.vislupus.bulgariana1.domain.lesson

import java.util.Locale

/** Values injected into a lesson page for its script (lesson.js). */
data class PageState(
    /** Random per-page token; the native bridge only accepts saves that carry a known token. */
    val token: String,
    val answers: Map<String, String>,
    val scrollRatio: Float,
    val saveDebounceMs: Int,
    val scrollReportMs: Int,
    val maxAnswerLength: Int,
)

/** Builds the complete, self-contained HTML document shown in the lesson WebView. */
object LessonPage {

    private val cssVariableName = Regex("^--[a-z0-9-]{1,40}$")
    private val cssColor = Regex("^#[0-9a-fA-F]{6}$")

    fun build(
        rendered: RenderedLesson,
        css: String,
        script: String,
        themeVariables: Map<String, String>,
        dark: Boolean,
        state: PageState,
        strings: RenderStrings? = null,
    ): String {
        val vars = StringBuilder(":root{color-scheme:").append(if (dark) "dark" else "light").append(';')
        for ((name, value) in themeVariables) {
            require(cssVariableName.matches(name) && cssColor.matches(value)) { "invalid theme variable $name" }
            vars.append(name).append(':').append(value).append(';')
        }
        vars.append('}')

        val known = rendered.fieldKeys.toHashSet()
        val answers = state.answers.filterKeys { it in known }
        val json = StringBuilder("{\"token\":").append(Json.quote(state.token))
            .append(",\"scroll\":").append(String.format(Locale.ROOT, "%.4f", state.scrollRatio.coerceIn(0f, 1f)))
            .append(",\"debounce\":").append(state.saveDebounceMs)
            .append(",\"scrollInterval\":").append(state.scrollReportMs)
            .append(",\"maxLength\":").append(state.maxAnswerLength)
            .append(",\"answers\":{")
        answers.entries.forEachIndexed { i, (k, v) ->
            if (i > 0) json.append(',')
            json.append(Json.quote(k)).append(':').append(Json.quote(v))
        }
        json.append('}')
        appendAnswerKey(json, rendered.answers)
        if (strings != null) appendMessages(json, strings)
        json.append('}')

        val meta = rendered.lesson.meta
        return buildString(rendered.bodyHtml.length + css.length + script.length + 2048) {
            append("<!DOCTYPE html><html lang=\"bg\"><head><meta charset=\"utf-8\">")
            append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
            append("<title>").append(meta.number).append(". ").append(Html.escape(meta.title)).append("</title>")
            append("<style>").append(vars).append(css).append("</style></head><body class=\"")
            append(if (meta.isReview) "review" else "lesson").append("\">")
            append(rendered.bodyHtml)
            append("<script>window.__lesson=").append(json).append(";</script>")
            append("<script>").append(script).append("</script></body></html>")
        }
    }
}

/** "key": expected answers by field key: a = accepted, c = case-sensitive, o = any word order,
 * e = empty is correct, f = free, x = example. */
private fun appendAnswerKey(json: StringBuilder, answers: Map<String, FieldAnswer>) {
    json.append(",\"key\":{")
    answers.entries.forEachIndexed { i, (field, answer) ->
        if (i > 0) json.append(',')
        json.append(Json.quote(field)).append(":{\"a\":[")
        answer.accepted.forEachIndexed { j, a -> if (j > 0) json.append(','); json.append(Json.quote(a)) }
        json.append(']')
        if (answer.caseSensitive) json.append(",\"c\":1")
        if (answer.anyOrder) json.append(",\"o\":1")
        if (answer.emptyIsCorrect) json.append(",\"e\":1")
        if (answer.free) json.append(",\"f\":1")
        answer.example?.let { json.append(",\"x\":").append(Json.quote(it)) }
        json.append('}')
    }
    json.append('}')
}

/** "msg": localized texts the script shows after checking. */
private fun appendMessages(json: StringBuilder, s: RenderStrings) {
    val messages = listOf(
        "show" to s.showAnswers, "hide" to s.hideAnswers, "example" to s.exampleLabel,
        "correct" to s.resultCorrect, "allCorrect" to s.resultAllCorrect, "empty" to s.resultEmpty,
        "free" to s.resultFree, "latin" to s.latinHint, "markOk" to s.markCorrect, "markBad" to s.markWrong,
    )
    json.append(",\"msg\":{")
    messages.forEachIndexed { i, (k, v) -> if (i > 0) json.append(','); json.append(Json.quote(k)).append(':').append(Json.quote(v)) }
    json.append('}')
}

/** Minimal JSON string quoting that is also safe inside an HTML <script> element. */
internal object Json {
    fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2).append('"')
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '<' -> sb.append("\\u003c")
                c == '>' -> sb.append("\\u003e")
                c == '&' -> sb.append("\\u0026")
                c == '\u2028' -> sb.append("\\u2028")
                c == '\u2029' -> sb.append("\\u2029")
                c < ' ' -> sb.append(String.format(Locale.ROOT, "\\u%04x", c.code))
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }
}
