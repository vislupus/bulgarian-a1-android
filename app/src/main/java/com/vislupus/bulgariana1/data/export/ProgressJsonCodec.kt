package com.vislupus.bulgariana1.data.export

import java.time.Instant
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Versioned, human-readable export format:
 *
 * {
 *   "format": "vislupus.bulgarian-a1.progress",
 *   "schemaVersion": 1,
 *   "exportedAt": "2026-12-01T10:00:00Z",
 *   "app": { "applicationId": "...", "versionName": "1.0.0", "versionCode": 1 },
 *   "lessons": [ { "lesson": 1, "answers": { "<field id>": "<text>", "day-read": "1" } } ]
 * }
 *
 * Field ids: "<8 hex>-b<n>" text answer, "<8 hex>-c<n>" tick box ("1"), "day-read|day-exercises|day-paper".
 * Unknown top-level keys are ignored; files from a newer schema are refused.
 */
object ProgressJsonCodec {
    const val FORMAT = "vislupus.bulgarian-a1.progress"
    const val SCHEMA_VERSION = 1

    fun encode(snapshot: ProgressSnapshot, applicationId: String, versionName: String, versionCode: Long, exportedAt: Instant): String {
        val lessons = JSONArray()
        for ((lesson, answers) in snapshot.lessons.toSortedMap()) {
            val fields = JSONObject()
            for ((key, value) in answers.toSortedMap()) fields.put(key, value)
            lessons.put(JSONObject().put("lesson", lesson).put("answers", fields))
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("schemaVersion", SCHEMA_VERSION)
            .put("exportedAt", exportedAt.toString())
            .put("app", JSONObject().put("applicationId", applicationId).put("versionName", versionName).put("versionCode", versionCode))
            .put("lessons", lessons)
            .toString(2) + "\n"
    }

    fun decode(text: String): ProgressSnapshot {
        val root = try {
            JSONObject(text.removePrefix("\uFEFF"))
        } catch (e: JSONException) {
            throw ProgressImportException(ImportProblem.NOT_PROGRESS_FILE, "not a JSON object")
        }
        if (root.opt("format") != FORMAT) throw ProgressImportException(ImportProblem.NOT_PROGRESS_FILE, "unknown format")
        val version = root.opt("schemaVersion") as? Int
            ?: throw ProgressImportException(ImportProblem.NOT_PROGRESS_FILE, "missing schemaVersion")
        if (version > SCHEMA_VERSION) throw ProgressImportException(ImportProblem.NEWER_VERSION, "schemaVersion $version")
        if (version < 1) invalid("schemaVersion $version")
        val lessons = root.opt("lessons") as? JSONArray ?: invalid("missing lessons")
        val result = LinkedHashMap<Int, Map<String, String>>()
        for (i in 0 until lessons.length()) {
            val entry = lessons.opt(i) as? JSONObject ?: invalid("lesson entry $i")
            val lesson = entry.opt("lesson") as? Int ?: invalid("lesson number in entry $i")
            val answers = entry.opt("answers") as? JSONObject ?: invalid("answers of lesson $lesson")
            if (result.containsKey(lesson)) invalid("lesson $lesson appears twice")
            val map = LinkedHashMap<String, String>()
            val keys = answers.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                map[key] = answers.opt(key) as? String ?: invalid("answer $key of lesson $lesson is not text")
            }
            result[lesson] = map
        }
        return ProgressSnapshot(result)
    }

    private fun invalid(detail: String): Nothing = throw ProgressImportException(ImportProblem.INVALID_CONTENT, detail)
}
