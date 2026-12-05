package com.vislupus.bulgariana1.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.vislupus.bulgariana1.data.export.ProgressSnapshot
import com.vislupus.bulgariana1.domain.lesson.FieldKeys

data class LessonProgress(val filledFields: Int, val dayTicks: Int) {
    val isComplete: Boolean get() = dayTicks >= FieldKeys.dayKeys.size
}

data class ProgressSummary(val byLesson: Map<Int, LessonProgress>, val lastOpenedLesson: Int?) {
    fun of(lesson: Int): LessonProgress = byLesson[lesson] ?: LessonProgress(0, 0)
    val completedCount: Int get() = byLesson.values.count { it.isComplete }
}

/**
 * All reads and writes of the learner's progress. Blocking calls: run them on a background
 * thread (writes on AppContainer.dbExecutor). Every query uses bound arguments.
 */
class ProgressStore(private val helper: ProgressDatabase) {
    private val db: SQLiteDatabase get() = helper.writableDatabase

    fun answers(lesson: Int): Map<String, String> {
        val result = HashMap<String, String>()
        db.rawQuery("SELECT field, value FROM answer WHERE lesson = ?", arrayOf(lesson.toString())).use { c ->
            while (c.moveToNext()) result[c.getString(0)] = c.getString(1)
        }
        return result
    }

    /** Saves one answer; an empty value deletes it. */
    fun saveAnswer(lesson: Int, field: String, value: String, now: Long) {
        if (value.isEmpty()) {
            db.delete(TABLE_ANSWER, "lesson = ? AND field = ?", arrayOf(lesson.toString(), field))
        } else {
            val values = ContentValues(4).apply {
                put("lesson", lesson)
                put("field", field)
                put("value", value)
                put("updated_at", now)
            }
            db.insertWithOnConflict(TABLE_ANSWER, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun clearLesson(lesson: Int): Int = db.delete(TABLE_ANSWER, "lesson = ?", arrayOf(lesson.toString()))

    fun answerCount(): Int = db.rawQuery("SELECT COUNT(*) FROM answer", null).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }

    fun summary(): ProgressSummary {
        val byLesson = HashMap<Int, LessonProgress>()
        db.rawQuery(
            """
            SELECT lesson,
                   SUM(CASE WHEN field LIKE 'day-%' THEN 0 ELSE 1 END),
                   SUM(CASE WHEN field LIKE 'day-%' AND value = '1' THEN 1 ELSE 0 END)
            FROM answer GROUP BY lesson
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) byLesson[c.getInt(0)] = LessonProgress(c.getInt(1), c.getInt(2))
        }
        val last = db.rawQuery(
            "SELECT lesson FROM lesson_state WHERE last_opened_at IS NOT NULL ORDER BY last_opened_at DESC LIMIT 1",
            null,
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else null }
        return ProgressSummary(byLesson, last)
    }

    fun scrollRatio(lesson: Int): Float =
        db.rawQuery("SELECT scroll_ratio FROM lesson_state WHERE lesson = ?", arrayOf(lesson.toString())).use { c ->
            if (c.moveToFirst()) c.getFloat(0) else 0f
        }

    fun markOpened(lesson: Int, now: Long) = upsertState(lesson, ContentValues(1).apply { put("last_opened_at", now) })

    fun saveScroll(lesson: Int, ratio: Float) =
        upsertState(lesson, ContentValues(1).apply { put("scroll_ratio", ratio.coerceIn(0f, 1f)) })

    /** UPDATE-then-INSERT, because SQLite on Android 8-10 has no UPSERT syntax. */
    private fun upsertState(lesson: Int, values: ContentValues) {
        val database = db
        database.beginTransaction()
        try {
            val updated = database.update(TABLE_STATE, values, "lesson = ?", arrayOf(lesson.toString()))
            if (updated == 0) {
                values.put("lesson", lesson)
                database.insertOrThrow(TABLE_STATE, null, values)
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    fun snapshot(): ProgressSnapshot {
        val lessons = LinkedHashMap<Int, LinkedHashMap<String, String>>()
        db.rawQuery("SELECT lesson, field, value FROM answer ORDER BY lesson, field", null).use { c ->
            while (c.moveToNext()) lessons.getOrPut(c.getInt(0)) { LinkedHashMap() }[c.getString(1)] = c.getString(2)
        }
        return ProgressSnapshot(lessons)
    }

    /** Replaces all answers in one transaction; on any error the previous answers stay untouched. */
    fun replaceAll(snapshot: ProgressSnapshot, now: Long) {
        val database = db
        database.beginTransaction()
        try {
            database.delete(TABLE_ANSWER, null, null)
            database.compileStatement(
                "INSERT INTO answer (lesson, field, value, updated_at) VALUES (?, ?, ?, ?)",
            ).use { insert ->
                for ((lesson, answers) in snapshot.lessons) {
                    for ((field, value) in answers) {
                        insert.clearBindings()
                        insert.bindLong(1, lesson.toLong())
                        insert.bindString(2, field)
                        insert.bindString(3, value)
                        insert.bindLong(4, now)
                        insert.executeInsert()
                    }
                }
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    fun resetAll() {
        val database = db
        database.beginTransaction()
        try {
            database.delete(TABLE_ANSWER, null, null)
            database.delete(TABLE_STATE, null, null)
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    private companion object {
        const val TABLE_ANSWER = "answer"
        const val TABLE_STATE = "lesson_state"
    }
}
