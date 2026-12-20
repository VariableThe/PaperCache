package com.papercache.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewTest {
    @Test
    fun onlyTheSelectedTaskFlipsAndLineEndingsSurvive() {
        val body = "# Heading\r\n/check pack\r\n- [x] pay\n/task phone @ 1d\n"
        assertEquals(BlockKind.HEADING, previewLines(body).first().kind)
        assertEquals("# Heading\r\n/checked pack\r\n- [x] pay\n/task phone @ 1d\n",
            toggleTask(body, 1, "/check pack\r"))
        assertEquals("# Heading\r\n/check pack\r\n- [ ] pay\n/task phone @ 1d\n",
            toggleTask(body, 2, "- [x] pay"))
        assertEquals("# Heading\r\n/check pack\r\n- [x] pay\n/task-done phone @ 1d\n",
            toggleTask(body, 3, "/task phone @ 1d"))
        assertEquals(body, toggleTask(body, 1, "/check different"))
    }

    @Test
    fun previewDoesNotTreatFencedExamplesAsTasks() {
        val body = "~~~markdown\n/check example\n~~~\n- [ ] okay"
        assertEquals(listOf(BlockKind.SPACE, BlockKind.CODE, BlockKind.SPACE, BlockKind.TASK),
            previewLines(body).map { it.kind })
        assertEquals(body, toggleTask(body, 1, "/check example"))
    }
}
