package com.vislupus.bulgariana1.domain.lesson

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LessonParserTest {

    private val sample = """
        ---
        lesson: "012"
        pdf_page: 12
        week: 2
        day: 12
        weekday: петък (Friday)
        unit: ЗАПОЗНАНСТВО · Meeting people
        title: "Откъде си?"
        subtitle: Where are you from?
        type: lesson
        ---

        # 012 · Откъде си?

        > The first thing **every** Bulgarian will ask you.

        <!-- PAGE 12 · LEFT COLUMN -->

        ## ВЪПРОС И ОТГОВОР · Question and answer

        ```схема
        Откъде́ си? // Where are you from? → !От Аме́рика съм.
        ```

        | Country | Man |
        |---|---|
        | Бълга́рия | бъ́лгарин |

        > **English vs. Bulgarian**
        >
        > No capital letters.

        ## СЪВЕТ · Tip

        Ask today.

        <!-- PAGE 12 · RIGHT COLUMN -->

        ## НАЙ-ВАЖНОТО · Key points

        - **Откъде си?**
        - ☐ I can say it.

        ## УПРАЖНЕНИЯ · Exercises

        1. **Read aloud.**
           - — Здравей!
           - — Откъде си?
        2. **Write the nationality.**

           | ФОРМУЛЯР | |
           |---|---|
           | Име | |

        3. **Fill in.** Аз ____ от Америка.

        ## НАПИШИ НА ХАРТИЯ · Write on paper

        - Write five sentences.
    """.trimIndent()

    @Test
    fun parsesFrontMatterAndKeyBox() {
        val lesson = LessonParser.parse(sample)
        val m = lesson.meta
        assertEquals(12, m.number)
        assertEquals(12, m.pdfPage)
        assertEquals(2, m.week)
        assertEquals("ЗАПОЗНАНСТВО", m.unitBulgarian)
        assertEquals("Meeting people", m.unitEnglish)
        assertEquals("Откъде си?", m.title)
        assertEquals(false, m.isReview)
        assertEquals("The first thing **every** Bulgarian will ask you.", lesson.keyText)
    }

    @Test
    fun splitsSectionsByColumnAndKind() {
        val sections = LessonParser.parse(sample).sections
        assertEquals(listOf("ВЪПРОС И ОТГОВОР", "СЪВЕТ", "НАЙ-ВАЖНОТО", "УПРАЖНЕНИЯ", "НАПИШИ НА ХАРТИЯ"), sections.map { it.title })
        assertEquals(listOf(Column.LEFT, Column.LEFT, Column.RIGHT, Column.RIGHT, Column.RIGHT), sections.map { it.column })
        assertEquals(
            listOf(SectionKind.PLAIN, SectionKind.TIP, SectionKind.KEY_POINTS, SectionKind.EXERCISES, SectionKind.WRITE_ON_PAPER),
            sections.map { it.kind },
        )
        assertEquals("Question and answer", sections[0].gloss)
    }

    @Test
    fun phoneOrderPutsTheoryFirstAndTipLast() {
        val ordered = LessonParser.phoneOrder(LessonParser.parse(sample).sections).map { it.title }
        assertEquals(listOf("ВЪПРОС И ОТГОВОР", "НАЙ-ВАЖНОТО", "УПРАЖНЕНИЯ", "НАПИШИ НА ХАРТИЯ", "СЪВЕТ"), ordered)
    }

    @Test
    fun parsesBlocks() {
        val first = LessonParser.parse(sample).sections[0].blocks
        assertEquals(3, first.size)
        val fence = first[0] as Fence
        assertEquals("схема", fence.language)
        val table = first[1] as Table
        assertEquals(listOf("Country", "Man"), table.header)
        assertEquals(listOf(listOf("Бълга́рия", "бъ́лгарин")), table.rows)
        val quote = first[2] as Quote
        assertEquals("English vs. Bulgarian", quote.title)
        assertEquals(listOf(Paragraph("No capital letters.")), quote.blocks)
    }

    @Test
    fun parsesCheckboxItemsAndNestedExerciseContent() {
        val sections = LessonParser.parse(sample).sections
        val key = sections[2].blocks.single() as ListBlock
        assertEquals(listOf(false, true), key.items.map { it.checkbox })
        assertEquals(Paragraph("I can say it."), key.items[1].blocks.single())

        val exercises = sections[3].blocks.single() as ListBlock
        assertTrue(exercises.ordered)
        assertEquals(3, exercises.items.size)
        val first = exercises.items[0].blocks
        assertEquals(Paragraph("**Read aloud.**"), first[0])
        assertEquals(2, (first[1] as ListBlock).items.size)
        val second = exercises.items[1].blocks
        val form = second[1] as Table
        assertEquals(listOf("ФОРМУЛЯР", ""), form.header)
        assertEquals(listOf(listOf("Име", "")), form.rows)
    }

    @Test
    fun gridTableHasNoHeader() {
        val blocks = BlockParser.parse(listOf("| | | |", "|---|---|---|", "| А а | Б б | В в |"))
        val table = blocks.single() as Table
        assertNull(table.header)
        assertEquals(3, table.columnCount)
    }

    @Test
    fun continuationLinesStayInTheSameItem() {
        val blocks = BlockParser.parse(listOf("1. **Read.**", "   ма · та", "2. **Write.**"))
        val list = blocks.single() as ListBlock
        assertEquals(Paragraph("**Read.**\nма · та"), list.items[0].blocks.single())
    }

    @Test
    fun sectionKeysAreStableAndUnique() {
        val a = LessonParser.sectionKey("УПРАЖНЕНИЯ", 1)
        assertEquals(a, LessonParser.sectionKey("УПРАЖНЕНИЯ", 1))
        assertTrue(a != LessonParser.sectionKey("УПРАЖНЕНИЯ", 2))
        assertTrue(Regex("^[0-9a-f]{8}$").matches(a))
    }

    @Test
    fun rejectsMissingColumnMarker() {
        val broken = sample.replace("<!-- PAGE 12 · RIGHT COLUMN -->", "")
        try {
            LessonParser.parse(broken)
            fail("expected LessonFormatException")
        } catch (e: LessonFormatException) {
            assertTrue(e.message!!.contains("column markers"))
        }
    }

    @Test
    fun rejectsWrongPageInMarker() {
        try {
            LessonParser.parse(sample.replace("PAGE 12 · LEFT", "PAGE 13 · LEFT"))
            fail("expected LessonFormatException")
        } catch (e: LessonFormatException) {
            assertTrue(e.message!!.contains("pdf_page"))
        }
    }

    @Test
    fun stripsStressMarks() {
        assertEquals("вода", StressMarks.strip("вода́"))
    }
}
