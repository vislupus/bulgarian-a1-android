package com.vislupus.bulgariana1.domain.lesson

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerKeyParserTest {

    private val strings = RenderStrings("Answer %1\$d", "Tick %1\$d")

    @Test
    fun parsesAnswersAlternativesFreeAnswersAndSolutions() {
        val key = AnswerKeyParser.parse(
            "\uFEFF" + """
            # comment
            ## УПРАЖНЕНИЯ · Exercises
            1. в | е / Е
            2. [case] б | г
            3. * | * Казвам се Том.
            4. = ма́ма · вода́
            - В | Н
            8. [set] [case] парк музей
            = whole section
            """.trimIndent(),
        )
        val s = key.sections.single()
        assertEquals("УПРАЖНЕНИЯ · Exercises", s.title)
        assertEquals(listOf(1, 1, 2, 2, 3, 3, 0, 0, 8), s.answers.map { it.exercise })
        assertTrue(s.answers[8].answer.anyOrder && s.answers[8].answer.caseSensitive)
        assertFalse(s.answers[0].answer.anyOrder)
        assertFalse(s.answers[0].answer.emptyIsCorrect)
        assertTrue(FieldAnswer(listOf("—", "x")).emptyIsCorrect)
        assertEquals(listOf("е", "Е"), s.answers[1].answer.accepted)
        assertTrue(s.answers[2].answer.caseSensitive)
        assertFalse(s.answers[0].answer.caseSensitive)
        assertTrue(s.answers[4].answer.free)
        assertNull(s.answers[4].answer.example)
        assertEquals("Казвам се Том.", s.answers[5].answer.example)
        assertEquals("ма́ма · вода́", s.solutions[4])
        assertEquals("whole section", s.solutions[0])
    }

    @Test
    fun rejectsBrokenLines() {
        val bad = listOf(
            "1. a",                              // before any section
            "## X\n1.",                          // no answers
            "## X\n1. a ||",                     // empty answer
            "## X\n1. a / ",                     // empty alternative
            "## X\n1. a\n1. b",                  // two answer lines for one exercise
            "## X\n1. = a\n1. = b",              // two solutions
            "## X\nhello",                       // unknown line
            "## X\n1. *nope",                    // malformed free answer
            "## X\n1. [sorted] a",               // unknown flag
            "## X\n1. [set]",                    // flag without answers
            "## X",                              // empty section
        )
        for (text in bad) {
            try {
                AnswerKeyParser.parse(text)
                throw AssertionError("accepted: $text")
            } catch (e: AnswerKeyFormatException) {
                assertTrue(e.message!!.startsWith("line "))
            }
        }
    }

    private val lesson = """
        ---
        lesson: "005"
        pdf_page: 5
        week: 1
        day: 5
        weekday: петък (Friday)
        unit: АЗБУКАТА · The Alphabet
        title: "Тест"
        subtitle: Test
        type: lesson
        ---

        # 005 · Тест

        <!-- PAGE 5 · LEFT COLUMN -->

        ## ТЕОРИЯ · Theory

        Text.

        <!-- PAGE 5 · RIGHT COLUMN -->

        ## УПРАЖНЕНИЯ · Exercises

        1. **Fill in.**
           - А _ В
           - Г _ Е
        2. **Read.**
           мама
        3. **Write.**
           Аз съм ______.
    """.trimIndent()

    @Test
    fun bindsAnswersToBlanksAndAddsControls() {
        val key = AnswerKeyParser.parse("## УПРАЖНЕНИЯ\n1. Б | Д\n2. = ма́ма\n3. * Аз съм Том.")
        val r = LessonRenderer.render(LessonParser.parse(lesson), strings, key)
        assertEquals(emptyList<String>(), r.answerProblems)
        assertEquals(3, r.answers.size)
        assertEquals(listOf("Б"), r.answers.values.first().accepted)
        assertTrue(r.bodyHtml.contains("class=\"ck-check\""))
        assertTrue(r.bodyHtml.contains("<div class=\"sol\" hidden><b>Answer:</b> ма́ма</div></li>"))
    }

    @Test
    fun reportsMismatchesInsteadOfFailing() {
        val tooFew = AnswerKeyParser.parse("## УПРАЖНЕНИЯ\n1. Б\n3. *")
        val r1 = LessonRenderer.render(LessonParser.parse(lesson), strings, tooFew)
        assertTrue(r1.answerProblems.single().contains("exercise 1 has 2 blanks but 1 answers"))
        assertTrue(r1.answers.isEmpty())
        assertFalse(r1.bodyHtml.contains("ck-check"))

        val unknown = AnswerKeyParser.parse("## УПРАЖНЕНИЯ\n1. Б | Д\n3. *\n7. = x\n## НЯМА\n1. a")
        val r2 = LessonRenderer.render(LessonParser.parse(lesson), strings, unknown)
        assertTrue(r2.answerProblems.any { it.contains("exercise 7, which does not exist") })
        assertTrue(r2.answerProblems.any { it.contains("no exercise section \"НЯМА\"") })

        val noKey = LessonRenderer.render(LessonParser.parse(lesson), strings)
        assertTrue(noKey.answerProblems.isEmpty() && noKey.answers.isEmpty())
    }

    @Test
    fun onlyFreeAnswersShowNoCheckButton() {
        val key = AnswerKeyParser.parse("## УПРАЖНЕНИЯ\n1. * | *\n3. *")
        val r = LessonRenderer.render(LessonParser.parse(lesson), strings, key)
        assertFalse(r.bodyHtml.contains("ck-check"))
        assertTrue(r.bodyHtml.contains("ck-show"))
    }
}
