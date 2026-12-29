package com.zeal.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SideBarStateTest {
    @Test
    fun defaultIsCollapsedInTheMiddle() {
        val state = SideBarState()
        assertFalse(state.expanded)
        assertEquals(0.5f, state.positionFraction, 0.0001f)
    }

    @Test
    fun collapsedAndExpandedRoundTripThroughPersistenceString() {
        val open = SideBarState(expanded = true, positionFraction = 0.25f)
        val savedOpen = open.encode()
        val restoredOpen = SideBarState.decode(savedOpen)
        assertTrue(restoredOpen.expanded)
        assertEquals(0.25f, restoredOpen.positionFraction, 0.0001f)

        val closed = open.withExpanded(false)
        val restoredClosed = SideBarState.decode(closed.encode())
        assertFalse(restoredClosed.expanded)
        assertEquals(0.25f, restoredClosed.positionFraction, 0.0001f)
    }

    @Test
    fun positionIsClampedAndRoundTrips() {
        val top = SideBarState().withPosition(-3f)
        assertEquals(0f, top.positionFraction, 0.0001f)

        val bottom = SideBarState().withPosition(4f)
        assertEquals(1f, bottom.positionFraction, 0.0001f)

        val moved = SideBarState(expanded = true).withPosition(0.8123f)
        val restored = SideBarState.decode(moved.encode())
        assertTrue(restored.expanded)
        assertEquals(0.8123f, restored.positionFraction, 0.001f)
    }

    @Test
    fun invalidStoredValueFallsBackToDefault() {
        assertEquals(SideBarState(), SideBarState.decode(null))
        assertEquals(SideBarState(), SideBarState.decode(""))
        assertEquals(SideBarState(), SideBarState.decode("garbage"))
        assertEquals(SideBarState(), SideBarState.decode("1:not-a-number"))
        assertEquals(SideBarState(), SideBarState.decode("2:0.5"))
    }

    @Test
    fun decodeClampsOutOfRangePosition() {
        val low = SideBarState.decode("1:-1")
        assertTrue(low.expanded)
        assertEquals(0f, low.positionFraction, 0.0001f)

        val high = SideBarState.decode("0:9")
        assertFalse(high.expanded)
        assertEquals(1f, high.positionFraction, 0.0001f)
    }
}
