package com.vislupus.bulgariana1.data.course

import com.vislupus.bulgariana1.domain.lesson.LessonFormatException
import com.vislupus.bulgariana1.domain.lesson.LessonParser
import com.vislupus.bulgariana1.domain.lesson.LessonRenderer
import com.vislupus.bulgariana1.domain.lesson.RenderStrings

/** Read access to the lesson Markdown files (app assets in the app, a folder in unit tests). */
interface LessonSource {
    /** File names (not paths) of all lesson files. */
    fun lessonFiles(): List<String>
    fun read(fileName: String): String
}

data class LessonInfo(
    val number: Int,
    val fileName: String,
    val pdfPage: Int,
    val week: Int,
    val unitBulgarian: String,
    val unitEnglish: String,
    val title: String,
    val subtitle: String,
    val isReview: Boolean,
    /** Text blanks and tick boxes in the exercises (without the three daily ticks). */
    val exerciseFieldCount: Int,
)

class CourseIndex(val lessons: List<LessonInfo>) {
    val size: Int get() = lessons.size
    fun lesson(number: Int): LessonInfo? = lessons.getOrNull(number - 1)?.takeIf { it.number == number }
}

object CourseIndexBuilder {
    const val DAYS_PER_WEEK = 7
    private val fileNamePattern = Regex("^(\\d{3})_[a-z0-9-]+\\.md$")

    /** Parses every lesson once; fails loudly if the course files are inconsistent. */
    fun build(source: LessonSource, strings: RenderStrings): CourseIndex {
        val files = source.lessonFiles().filter { fileNamePattern.matches(it) }.sorted()
        if (files.isEmpty()) throw LessonFormatException("no lesson files found")
        val lessons = files.mapIndexed { i, file ->
            val expected = i + 1
            val lesson = LessonParser.parse(source.read(file))
            val meta = lesson.meta
            val prefix = fileNamePattern.matchEntire(file)!!.groupValues[1].toInt()
            if (prefix != expected || meta.number != expected) {
                throw LessonFormatException("$file: expected lesson $expected, found file prefix $prefix / lesson ${meta.number}")
            }
            if (meta.pdfPage != expected || meta.day != expected || meta.week != (expected - 1) / DAYS_PER_WEEK + 1) {
                throw LessonFormatException("$file: page/day/week do not match lesson $expected")
            }
            LessonInfo(
                number = meta.number,
                fileName = file,
                pdfPage = meta.pdfPage,
                week = meta.week,
                unitBulgarian = meta.unitBulgarian,
                unitEnglish = meta.unitEnglish,
                title = meta.title,
                subtitle = meta.subtitle,
                isReview = meta.isReview,
                exerciseFieldCount = LessonRenderer.render(lesson, strings).exerciseFieldCount,
            )
        }
        return CourseIndex(lessons)
    }
}
