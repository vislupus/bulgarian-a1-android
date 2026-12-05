package com.vislupus.bulgariana1.domain.lesson

import java.util.zip.CRC32

/**
 * Parses the textbook's lesson files (the same Markdown files that produce the printed book).
 *
 * Supported subset: YAML-like front matter, `# title`, `> key box`, column markers
 * `<!-- PAGE n · LEFT|RIGHT COLUMN -->`, `## sections`, paragraphs, `**bold**`, `*italic*`,
 * pipe tables, block quotes, ordered/bullet lists (with indented content), `☐` checkboxes,
 * fenced blocks and `___` answer blanks.
 */
object LessonParser {

    private val frontMatter = Regex("^---\\n(.*?)\\n---\\n(.*)$", RegexOption.DOT_MATCHES_ALL)
    private val columnMarker = Regex("<!--\\s*PAGE\\s+(\\d+)\\s*·\\s*(LEFT|RIGHT) COLUMN\\s*-->")

    fun parse(source: String): Lesson {
        val text = source.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val match = frontMatter.find(text) ?: throw LessonFormatException("missing front matter")
        val fields = parseFrontMatter(match.groupValues[1])
        val meta = buildMeta(fields)
        val body = match.groupValues[2]

        val markers = columnMarker.findAll(body).toList()
        if (markers.size != 2) throw LessonFormatException("lesson ${meta.number}: expected 2 column markers, found ${markers.size}")
        val head = body.substring(0, markers[0].range.first)
        val columns = HashMap<Column, String>()
        markers.forEachIndexed { i, m ->
            val page = m.groupValues[1].toInt()
            if (page != meta.pdfPage) throw LessonFormatException("lesson ${meta.number}: column marker page $page != pdf_page ${meta.pdfPage}")
            val column = Column.valueOf(m.groupValues[2])
            val end = if (i + 1 < markers.size) markers[i + 1].range.first else body.length
            if (columns.put(column, body.substring(m.range.last + 1, end)) != null) {
                throw LessonFormatException("lesson ${meta.number}: duplicate $column column")
            }
        }
        val left = columns[Column.LEFT] ?: throw LessonFormatException("lesson ${meta.number}: missing LEFT column")
        val right = columns[Column.RIGHT] ?: throw LessonFormatException("lesson ${meta.number}: missing RIGHT column")

        val keyText = head.lines().filter { it.startsWith(">") }
            .joinToString("\n") { it.removePrefix(">").trim() }.trim()

        val sections = ArrayList<Section>()
        val keyCounts = HashMap<String, Int>()
        for ((column, columnText) in listOf(Column.LEFT to left, Column.RIGHT to right)) {
            for ((title, lines) in splitSections(columnText)) {
                val (main, gloss) = splitTitle(title)
                val normalized = main.trim().uppercase()
                val occurrence = keyCounts.merge(normalized, 1, Int::plus) ?: 1
                sections += Section(
                    title = main,
                    gloss = gloss,
                    kind = kindOf(main),
                    column = column,
                    sourceIndex = sections.size,
                    key = sectionKey(normalized, occurrence),
                    blocks = BlockParser.parse(lines),
                )
            }
        }
        return Lesson(meta, keyText, sections)
    }

    /** Sections in the order used on the phone (one column). The textbook order is kept within groups. */
    fun phoneOrder(sections: List<Section>): List<Section> {
        val main = sections.filter {
            it.kind == SectionKind.PLAIN || it.kind == SectionKind.EXERCISES
        }
        val before = sections.filter { it.kind == SectionKind.KEY_POINTS } +
            sections.filter { it.kind == SectionKind.MORE }
        val firstExercise = main.indexOfFirst { it.kind == SectionKind.EXERCISES }.let { if (it < 0) main.size else it }
        return main.subList(0, firstExercise) + before + main.subList(firstExercise, main.size) +
            sections.filter { it.kind == SectionKind.SELF_CHECK } +
            sections.filter { it.kind == SectionKind.WRITE_ON_PAPER } +
            sections.filter { it.kind == SectionKind.TIP }
    }

    internal fun kindOf(title: String): SectionKind {
        val t = title.trim().uppercase()
        return when {
            t.startsWith("НАЙ-ВАЖНОТО") -> SectionKind.KEY_POINTS
            t.startsWith("УПРАЖНЕНИ") || t.startsWith("ТЕСТ") || t.startsWith("ЧАСТ") || t.startsWith("ИЗПИТ") -> SectionKind.EXERCISES
            t.startsWith("И ОЩЕ") -> SectionKind.MORE
            t.startsWith("НАПИШИ НА ХАРТИЯ") -> SectionKind.WRITE_ON_PAPER
            t.startsWith("СЪВЕТ") || t.startsWith("ВНИМАНИЕ") -> SectionKind.TIP
            t.startsWith("ПРОВЕРИ СЕ") -> SectionKind.SELF_CHECK
            else -> SectionKind.PLAIN
        }
    }

    internal fun sectionKey(normalizedTitle: String, occurrence: Int): String {
        val crc = CRC32()
        crc.update("$normalizedTitle#$occurrence".toByteArray(Charsets.UTF_8))
        return String.format(java.util.Locale.ROOT, "%08x", crc.value)
    }

    private fun splitTitle(title: String): Pair<String, String> {
        val i = title.indexOf(" · ")
        return if (i < 0) title.trim() to "" else title.substring(0, i).trim() to title.substring(i + 3).trim()
    }

    private fun splitSections(text: String): List<Pair<String, List<String>>> {
        val result = ArrayList<Pair<String, List<String>>>()
        var title: String? = null
        var lines = ArrayList<String>()
        var inFence = false
        for (line in text.split('\n')) {
            if (line.trimStart().startsWith("```")) inFence = !inFence
            if (!inFence && line.startsWith("## ")) {
                if (title != null || lines.any { it.isNotBlank() }) result += (title ?: "") to lines
                title = line.removePrefix("## ").trim()
                lines = ArrayList()
            } else {
                lines += line
            }
        }
        if (title != null || lines.any { it.isNotBlank() }) result += (title ?: "") to lines
        return result
    }

    private fun parseFrontMatter(text: String): Map<String, String> {
        val map = HashMap<String, String>()
        for (line in text.split('\n')) {
            val i = line.indexOf(':')
            if (i <= 0) continue
            map[line.substring(0, i).trim()] = line.substring(i + 1).trim().removeSurrounding("\"")
        }
        return map
    }

    private fun buildMeta(f: Map<String, String>): LessonMeta {
        fun int(key: String) = f[key]?.toIntOrNull() ?: throw LessonFormatException("front matter: '$key' must be a number")
        fun str(key: String) = f[key] ?: throw LessonFormatException("front matter: missing '$key'")
        val number = int("lesson")
        val unit = str("unit")
        val i = unit.indexOf(" · ")
        return LessonMeta(
            number = number,
            pdfPage = int("pdf_page"),
            week = int("week"),
            day = int("day"),
            unitBulgarian = if (i < 0) unit else unit.substring(0, i).trim(),
            unitEnglish = if (i < 0) "" else unit.substring(i + 3).trim(),
            title = str("title"),
            subtitle = f["subtitle"].orEmpty(),
            isReview = f["type"] == "review",
        )
    }
}

/** Block-level parser for the Markdown subset used inside sections. */
internal object BlockParser {
    private val ordered = Regex("^(\\d{1,3})\\.\\s+(.*)$")
    private val bullet = Regex("^[-*+]\\s+(.*)$")
    private val separatorCell = Regex("^:?-{3,}:?$")
    private val fullyBold = Regex("^\\*\\*([^*]+)\\*\\*$")
    private const val ORDERED_INDENT = 3
    private const val BULLET_INDENT = 2

    fun parse(lines: List<String>): List<Block> {
        val out = ArrayList<Block>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            when {
                line.isBlank() -> i++
                isFence(line) -> {
                    val language = line.trim().removePrefix("```").trim()
                    val content = StringBuilder()
                    i++
                    while (i < lines.size && lines[i].trim() != "```") {
                        content.append(lines[i]).append('\n')
                        i++
                    }
                    if (i >= lines.size) throw LessonFormatException("unclosed ``` block")
                    i++
                    out += Fence(language, content.toString())
                }
                line.startsWith("|") -> {
                    val start = i
                    while (i < lines.size && lines[i].startsWith("|")) i++
                    out += parseTable(lines.subList(start, i))
                }
                line.startsWith(">") -> {
                    val start = i
                    while (i < lines.size && lines[i].startsWith(">")) i++
                    val inner = parse(lines.subList(start, i).map { it.removePrefix(">").removePrefix(" ") })
                    val first = inner.firstOrNull()
                    val title = (first as? Paragraph)?.let { fullyBold.matchEntire(it.text.trim())?.groupValues?.get(1) }
                    out += if (title != null) Quote(title, inner.drop(1)) else Quote(null, inner)
                }
                ordered.matches(line) -> i = parseList(lines, i, true, out)
                bullet.matches(line) -> i = parseList(lines, i, false, out)
                else -> {
                    val start = i
                    i++
                    while (i < lines.size && lines[i].isNotBlank() && !startsBlock(lines[i])) i++
                    out += Paragraph(lines.subList(start, i).joinToString("\n") { it.trim() })
                }
            }
        }
        return out
    }

    private fun isFence(line: String) = line.trimStart().startsWith("```")

    private fun startsBlock(line: String) =
        isFence(line) || line.startsWith("|") || line.startsWith(">") || ordered.matches(line) || bullet.matches(line)

    private fun leadingSpaces(line: String): Int = line.length - line.trimStart(' ').length

    /** Parses a list starting at [start]; appends it to [out] and returns the index after it. */
    private fun parseList(lines: List<String>, start: Int, isOrdered: Boolean, out: MutableList<Block>): Int {
        val marker = if (isOrdered) ordered else bullet
        val indent = if (isOrdered) ORDERED_INDENT else BULLET_INDENT
        val items = ArrayList<ListItem>()
        var startNumber = 1
        var i = start
        while (i < lines.size) {
            val m = marker.matchEntire(lines[i]) ?: break
            if (items.isEmpty() && isOrdered) startNumber = m.groupValues[1].toInt()
            val itemLines = arrayListOf(m.groupValues[if (isOrdered) 2 else 1])
            i++
            while (i < lines.size) {
                val l = lines[i]
                if (l.isBlank()) {
                    var j = i
                    while (j < lines.size && lines[j].isBlank()) j++
                    if (j < lines.size && leadingSpaces(lines[j]) >= indent) {
                        repeat(j - i) { itemLines += "" }
                        i = j
                        continue
                    }
                    break
                }
                val lead = leadingSpaces(l)
                when {
                    lead >= indent -> itemLines += l.substring(indent)
                    lead > 0 -> itemLines += l.trimStart()
                    startsBlock(l) -> break
                    else -> itemLines += l // lazy continuation of the item's paragraph
                }
                i++
            }
            var checkbox = false
            if (!isOrdered && itemLines[0].startsWith("☐")) {
                checkbox = true
                itemLines[0] = itemLines[0].removePrefix("☐").trimStart()
            }
            items += ListItem(checkbox, parse(itemLines))
            var j = i
            while (j < lines.size && lines[j].isBlank()) j++
            if (j < lines.size && marker.matches(lines[j])) i = j else break
        }
        out += ListBlock(isOrdered, startNumber, items)
        return i
    }

    private fun parseTable(rows: List<String>): Table {
        val cells = rows.map { row ->
            row.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }
        }
        val separator = cells.indexOfFirst { r -> r.isNotEmpty() && r.all { separatorCell.matches(it) } }
        val header: List<String>?
        val body: List<List<String>>
        if (separator == 1) {
            header = cells[0].takeIf { h -> h.any { it.isNotEmpty() } }
            body = cells.drop(2)
        } else {
            header = null
            body = cells.filterIndexed { index, _ -> index != separator }
        }
        val width = maxOf(header?.size ?: 0, body.maxOfOrNull { it.size } ?: 0)
        fun pad(r: List<String>) = if (r.size >= width) r else r + List(width - r.size) { "" }
        return Table(header?.let(::pad), body.map(::pad))
    }
}

/** Removes the study-aid stress marks (combining acute accent U+0301). */
object StressMarks {
    fun strip(text: String): String = text.replace("́", "")
}
