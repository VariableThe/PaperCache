package com.papercache.mobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SideMenuTest {
    @Test fun gripsUsePhysicalInwardMotionAndAcceptAnInitiallyDiagonalPull() {
        val slop = 8f
        val openAt = 22f
        for (edge in MenuEdge.entries) {
            val direction = if (edge == MenuEdge.LEFT) 1f else -1f
            assertEquals(30f, edge.inward(direction * 30f))
            assertEquals(SidePull.AWAIT, classifySidePull(edge.inward(direction * 2f), 5f, slop, openAt))
            assertEquals(SidePull.AWAIT, classifySidePull(edge.inward(direction * 10f), 12f, slop, openAt))
            assertEquals(SidePull.AWAIT, classifySidePull(edge.inward(direction * 20f), 14f, slop, openAt))
            assertEquals(SidePull.OPEN, classifySidePull(edge.inward(direction * 28f), 16f, slop, openAt))
            assertEquals(SidePull.REJECT, classifySidePull(edge.inward(-direction * 9f), 1f, slop, openAt))
        }
    }

    @Test fun scrollingOrADeepDiagonalDoesNotArmTheMenu() {
        assertEquals(SidePull.AWAIT, classifySidePull(1f, 7f, 8f, 22f))
        assertEquals(SidePull.REJECT, classifySidePull(5f, 19f, 8f, 22f))
        assertEquals(SidePull.REJECT, classifySidePull(29f, 61f, 8f, 22f))
        assertEquals(SidePull.OPEN, classifySidePull(22f, -15f, 8f, 22f))
    }

    @Test fun openingNearABarCannotLeaveTheEndOptionsUnreachable() {
        assertTrue(canScrubFrom(y = 320f, top = 16f, bottom = 360f, above = 2, below = 2, step = 20f))
        assertFalse(canScrubFrom(y = 321f, top = 16f, bottom = 360f, above = 2, below = 2, step = 20f))
        assertFalse(canScrubFrom(y = 55f, top = 16f, bottom = 360f, above = 2, below = 2, step = 20f))
    }

    @Test fun selectionUsesRelativeTravelAndClampsAtBothEnds() {
        fun position(deltaY: Float) = scrubbedIndex(deltaY, 40f, 20f, 2, 2, 4)
        assertEquals(2, position(0f))
        assertEquals(1, position(-36f))
        assertEquals(3, position(18f))
        assertEquals(0, position(-160f))
        assertEquals(4, position(175f))
    }

    @Test fun aThumbPausingAtABoundaryDoesNotChangeTheHighlightedOptionRepeatedly() {
        fun position(deltaY: Float, previous: Int) = scrubbedIndex(deltaY, 40f, 40f, 2, previous, 4)
        assertEquals(2, position(24f, 2))
        assertEquals(3, position(28f, 2))
        assertEquals(3, position(24f, 3))
        assertEquals(3, position(16f, 3))
        assertEquals(2, position(12f, 3))
        assertEquals(2, position(16f, 2))
        assertEquals(1, position(-28f, 2))
        assertEquals(1, position(-16f, 1))
        assertEquals(2, position(-12f, 1))
    }
}
