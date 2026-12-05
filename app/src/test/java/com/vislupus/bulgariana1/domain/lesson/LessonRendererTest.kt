package com.vislupus.bulgariana1.domain.lesson

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonRendererTest {

    private val strings = RenderStrings(answerLabel = "Answer %1\$d", tickLabel = "Tick %1\$d")

    private fun lesson(left: String, right: String) = LessonParser.parse(
        """
        ~---
        ~lesson: "001"
        ~pdf_page: 1
        ~week: 1
        ~day: 1
        ~unit: АЗБУКАТА · The Alphabet
        ~title: "Шест лесни букви"
        ~subtitle: Six easy letters
        ~type: lesson
        ~---
        ~
        ~> Key <text> & more.
        ~
        ~<!-- PAGE 1 · LEFT COLUMN -->
        ~$left
        ~<!-- PAGE 1 · RIGHT COLUMN -->
        ~$right
        """.trimMargin("~"),
    )

    @Test
    fun blanksBecomeKeyedInputs() {
        val l = lesson("## ТЕКСТ\n\nТекст.", "## УПРАЖНЕНИЯ · Exercises\n\n1. **Fill in.** м_ма · т_м\n2. Аз ____ Том.")
        val r = LessonRenderer.render(l, strings)
        val section = l.sections.single { it.kind == SectionKind.EXERCISES }.key
        assertEquals(
            listOf("$section-b0", "$section-b1", "$section-b2") + FieldKeys.dayKeys,
            r.fieldKeys,
        )
        assertEquals(3, r.exerciseFieldCount)
        assertTrue(r.bodyHtml.contains("data-k=\"$section-b2\""))
        assertTrue(r.bodyHtml.contains("aria-label=\"Answer 3\""))
        assertTrue(r.fieldKeys.all(FieldKeys::isValid))
    }

    @Test
    fun keysDoNotDependOnColumnPlacement() {
        val exercises = "## УПРАЖНЕНИЯ · Exercises\n\n1. Аз ____ Том."
        val a = LessonRenderer.render(lesson("## ТЕКСТ\n\nТекст.", exercises), strings)
        val b = LessonRenderer.render(lesson("## ТЕКСТ\n\nТекст.\n\n$exercises", "## СЪВЕТ\n\nСъвет."), strings)
        assertEquals(a.fieldKeys, b.fieldKeys)
    }

    @Test
    fun escapesHtmlAndRendersInlineMarkup() {
        val r = LessonRenderer.render(lesson("## ТЕКСТ\n\n**Bold** and *italic* <b>x</b>", "## УПРАЖНЕНИЯ\n\n1. a"), strings)
        assertTrue(r.bodyHtml.contains("<b>Bold</b> and <i>italic</i> &lt;b&gt;x&lt;/b&gt;"))
        assertTrue(r.bodyHtml.contains("Key &lt;text&gt; &amp; more."))
        assertFalse(r.bodyHtml.contains("**"))
    }

    @Test
    fun emptyCellsOfExerciseTablesAreFields() {
        val table = "| ФОРМУЛЯР | |\n|---|---|\n| Име | |\n| Адрес | |"
        val inExercise = LessonRenderer.render(lesson("## ТЕКСТ\n\nТекст.", "## УПРАЖНЕНИЯ\n\n1. Form:\n\n$table"), strings)
        assertEquals(2, inExercise.exerciseFieldCount)
        val inTheory = LessonRenderer.render(lesson("## ТЕКСТ\n\n$table", "## УПРАЖНЕНИЯ\n\n1. a"), strings)
        assertEquals(0, inTheory.exerciseFieldCount)
    }

    @Test
    fun checkboxesGetTickKeys() {
        val r = LessonRenderer.render(lesson("## ПРОВЕРИ СЕ\n\n- ☐ One\n- ☐ Two", "## УПРАЖНЕНИЯ\n\n1. a"), strings)
        val keys = r.fieldKeys.filter { it.contains("-c") }
        assertEquals(2, keys.size)
        assertTrue(keys.all(FieldKeys::isTick))
        assertTrue(r.bodyHtml.contains("type=\"checkbox\""))
    }

    @Test
    fun diagramsRender() {
        val left = "## ТЕКСТ\n\n```букви\nА а | \"a\" | **ма́ма**\n```\n\n```часовник\n3:15 | три\n```\n\n" +
            "```предлози\nпод | under\n```\n\n```варианти\nв т\n```\n\n```схема\nа → !б // note\n↓\n```"
        val html = LessonRenderer.render(lesson(left, "## УПРАЖНЕНИЯ\n\n1. a"), strings).bodyHtml
        assertTrue(html.contains("class=\"lcard\""))
        assertTrue(html.contains("class=\"clock\""))
        assertTrue(html.contains("class=\"prep\""))
        assertTrue(html.contains("class=\"glyph\""))
        assertTrue(html.contains("class=\"snode hot\""))
        assertTrue(html.contains("<span class=\"sop\">↓</span>"))
    }

    @Test
    fun pageBuilderEscapesStateAndRejectsBadColors() {
        val r = LessonRenderer.render(lesson("## ТЕКСТ\n\nТекст.", "## УПРАЖНЕНИЯ\n\n1. ____"), strings)
        val key = r.fieldKeys.first()
        val state = PageState("t1", mapOf(key to "</script><b>\"", "unknown" to "x"), 0.5f, 400, 500, 300)
        val page = LessonPage.build(r, "body{}", "void 0;", mapOf("--bg" to "#ffffff"), false, state)
        assertTrue(page.contains("\\u003c/script\\u003e\\u003cb\\u003e\\\""))
        assertFalse(page.contains("\"unknown\""))
        assertTrue(page.contains(":root{color-scheme:light;--bg:#ffffff;}"))
        try {
            LessonPage.build(r, "", "", mapOf("--bg" to "red;}"), false, state)
            throw AssertionError("expected rejection")
        } catch (expected: IllegalArgumentException) {
            // invalid colour values never reach the page
        }
    }
}
