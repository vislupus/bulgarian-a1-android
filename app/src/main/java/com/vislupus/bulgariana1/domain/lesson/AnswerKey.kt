package com.vislupus.bulgariana1.domain.lesson

/** Expected answer of one blank. */
data class FieldAnswer(
    /** Accepted answers; the first one is shown as the correct answer. Empty for free answers. */
    val accepted: List<String>,
    /** Compare letter case too (e.g. "write the small letter"). */
    val caseSensitive: Boolean = false,
    /** The words may come in any order (e.g. "sort the words into groups"). */
    val anyOrder: Boolean = false,
    /** Personal answer (about yourself, your own sentence): never graded, [example] is shown instead. */
    val free: Boolean = false,
    val example: String? = null,
) {
    /** "—" among the accepted answers: nothing belongs in this blank, so leaving it empty is correct. */
    val emptyIsCorrect: Boolean get() = accepted.any { it == EMPTY || it == "-" }

    companion object {
        const val EMPTY = "—"
    }
}

/** Answer of one blank together with the exercise it belongs to (0 = a "-" line, any exercise). */
data class KeyedAnswer(val exercise: Int, val answer: FieldAnswer, val line: Int)

/** Answer key of one exercise section ("## <section title>" in answers/NNN.txt). */
data class KeySection(
    val title: String,
    /** Answers in the order of the section's blanks. */
    val answers: List<KeyedAnswer>,
    /** Solutions shown with "Show answers": exercise number -> text; key 0 = for the whole section. */
    val solutions: Map<Int, String>,
    val line: Int,
)

data class AnswerKey(val sections: List<KeySection>)

class AnswerKeyFormatException(message: String) : IllegalArgumentException(message)

/**
 * Parses an answer-key file (assets/answers/NNN.txt):
 *
 * ```
 * # comment
 * ## УПРАЖНЕНИЯ · Exercises        <- exercise section, matched by its Bulgarian title
 * 1. в | е | и                     <- one answer per blank of exercise 1, in order
 * 2. [case] б | г                  <- letter case matters
 * 3. [set] парк музей | вода жена   <- words in any order
 * 4. ходя / вървя | *              <- "/" = other correct answers; "*" = free answer
 * 5. се | —                        <- "—" = nothing belongs here (an empty blank is correct)
 * 6. * Казвам се Том.              <- free answer with an example
 * 7. = ма́ма · вода́                 <- solution text for exercise 7 (shown with "Show answers")
 * - В | Н                          <- answers for blanks outside numbered exercises
 * = text                           <- solution for the whole section
 * ```
 */
object AnswerKeyParser {

    private val numbered = Regex("^(\\d{1,2})\\.(?:\\s+(.*))?$")
    private val dashed = Regex("^-(?:\\s+(.*))?$")
    private val sectionSolution = Regex("^=\\s*(.*)$")
    private const val CASE_FLAG = "[case]"
    private const val SET_FLAG = "[set]"

    fun parse(source: String): AnswerKey {
        val sections = ArrayList<KeySection>()
        var title: String? = null
        var titleLine = 0
        var answers = ArrayList<KeyedAnswer>()
        var solutions = LinkedHashMap<Int, String>()
        var answeredExercises = HashSet<Int>()

        fun finish() {
            val t = title ?: return
            if (answers.isEmpty() && solutions.isEmpty()) fail(titleLine, "section \"$t\" has no entries")
            sections += KeySection(t, answers, solutions, titleLine)
        }

        val lines = source.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')
        lines.forEachIndexed { index, raw ->
            val n = index + 1
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("## ") -> {
                    finish()
                    title = line.removePrefix("## ").trim().also { if (it.isEmpty()) fail(n, "empty section title") }
                    titleLine = n
                    answers = ArrayList()
                    solutions = LinkedHashMap()
                    answeredExercises = HashSet()
                }
                line.startsWith("#") -> Unit // comment
                else -> {
                    if (title == null) fail(n, "entry before the first \"## \" section title")
                    val num = numbered.matchEntire(line)
                    val dash = if (num == null) dashed.matchEntire(line) else null
                    val sol = if (num == null && dash == null) sectionSolution.matchEntire(line) else null
                    when {
                        num != null -> {
                            val exercise = num.groupValues[1].toInt()
                            if (exercise == 0) fail(n, "exercise numbers start at 1")
                            val body = num.groupValues[2].trim()
                            if (body.isEmpty()) fail(n, "exercise $exercise has no answers")
                            if (body.startsWith("=")) {
                                val text = body.removePrefix("=").trim()
                                if (text.isEmpty()) fail(n, "empty solution")
                                if (solutions.put(exercise, text) != null) fail(n, "second solution for exercise $exercise")
                            } else {
                                if (!answeredExercises.add(exercise)) fail(n, "second answer line for exercise $exercise")
                                answers += parseAnswers(body, n).map { KeyedAnswer(exercise, it, n) }
                            }
                        }
                        dash != null -> {
                            val body = dash.groupValues[1].trim()
                            if (body.isEmpty()) fail(n, "\"-\" line without answers")
                            answers += parseAnswers(body, n).map { KeyedAnswer(0, it, n) }
                        }
                        sol != null -> {
                            val text = sol.groupValues[1].trim()
                            if (text.isEmpty()) fail(n, "empty solution")
                            if (solutions.put(0, text) != null) fail(n, "second solution for the section")
                        }
                        else -> fail(n, "expected \"N. answers\", \"- answers\", \"= solution\" or \"## title\"")
                    }
                }
            }
        }
        finish()
        return AnswerKey(sections)
    }

    private fun parseAnswers(body: String, line: Int): List<FieldAnswer> {
        var text = body
        var caseSensitive = false
        var anyOrder = false
        while (text.startsWith("[")) {
            when {
                text.startsWith(CASE_FLAG) -> { caseSensitive = true; text = text.removePrefix(CASE_FLAG).trim() }
                text.startsWith(SET_FLAG) -> { anyOrder = true; text = text.removePrefix(SET_FLAG).trim() }
                else -> fail(line, "unknown flag in \"$text\" (known: $CASE_FLAG, $SET_FLAG)")
            }
            if (text.isEmpty()) fail(line, "no answers after the flags")
        }
        return text.split('|').map { item ->
            val a = item.trim()
            when {
                a.isEmpty() -> fail(line, "empty answer between \"|\"")
                a == "*" -> FieldAnswer(emptyList(), free = true)
                a.startsWith("* ") -> FieldAnswer(emptyList(), free = true, example = a.removePrefix("* ").trim())
                a.startsWith("*") -> fail(line, "free answer must be \"*\" or \"* example\": $a")
                else -> {
                    val alternatives = a.split('/').map { it.trim() }
                    if (alternatives.any { it.isEmpty() }) fail(line, "empty alternative in \"$a\"")
                    FieldAnswer(alternatives, caseSensitive, anyOrder)
                }
            }
        }
    }

    private fun fail(line: Int, message: String): Nothing = throw AnswerKeyFormatException("line $line: $message")
}
