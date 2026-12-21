package com.papercache.mobile.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SideMenuTest {
    @Test fun sidesUsePhysicalPositionsAndLeaveOuterSystemAreasUntouched() {
        assertNull(menuEdgeAt(7f, 400f, 22f, 28f, 18f))
        assertNull(menuEdgeAt(386f, 400f, 22f, 28f, 18f))
        assertEquals(MenuEdge.LEFT, menuEdgeAt(28f, 400f, 22f, 28f, 18f))
        assertEquals(MenuEdge.RIGHT, menuEdgeAt(365f, 400f, 22f, 28f, 18f))
        assertNull(menuEdgeAt(60f, 400f, 22f, 28f, 18f))
        assertNull(menuEdgeAt(25f, 70f, 22f, 28f, 18f))
        assertEquals(30f, MenuEdge.LEFT.inward(30f))
        assertEquals(30f, MenuEdge.RIGHT.inward(-30f))
    }

    @Test fun onlyTheVisibleCenterGripUsesTheWiderStartBand() {
        val rail = activeRailWidth(y = 321f, centerY = 320f, halfGripHeight = 42f, narrow = 18f, wide = 36f)
        assertEquals(36f, rail)
        assertEquals(18f, activeRailWidth(y = 370f, centerY = 320f, halfGripHeight = 42f, narrow = 18f, wide = 36f))
        assertEquals(MenuEdge.LEFT, menuEdgeAt(53f, 360f, 26f, 26f, rail))
        assertNull(menuEdgeAt(53f, 360f, 26f, 26f, 18f))
        assertNull(menuEdgeAt(10f, 360f, 26f, 26f, rail))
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
