package com.vislupus.bulgariana1.data.export

import com.vislupus.bulgariana1.domain.lesson.FieldKeys

/** All saved answers, grouped by lesson number. Used for export, import and full replacement. */
data class ProgressSnapshot(val lessons: Map<Int, Map<String, String>>) {
    val answerCount: Int get() = lessons.values.sumOf { it.size }
    val lessonCount: Int get() = lessons.count { it.value.isNotEmpty() }
}

/** Why an import file was rejected. Each reason has its own user-facing message. */
enum class ImportProblem { UNREADABLE, TOO_LARGE, NOT_PROGRESS_FILE, NEWER_VERSION, INVALID_CONTENT }

class ProgressImportException(val problem: ImportProblem, detail: String) : Exception(detail)

/** Validation rules for imported progress. Pure Kotlin so it is covered by JVM unit tests. */
object ProgressValidator {

    /**
     * Normalizes and validates a decoded snapshot. Empty values are dropped (they mean "not answered").
     * Throws [ProgressImportException] with [ImportProblem.INVALID_CONTENT] for anything unexpected,
     * so nothing is changed in the database.
     */
    fun validate(snapshot: ProgressSnapshot, lessonCount: Int, maxValueLength: Int, maxAnswers: Int): ProgressSnapshot {
        val result = LinkedHashMap<Int, Map<String, String>>()
        var total = 0
        for ((lesson, answers) in snapshot.lessons) {
            if (lesson !in 1..lessonCount) invalid("lesson $lesson is outside 1..$lessonCount")
            val clean = LinkedHashMap<String, String>()
            for ((key, value) in answers) {
                if (!FieldKeys.isValid(key)) invalid("lesson $lesson: unexpected field id")
                if (value.isEmpty()) continue
                if (value.length > maxValueLength) invalid("lesson $lesson: answer longer than $maxValueLength characters")
                if (FieldKeys.isTick(key) && value != "1") invalid("lesson $lesson: tick box value must be \"1\"")
                if (value.any { it < ' ' && it != '\t' }) invalid("lesson $lesson: control characters in an answer")
                clean[key] = value
            }
            total += clean.size
            if (total > maxAnswers) invalid("more than $maxAnswers answers")
            if (clean.isNotEmpty()) result[lesson] = clean
        }
        return ProgressSnapshot(result)
    }

    private fun invalid(detail: String): Nothing = throw ProgressImportException(ImportProblem.INVALID_CONTENT, detail)
}
