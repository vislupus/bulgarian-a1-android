package com.vislupus.bulgariana1.domain.lesson

/** Text the renderer and the lesson page need from the app's localized resources. */
data class RenderStrings(
    /** Accessibility label of an answer field, e.g. "Answer %1$d". */
    val answerLabel: String,
    /** Accessibility label of a tick box, e.g. "Tick %1$d". */
    val tickLabel: String,
    val checkAnswers: String = "Check answers",
    val showAnswers: String = "Show answers",
    val hideAnswers: String = "Hide answers",
    /** Label in front of an exercise's solution text. */
    val solutionLabel: String = "Answer:",
    /** Label in front of the example of a free answer. */
    val exampleLabel: String = "Example:",
    val resultCorrect: String = "%1\$d of %2\$d correct",
    val resultAllCorrect: String = "All correct (%1\$d of %1\$d). Well done!",
    val resultEmpty: String = "%1\$d not answered yet",
    val resultFree: String = "Free answers (translations, your own sentences) are not checked: compare them with the examples under “Show answers”.",
    val latinHint: String = "Some answers contain Latin letters. Switch the keyboard to Bulgarian.",
    /** Accessibility text of the marks next to checked fields. */
    val markCorrect: String = "correct",
    val markWrong: String = "wrong",
)

/** Answer fields are identified by "<section key>-b<n>" (text) and "<section key>-c<n>" (tick box). */
object FieldKeys {
    const val DAY_READ_ALOUD = "day-read"
    const val DAY_EXERCISES = "day-exercises"
    const val DAY_PAPER = "day-paper"
    val dayKeys = listOf(DAY_READ_ALOUD, DAY_EXERCISES, DAY_PAPER)

    private val pattern = Regex("^(?:[0-9a-f]{8}-[bc][0-9]{1,4}|day-(?:read|exercises|paper))$")

    fun isValid(key: String): Boolean = pattern.matches(key)
    fun isTick(key: String): Boolean = key.startsWith("day-") || key.contains("-c")
}

data class RenderedLesson(
    val lesson: Lesson,
    /** HTML of the lesson body (header, key box, sections, daily check list). */
    val bodyHtml: String,
    /** All answer-field keys on the page, including the three daily ticks. */
    val fieldKeys: List<String>,
    /** Expected answers by field key (only sections whose answer key matched their blanks). */
    val answers: Map<String, FieldAnswer> = emptyMap(),
    /** Answer-key mismatches (wrong number of answers, unknown sections ...); such sections get no check. */
    val answerProblems: List<String> = emptyList(),
) {
    /** Number of exercise fields (text blanks and tick boxes) without the daily ticks. */
    val exerciseFieldCount: Int get() = fieldKeys.count { !it.startsWith("day-") }
}

/** Turns a parsed [Lesson] into HTML for the lesson WebView. Pure Kotlin, no Android dependencies. */
object LessonRenderer {

    /** Weeks whose daily check list shows English glosses (as in the printed book). */
    private const val GLOSS_UNTIL_WEEK = 7

    /** [answerKey] (assets/answers/NNN.txt) adds "Check answers" / "Show answers" to the exercise sections. */
    fun render(lesson: Lesson, strings: RenderStrings, answerKey: AnswerKey? = null): RenderedLesson {
        val keys = ArrayList<String>()
        val answers = LinkedHashMap<String, FieldAnswer>()
        val problems = ArrayList<String>()
        val unusedKeySections = answerKey?.sections.orEmpty().toMutableList()
        val counter = intArrayOf(0) // running number for accessibility labels
        val html = StringBuilder(32 * 1024)
        val meta = lesson.meta

        html.append("<header class=\"lh\"><div class=\"crumb\">СЕДМИЦА ").append(meta.week)
            .append(" · ").append(Html.escape(meta.unitBulgarian))
        if (meta.unitEnglish.isNotEmpty()) html.append(" <em>").append(Html.escape(meta.unitEnglish)).append("</em>")
        html.append("</div><div class=\"titlebar\"><div class=\"num\">").append(meta.number)
            .append(".</div><div class=\"ttl\"><h1>").append(Html.escape(meta.title)).append("</h1>")
        if (meta.subtitle.isNotEmpty()) html.append("<div class=\"sub\">").append(Html.escape(meta.subtitle)).append("</div>")
        html.append("</div></div></header>")

        if (lesson.keyText.isNotEmpty()) {
            val fields = FieldWriter(LessonParser.sectionKey("#KEYBOX", 1), keys, counter, strings)
            html.append("<div class=\"keybox\">").append(LessonIcons.CIRCLE_CHECK).append("<div>")
                .append(Inline.render(lesson.keyText, fields)).append("</div></div>")
        }

        html.append("<main>")
        for (section in LessonParser.phoneOrder(lesson.sections)) {
            val fields = FieldWriter(section.key, keys, counter, strings)
            val exercise = section.kind == SectionKind.EXERCISES
            val keySection = if (exercise && answerKey != null) {
                unusedKeySections.firstOrNull { it.title.substringBefore(" · ").trim() == section.title }
                    ?.also { unusedKeySections.remove(it) }
            } else {
                null
            }
            val check = keySection?.let { ExerciseCheck(it, strings) }
            val content = StringBuilder()
            for (block in section.blocks) renderBlock(block, fields, exercise, content, 0, check)
            if (check != null) {
                val bound = check.bind(fields.textFields, section.title, problems)
                if (bound != null) {
                    answers.putAll(bound)
                    check.solutions[0]?.let { content.append(check.solutionHtml(it)) }
                    content.append(check.toolbarHtml(graded = bound.values.any { !it.free }))
                }
            } else if (exercise && answerKey != null && fields.textFields.isNotEmpty()) {
                problems += "section \"${section.title}\": no answers in the answer key"
            }
            appendSection(section, content, html)
        }
        html.append("</main>")
        for (unused in unusedKeySections) {
            problems += "answer key line ${unused.line}: no exercise section \"${unused.title}\" in the lesson"
        }

        appendDailyChecklist(meta.week, keys, html)
        return RenderedLesson(lesson, html.toString(), keys, answers, problems)
    }

    private fun appendSection(section: Section, content: CharSequence, html: StringBuilder) {
        val title = Html.escape(section.title)
        val gloss = if (section.gloss.isEmpty()) "" else "<span class=\"gl\">${Html.escape(section.gloss)}</span>"
        when (section.kind) {
            SectionKind.KEY_POINTS, SectionKind.EXERCISES, SectionKind.MORE, SectionKind.WRITE_ON_PAPER -> {
                val (css, icon) = when (section.kind) {
                    SectionKind.KEY_POINTS -> "k-key" to LessonIcons.CLIPBOARD_CHECK
                    SectionKind.EXERCISES -> "k-ex" to LessonIcons.PENCIL
                    SectionKind.MORE -> "k-more" to LessonIcons.BOOK_OPEN
                    else -> "k-write" to LessonIcons.NOTEBOOK_PEN
                }
                html.append("<section class=\"sec tabbed ").append(css).append("\"><h2 class=\"tab\"><span>")
                    .append(title).append(gloss).append("</span>").append(icon).append("</h2><div class=\"tb\">")
                    .append(content).append("</div></section>")
            }
            SectionKind.TIP -> html.append("<section class=\"sec tip\"><div class=\"tipbox\">")
                .append(LessonIcons.LIGHTBULB).append("<div><h2 class=\"tl\">").append(title).append(gloss)
                .append("</h2>").append(content).append("</div></div></section>")
            SectionKind.SELF_CHECK, SectionKind.PLAIN -> {
                val css = if (section.kind == SectionKind.SELF_CHECK) "sec plain check" else "sec plain"
                html.append("<section class=\"").append(css).append("\">")
                if (title.isNotEmpty()) html.append("<h2>").append(title).append(gloss).append("</h2>")
                html.append(content).append("</section>")
            }
        }
    }

    private fun appendDailyChecklist(week: Int, keys: MutableList<String>, html: StringBuilder) {
        val gloss = week <= GLOSS_UNTIL_WEEK
        val items = listOf(
            FieldKeys.DAY_READ_ALOUD to ("Четох на глас" to "read aloud"),
            FieldKeys.DAY_EXERCISES to ("Направих упражненията" to "exercises done"),
            FieldKeys.DAY_PAPER to ("Писах на хартия" to "wrote on paper"),
        )
        html.append("<section class=\"today\"><h2>ДНЕС <span class=\"gl\">Today</span></h2>")
        for ((key, label) in items) {
            keys += key
            html.append("<label class=\"dayrow\"><input type=\"checkbox\" class=\"chk\" data-k=\"").append(key)
                .append("\"><span>").append(label.first)
            if (gloss) html.append(" <em>").append(label.second).append("</em>")
            html.append("</span></label>")
        }
        html.append("</section>")
    }

    private fun renderBlock(
        block: Block,
        fields: FieldWriter,
        exercise: Boolean,
        out: StringBuilder,
        depth: Int = 0,
        check: ExerciseCheck? = null,
    ) {
        when (block) {
            is Paragraph -> out.append("<p>").append(Inline.render(block.text, fields)).append("</p>")
            is Table -> renderTable(block, fields, exercise, out)
            is Quote -> {
                out.append("<blockquote>")
                if (block.title != null) out.append("<p class=\"bt\">").append(Inline.render(block.title, fields)).append("</p>")
                for (b in block.blocks) renderBlock(b, fields, exercise, out, depth + 1)
                out.append("</blockquote>")
            }
            is ListBlock -> {
                if (block.ordered) {
                    out.append("<ol")
                    if (block.start != 1) out.append(" start=\"").append(block.start).append('"')
                    out.append('>')
                } else {
                    out.append("<ul>")
                }
                // Top-level numbered items of an exercise section are the exercises 1, 2, 3 ...
                val numbersExercises = exercise && block.ordered && depth == 0
                block.items.forEachIndexed { i, item ->
                    val number = block.start + i
                    if (numbersExercises) fields.exercise = number
                    if (item.checkbox) {
                        out.append("<li class=\"cb\"><label>").append(fields.tick()).append("<span>")
                        renderItemBlocks(item.blocks, fields, exercise, out, depth)
                        out.append("</span></label></li>")
                    } else {
                        out.append("<li>")
                        renderItemBlocks(item.blocks, fields, exercise, out, depth)
                        if (numbersExercises && check != null) {
                            check.exercisesSeen += number
                            check.solutions[number]?.let { out.append(check.solutionHtml(it)) }
                        }
                        out.append("</li>")
                    }
                }
                if (numbersExercises) fields.exercise = 0
                out.append(if (block.ordered) "</ol>" else "</ul>")
            }
            is Fence -> out.append(Diagrams.render(block, fields))
        }
    }

    /** A list item's leading paragraph is rendered inline (no <p>) so it lines up with the marker. */
    private fun renderItemBlocks(blocks: List<Block>, fields: FieldWriter, exercise: Boolean, out: StringBuilder, depth: Int) {
        blocks.forEachIndexed { i, b ->
            if (i == 0 && b is Paragraph) out.append(Inline.render(b.text, fields))
            else renderBlock(b, fields, exercise, out, depth + 1)
        }
    }

    private fun renderTable(table: Table, fields: FieldWriter, exercise: Boolean, out: StringBuilder) {
        val cols = table.columnCount
        val css = when {
            table.header == null -> "grid"
            cols >= 4 -> "wide"
            else -> ""
        }
        out.append("<div class=\"tw\"><table")
        if (css.isNotEmpty()) out.append(" class=\"").append(css).append('"')
        out.append('>')
        table.header?.let { header ->
            out.append("<thead><tr>")
            for (cell in header) out.append("<th>").append(Inline.render(cell, fields)).append("</th>")
            out.append("</tr></thead>")
        }
        out.append("<tbody>")
        for (row in table.rows) {
            out.append("<tr>")
            for (cell in row) {
                out.append("<td>")
                // Empty cells of tables inside exercises are places to write (forms, tables to fill in).
                if (cell.isEmpty() && exercise && table.header != null) out.append(fields.blank(12, wide = true))
                else out.append(Inline.render(cell, fields))
                out.append("</td>")
            }
            out.append("</tr>")
        }
        out.append("</tbody></table></div>")
    }
}

/** Allocates stable field keys inside one section and writes the input elements. */
internal class FieldWriter(
    private val sectionKey: String,
    private val allKeys: MutableList<String>,
    private val counter: IntArray,
    private val strings: RenderStrings,
) {
    private var blanks = 0
    private var ticks = 0

    /** Number of the exercise being rendered (0 = outside the numbered exercises). */
    var exercise = 0

    /** Text fields of this section in page order, with their exercise number. */
    val textFields = ArrayList<Pair<String, Int>>()

    fun blank(underscores: Int, wide: Boolean = false): String {
        val key = "$sectionKey-b${blanks++}"
        allKeys += key
        textFields += key to exercise
        val n = ++counter[0]
        // Width in "ch": a single underscore is a one-letter gap; long runs are capped for the phone width.
        val width = when {
            wide -> 0.0
            underscores <= 1 -> 2.2
            else -> (underscores * 0.6).coerceIn(3.0, 14.0)
        }
        val label = Html.escape(String.format(java.util.Locale.ROOT, strings.answerLabel, n))
        val widthAttr = if (wide) "" else " data-w=\"${"%.1f".format(java.util.Locale.ROOT, width)}\" style=\"width:${"%.1f".format(java.util.Locale.ROOT, width)}ch\""
        return "<input type=\"text\" class=\"blank${if (wide) " cell" else ""}\" data-k=\"$key\"$widthAttr" +
            " aria-label=\"$label\" autocomplete=\"off\" autocorrect=\"off\" autocapitalize=\"off\"" +
            " spellcheck=\"false\" enterkeyhint=\"next\" lang=\"bg\">"
    }

    fun tick(): String {
        val key = "$sectionKey-c${ticks++}"
        allKeys += key
        val n = ++counter[0]
        val label = Html.escape(String.format(java.util.Locale.ROOT, strings.tickLabel, n))
        return "<input type=\"checkbox\" class=\"chk\" data-k=\"$key\" aria-label=\"$label\">"
    }
}

/** Inline markdown: **bold**, *italic*, ___ blanks, line breaks. */
internal object Inline {
    private val blank = Regex("_+")
    private val bold = Regex("\\*\\*(.+?)\\*\\*")
    private val italic = Regex("(?<!\\*)\\*(?=\\S)([^*\\n]+?)(?<=\\S)\\*(?!\\*)")

    fun render(text: String, fields: FieldWriter): String {
        var s = Html.escape(text)
        s = blank.replace(s) { fields.blank(it.value.length) }
        return emphasis(s).replace("\n", "<br>")
    }

    /** Bold and italic only (answer-key texts: underscores stay text). */
    fun renderText(text: String): String = emphasis(Html.escape(text))

    private fun emphasis(escaped: String): String {
        var s = bold.replace(escaped) { "<b>${it.groupValues[1]}</b>" }
        s = italic.replace(s) { "<i>${it.groupValues[1]}</i>" }
        return s
    }
}

internal object Html {
    fun escape(s: String): String {
        if (s.none { it == '&' || it == '<' || it == '>' || it == '"' }) return s
        val sb = StringBuilder(s.length + 16)
        for (c in s) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }
}

/** Binds one exercise section to its part of the answer key and writes the check controls. */
internal class ExerciseCheck(private val key: KeySection, private val strings: RenderStrings) {
    val solutions: Map<Int, String> get() = key.solutions

    /** Numbers of the exercises rendered in this section. */
    val exercisesSeen = HashSet<Int>()

    /** Field key -> answer, or null (with a problem added) when the key does not fit the blanks. */
    fun bind(fields: List<Pair<String, Int>>, sectionTitle: String, problems: MutableList<String>): Map<String, FieldAnswer>? {
        val where = "section \"$sectionTitle\" (answer key line ${key.line})"
        val before = problems.size
        for (n in key.solutions.keys) {
            if (n != 0 && n !in exercisesSeen) problems += "$where: solution for exercise $n, which does not exist"
        }
        val expected = fields.groupingBy { it.second }.eachCount()
        val given = key.answers.filter { it.exercise != 0 }.groupingBy { it.exercise }.eachCount()
        for (n in given.keys) {
            if (n !in exercisesSeen) problems += "$where: answers for exercise $n, which does not exist"
            else if (given[n] != expected[n]) problems += "$where: exercise $n has ${expected[n] ?: 0} blanks but ${given[n]} answers"
        }
        if (problems.size == before && key.answers.size != fields.size) {
            val missing = expected.filterKeys { it != 0 && it !in given }.entries.joinToString { "exercise ${it.key}: ${it.value}" }
            problems += "$where: ${fields.size} blanks but ${key.answers.size} answers" +
                if (missing.isEmpty()) "" else " (no answer line for $missing)"
        }
        if (problems.size == before) {
            key.answers.forEachIndexed { i, a ->
                val fieldExercise = fields[i].second
                if (a.exercise != 0 && a.exercise != fieldExercise) {
                    problems += "$where, line ${a.line}: answer for exercise ${a.exercise} falls on a blank of exercise $fieldExercise"
                    return null
                }
            }
        }
        if (problems.size != before) return null
        return fields.indices.associate { fields[it].first to key.answers[it].answer }
    }

    fun solutionHtml(text: String): String =
        "<div class=\"sol\" hidden><b>" + Html.escape(strings.solutionLabel) + "</b> " + Inline.renderText(text) + "</div>"

    fun toolbarHtml(graded: Boolean): String = buildString {
        append("<div class=\"ck\"><div class=\"ckb\">")
        if (graded) {
            append("<button type=\"button\" class=\"ck-check\">").append(LessonIcons.CHECK)
                .append("<span>").append(Html.escape(strings.checkAnswers)).append("</span></button>")
        }
        append("<button type=\"button\" class=\"ck-show\" aria-pressed=\"false\">").append(LessonIcons.EYE)
            .append("<span>").append(Html.escape(strings.showAnswers)).append("</span></button></div>")
        append("<p class=\"ck-res\" role=\"status\" aria-live=\"polite\" hidden></p></div>")
    }
}
