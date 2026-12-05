package com.vislupus.bulgariana1.data.export

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class ProgressValidatorTest {

    private fun validate(lessons: Map<Int, Map<String, String>>) =
        ProgressValidator.validate(ProgressSnapshot(lessons), lessonCount = 91, maxValueLength = 300, maxAnswers = 10)

    private fun expectInvalid(lessons: Map<Int, Map<String, String>>) {
        try {
            validate(lessons)
            fail("expected ProgressImportException")
        } catch (e: ProgressImportException) {
            assertEquals(ImportProblem.INVALID_CONTENT, e.problem)
        }
    }

    @Test
    fun acceptsValidProgressAndDropsEmptyValues() {
        val result = validate(
            mapOf(
                1 to mapOf("0a1b2c3d-b0" to "мама", "0a1b2c3d-b1" to "", "day-read" to "1"),
                2 to mapOf("0a1b2c3d-b0" to ""),
            ),
        )
        assertEquals(mapOf(1 to mapOf("0a1b2c3d-b0" to "мама", "day-read" to "1")), result.lessons)
        assertEquals(2, result.answerCount)
        assertEquals(1, result.lessonCount)
    }

    @Test
    fun rejectsUnknownLesson() = expectInvalid(mapOf(92 to mapOf("day-read" to "1")))

    @Test
    fun rejectsUnknownFieldId() = expectInvalid(mapOf(1 to mapOf("../etc" to "x")))

    @Test
    fun rejectsTooLongAnswer() = expectInvalid(mapOf(1 to mapOf("0a1b2c3d-b0" to "x".repeat(301))))

    @Test
    fun rejectsInvalidTickValue() = expectInvalid(mapOf(1 to mapOf("0a1b2c3d-c0" to "yes")))

    @Test
    fun rejectsControlCharacters() = expectInvalid(mapOf(1 to mapOf("0a1b2c3d-b0" to "a\u0000b")))

    @Test
    fun rejectsTooManyAnswers() =
        expectInvalid(mapOf(1 to (0 until 11).associate { "0a1b2c3d-b$it" to "x" }))
}
