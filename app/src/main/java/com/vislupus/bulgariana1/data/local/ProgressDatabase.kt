package com.vislupus.bulgariana1.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * SQLite database in app-private storage (databases/progress.db).
 *
 * Schema v1
 *  - answer(lesson, field, value, updated_at): one row per filled field; empty answers are deleted.
 *  - lesson_state(lesson, scroll_ratio, last_opened_at): reading position and last visit.
 *
 * Future versions add a forward step in [onUpgrade]; user data is never dropped and
 * downgrades are refused by the framework.
 */
class ProgressDatabase(context: Context) : SQLiteOpenHelper(context, NAME, null, VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE answer (
                lesson INTEGER NOT NULL CHECK (lesson BETWEEN 1 AND 999),
                field TEXT NOT NULL CHECK (length(field) BETWEEN 1 AND 64),
                value TEXT NOT NULL,
                updated_at INTEGER NOT NULL,
                PRIMARY KEY (lesson, field)
            ) WITHOUT ROWID
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE lesson_state (
                lesson INTEGER PRIMARY KEY CHECK (lesson BETWEEN 1 AND 999),
                scroll_ratio REAL NOT NULL DEFAULT 0 CHECK (scroll_ratio BETWEEN 0 AND 1),
                last_opened_at INTEGER
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX lesson_state_last_opened ON lesson_state (last_opened_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // One forward step per version, e.g. `if (oldVersion < 2) migrateTo2(db)`.
        // Version 1 is the first shipped schema, so there is nothing to migrate yet.
        if (newVersion > VERSION) throw IllegalStateException("Unknown database version $newVersion")
    }

    companion object {
        const val NAME = "progress.db"
        const val VERSION = 1
    }
}
