package com.vislupus.bulgariana1.data.export

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Uses the real org.json implementation (testImplementation "org.json:json"). */
class ProgressJsonCodecTest {

    private fun problemOf(text: String): ImportProblem? = try {
        ProgressJsonCodec.decode(text)
        null
    } catch (e: ProgressImportException) {
        e.problem
    }

    @Test
    fun roundTripKeepsEveryAnswer() {
        val snapshot = ProgressSnapshot(
            mapOf(
                1 to mapOf("0a1b2c3d-b0" to "мама \"там\" </script>", "day-read" to "1"),
                12 to mapOf("deadbeef-c3" to "1"),
            ),
        )
        val json = ProgressJsonCodec.encode(snapshot, "com.vislupus.bulgariana1", "1.0.0", 1, Instant.parse("2026-12-01T10:00:00Z"))
        assertTrue(json.contains("\"schemaVersion\": 1"))
        assertEquals(snapshot, ProgressJsonCodec.decode(json))
    }

    @Test
    fun acceptsByteOrderMark() {
        val json = ProgressJsonCodec.encode(ProgressSnapshot(emptyMap()), "id", "1", 1, Instant.EPOCH)
        assertEquals(ProgressSnapshot(emptyMap()), ProgressJsonCodec.decode("\uFEFF" + json))
    }

    @Test
    fun rejectsOtherFiles() {
        assertEquals(ImportProblem.NOT_PROGRESS_FILE, problemOf("hello"))
        assertEquals(ImportProblem.NOT_PROGRESS_FILE, problemOf("{\"format\":\"something-else\",\"schemaVersion\":1,\"lessons\":[]}"))
        assertEquals(ImportProblem.NOT_PROGRESS_FILE, problemOf("{\"format\":\"${ProgressJsonCodec.FORMAT}\",\"lessons\":[]}"))
    }

    @Test
    fun rejectsNewerSchema() {
        assertEquals(ImportProblem.NEWER_VERSION, problemOf("{\"format\":\"${ProgressJsonCodec.FORMAT}\",\"schemaVersion\":2,\"lessons\":[]}"))
    }

    @Test
    fun rejectsWrongTypes() {
        val f = ProgressJsonCodec.FORMAT
        assertEquals(ImportProblem.INVALID_CONTENT, problemOf("{\"format\":\"$f\",\"schemaVersion\":1,\"lessons\":{}}"))
        assertEquals(ImportProblem.INVALID_CONTENT, problemOf("{\"format\":\"$f\",\"schemaVersion\":1,\"lessons\":[{\"lesson\":\"1\",\"answers\":{}}]}"))
        assertEquals(ImportProblem.INVALID_CONTENT, problemOf("{\"format\":\"$f\",\"schemaVersion\":1,\"lessons\":[{\"lesson\":1,\"answers\":{\"day-read\":1}}]}"))
        assertEquals(
            ImportProblem.INVALID_CONTENT,
            problemOf("{\"format\":\"$f\",\"schemaVersion\":1,\"lessons\":[{\"lesson\":1,\"answers\":{}},{\"lesson\":1,\"answers\":{}}]}"),
        )
    }

    @Test
    fun ignoresUnknownTopLevelKeys() {
        val f = ProgressJsonCodec.FORMAT
        val snapshot = ProgressJsonCodec.decode("{\"format\":\"$f\",\"schemaVersion\":1,\"extra\":true,\"lessons\":[]}")
        assertEquals(0, snapshot.answerCount)
        try {
            ProgressValidator.validate(ProgressJsonCodec.decode("{\"format\":\"$f\",\"schemaVersion\":1,\"lessons\":[{\"lesson\":0,\"answers\":{}}]}"), 91, 300, 100)
            fail("lesson 0 must be rejected")
        } catch (expected: ProgressImportException) {
            assertEquals(ImportProblem.INVALID_CONTENT, expected.problem)
        }
    }
}
