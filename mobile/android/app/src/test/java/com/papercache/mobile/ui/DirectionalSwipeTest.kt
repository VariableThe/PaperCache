package com.papercache.mobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DirectionalSwipeTest {
    @Test
    fun shortAndReversedDragsDoNotReachTheThreshold() {
        assertNull(paperSwipeDirection(0f, 36f, rtl = false))
        assertNull(paperSwipeDirection(-35f, 36f, rtl = false))
        assertNull(paperSwipeDirection(35f, 36f, rtl = true))
    }

    @Test
    fun horizontalReadingDirectionIsMirrored() {
        assertEquals(PaperSwipeDirection.FORWARD, paperSwipeDirection(-36f, 36f, rtl = false))
        assertEquals(PaperSwipeDirection.BACKWARD, paperSwipeDirection(36f, 36f, rtl = false))
        assertEquals(PaperSwipeDirection.FORWARD, paperSwipeDirection(36f, 36f, rtl = true))
        assertEquals(PaperSwipeDirection.BACKWARD, paperSwipeDirection(-36f, 36f, rtl = true))
    }
}
