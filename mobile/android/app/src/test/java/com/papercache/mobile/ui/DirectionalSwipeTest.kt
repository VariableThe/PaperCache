package com.papercache.mobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectionalSwipeTest {
    @Test
    fun verticalAndDiagonalIntentNeverCountsAsAHorizontalSwipe() {
        assertFalse(isHorizontal(0f, 0f))
        assertFalse(isHorizontal(45f, 100f))
        assertFalse(isHorizontal(-65f, -55f))
        assertFalse(isHorizontal(60f, 40f))
        assertTrue(isHorizontal(-61f, 40f))
        assertTrue(isHorizontal(61f, -40f))
    }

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
