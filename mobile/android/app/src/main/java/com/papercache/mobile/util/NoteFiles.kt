package com.papercache.mobile.util

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.Locale

/** Portable Markdown filenames. Local notes never resolve these strings as filesystem paths. */
internal object NoteFiles {
    const val MAX_IMPORT_BYTES = 512 * 1024
    private val reserved = Regex("(?i)^(con|prn|aux|nul|com[1-9¹²³]|lpt[1-9¹²³])(?:\\.|$)")
    private val invalid = Regex("[\\\\:\"*?<>|\\x00-\\x1f\\x7f]")

    fun toMarkdownPath(value: String): String? {
        val trimmed = Normalizer.normalize(value.trim(), Normalizer.Form.NFC)
        if (trimmed.isEmpty() || trimmed.endsWith("/")) return null
        val path = if (trimmed.endsWith(".md", ignoreCase = true)) {
            trimmed.dropLast(3) + ".md"
        } else {
            "$trimmed.md"
        }
        val parts = path.split('/')
        if (path.length > 512 || parts.size > 16 || parts.first().equals("commands", true)) return null
        if (parts.any {
            it.isBlank() || it.startsWith('.') || it.endsWith('.') || it != it.trim() ||
                it.toByteArray(Charsets.UTF_8).size > 255 || invalid.containsMatchIn(it) ||
                reserved.containsMatchIn(it)
        }) return null
        return path
    }

    fun collisionKey(path: String): String =
        Normalizer.normalize(path.uppercase(Locale.ROOT).lowercase(Locale.ROOT), Normalizer.Form.NFC)

    fun importedPath(displayName: String?): String =
        toMarkdownPath(displayName?.takeUnless { '/' in it || '\\' in it } ?: "Imported note")
            ?: "Imported note.md"

    fun readMarkdown(input: InputStream): String {
        val bytes = ByteArray(MAX_IMPORT_BYTES + 1)
        var length = 0
        while (length < bytes.size) {
            val count = input.read(bytes, length, bytes.size - length)
            if (count < 0) break
            require(count != 0) { "Document stream did not advance" }
            length += count
        }
        require(length <= MAX_IMPORT_BYTES) { "Markdown import exceeds 512 KiB" }
        val text = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, 0, length)).toString()
        require('\u0000' !in text) { "This is not a UTF-8 text file" }
        return text
    }
}
