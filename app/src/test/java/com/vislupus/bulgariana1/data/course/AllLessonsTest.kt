package com.vislupus.bulgariana1.data.course

import com.vislupus.bulgariana1.domain.lesson.AnswerKeyParser
import com.vislupus.bulgariana1.domain.lesson.FieldKeys
import com.vislupus.bulgariana1.domain.lesson.LessonParser
import com.vislupus.bulgariana1.domain.lesson.LessonRenderer
import com.vislupus.bulgariana1.domain.lesson.RenderStrings
import com.vislupus.bulgariana1.domain.lesson.SectionKind
import com.vislupus.bulgariana1.domain.lesson.StressMarks
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks every shipped lesson file (app/src/main/assets/lessons). */
class AllLessonsTest {

    private val dir = File("src/main/assets/lessons")
    private val strings = RenderStrings("Answer %1\$d", "Tick %1\$d")
    private val source = object : LessonSource {
        override fun lessonFiles() = dir.list()!!.toList()
        override fun read(fileName: String) = File(dir, fileName).readText()
    }

    @Test
    fun courseIndexHas91ConsecutiveLessons() {
        val index = CourseIndexBuilder.build(source, strings)
        assertEquals(91, index.size)
        assertEquals((1..91).toList(), index.lessons.map { it.number })
        assertEquals(13, index.lessons.last().week)
        assertEquals(13, index.lessons.count { it.isReview })
        assertTrue(index.lessons.all { it.exerciseFieldCount > 0 })
    }

    @Test
    fun everyLessonRendersWithoutMarkdownLeftovers() {
        for (file in source.lessonFiles().sorted()) {
            val lesson = LessonParser.parse(source.read(file))
            val html = LessonRenderer.render(lesson, strings).bodyHtml
            for (leftover in listOf("**", "```", "<!--", "☐", "\n|", "## ")) {
                assertFalse("$file contains '$leftover'", html.contains(leftover))
            }
            assertTrue("$file has exercises", lesson.sections.any { it.kind == SectionKind.EXERCISES })
        }
    }

    @Test
    fun fieldKeysAreValidUniqueAndIndependentOfStressMarks() {
        for (file in source.lessonFiles().sorted()) {
            val text = source.read(file)
            val withMarks = LessonRenderer.render(LessonParser.parse(text), strings).fieldKeys
            val without = LessonRenderer.render(LessonParser.parse(StressMarks.strip(text)), strings).fieldKeys
            assertEquals("$file keys must not change with stress marks", withMarks, without)
            assertEquals("$file duplicate keys", withMarks.size, withMarks.toSet().size)
            assertTrue("$file invalid key", withMarks.all(FieldKeys::isValid))
        }
    }

    @Test
    fun sectionTitlesAreKnown() {
        for (file in source.lessonFiles().sorted()) {
            val sections = LessonParser.parse(source.read(file)).sections
            assertTrue("$file: section without title", sections.all { it.title.isNotEmpty() })
            assertEquals("$file: duplicate section keys", sections.size, sections.map { it.key }.toSet().size)
        }
    }

    private val answerDir = File("src/main/assets/answers")

    @Test
    fun everyLessonHasAnAnswerKeyThatFitsItsBlanks() {
        val problems = ArrayList<String>()
        var graded = 0
        for (file in source.lessonFiles().sorted()) {
            val number = file.take(3)
            val keyFile = File(answerDir, "$number.txt")
            if (!keyFile.isFile) { problems += "$number: missing answers/$number.txt"; continue }
            val text = source.read(file)
            val key = try { AnswerKeyParser.parse(keyFile.readText()) } catch (e: IllegalArgumentException) {
                problems += "$number: ${e.message}"; continue
            }
            val rendered = LessonRenderer.render(LessonParser.parse(text), strings, key)
            problems += rendered.answerProblems.map { "$number: $it" }
            // Every text field of every exercise section has an expected answer (or is marked free).
            val exerciseKeys = LessonParser.parse(text).sections.filter { it.kind == SectionKind.EXERCISES }.map { it.key }.toSet()
            val missing = rendered.fieldKeys.filter { k -> k.contains("-b") && k.substringBefore('-') in exerciseKeys && k !in rendered.answers }
            if (missing.isNotEmpty() && rendered.answerProblems.isEmpty()) problems += "$number: ${missing.size} exercise fields without answer"
            graded += rendered.answers.values.count { !it.free }
            // The same key also fits the lesson without stress marks (setting "stress marks off").
            val plain = LessonRenderer.render(LessonParser.parse(StressMarks.strip(text)), strings, AnswerKeyParser.parse(StressMarks.strip(keyFile.readText())))
            if (plain.answers.keys != rendered.answers.keys) problems += "$number: answers differ without stress marks"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
        assertTrue("almost every blank has a checkable answer ($graded)", graded > 1500)
    }

    @Test
    fun noStrayAnswerKeys() {
        val lessons = source.lessonFiles().map { it.take(3) }.toSet()
        val extra = answerDir.list()!!.filter { it.removeSuffix(".txt") !in lessons }
        assertTrue("answer keys without lesson: $extra", extra.isEmpty())
    }
}
