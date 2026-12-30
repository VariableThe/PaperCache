package com.papercache.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class NoteFilesTest {
    @Test
    fun markdownPathsArePortable() {
        assertEquals("Project/My note.md", NoteFiles.toMarkdownPath(" Project/My note.MD "))
        assertEquals("é.md", NoteFiles.toMarkdownPath("e\u0301.md"))
        listOf("", "../x", "/x", "C:\\notes\\x", ".private/note", "commands/reply", "x//y",
            "NUL.md", "x:metadata", "folder/", "trailing /note").forEach {
            assertNull(it, NoteFiles.toMarkdownPath(it))
        }
        assertEquals("Imported note.md", NoteFiles.importedPath("../x.md"))
    }

    @Test
    fun importRejectsBinaryInvalidUtf8AndLargeInputWithoutModifyingText() {
        val text = "हिन्दी\r\n## Work\n"
        assertEquals(text, NoteFiles.readMarkdown(text.byteInputStream()))
        assertThrows(Exception::class.java) { NoteFiles.readMarkdown(byteArrayOf(-1).inputStream()) }
        assertThrows(Exception::class.java) { NoteFiles.readMarkdown(byteArrayOf(0).inputStream()) }
        assertThrows(Exception::class.java) {
            NoteFiles.readMarkdown(ByteArray(NoteFiles.MAX_IMPORT_BYTES + 1) { 65 }.inputStream())
        }
    }
}
