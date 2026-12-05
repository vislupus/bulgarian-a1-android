package com.vislupus.bulgariana1.domain.lesson

/** Metadata from a lesson's front matter. Lesson number == day == textbook page. */
data class LessonMeta(
    val number: Int,
    val pdfPage: Int,
    val week: Int,
    val day: Int,
    val unitBulgarian: String,
    val unitEnglish: String,
    val title: String,
    val subtitle: String,
    val isReview: Boolean,
)

/** How a section is styled and where it goes in the single-column phone layout. */
enum class SectionKind { PLAIN, KEY_POINTS, EXERCISES, MORE, WRITE_ON_PAPER, TIP, SELF_CHECK }

enum class Column { LEFT, RIGHT }

data class Section(
    val title: String,
    val gloss: String,
    val kind: SectionKind,
    val column: Column,
    /** Position in the source file; used to keep the textbook order among equal kinds. */
    val sourceIndex: Int,
    /** Stable id derived from the section title; prefixes the ids of answer fields. */
    val key: String,
    val blocks: List<Block>,
)

sealed interface Block

/** Inline markdown text; single newlines are kept as line breaks. */
data class Paragraph(val text: String) : Block

/** [header] is null for "grid" tables whose header row is empty in the source. */
data class Table(val header: List<String>?, val rows: List<List<String>>) : Block {
    val columnCount: Int get() = maxOf(header?.size ?: 0, rows.maxOfOrNull { it.size } ?: 0)
}

data class Quote(val title: String?, val blocks: List<Block>) : Block

data class ListBlock(val ordered: Boolean, val start: Int, val items: List<ListItem>) : Block

data class ListItem(val checkbox: Boolean, val blocks: List<Block>)

/** Fenced block; special languages (схема, букви, часовник, предлози, варианти) become diagrams. */
data class Fence(val language: String, val content: String) : Block

data class Lesson(
    val meta: LessonMeta,
    /** Inline markdown of the yellow key box under the title. */
    val keyText: String,
    val sections: List<Section>,
)

class LessonFormatException(message: String) : IllegalArgumentException(message)
