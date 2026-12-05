package com.vislupus.bulgariana1.data.export

import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Reads and writes progress files chosen by the user through the system file picker (SAF). */
class ProgressFiles(private val resolver: ContentResolver) {

    fun write(uri: Uri, text: String) {
        val stream = resolver.openOutputStream(uri, "w") ?: throw IOException("no output stream")
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    /** Reads at most [maxBytes] bytes as strict UTF-8; larger or undecodable files are rejected. */
    fun read(uri: Uri, maxBytes: Int): String {
        val bytes = try {
            val stream = resolver.openInputStream(uri) ?: throw IOException("no input stream")
            stream.use { input ->
                val out = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    if (out.size() + n > maxBytes) throw ProgressImportException(ImportProblem.TOO_LARGE, "over $maxBytes bytes")
                    out.write(chunk, 0, n)
                }
                out.toByteArray()
            }
        } catch (e: IOException) {
            throw ProgressImportException(ImportProblem.UNREADABLE, e.javaClass.simpleName)
        } catch (e: SecurityException) {
            throw ProgressImportException(ImportProblem.UNREADABLE, "no permission")
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            throw ProgressImportException(ImportProblem.NOT_PROGRESS_FILE, "not UTF-8 text")
        }
    }
}
