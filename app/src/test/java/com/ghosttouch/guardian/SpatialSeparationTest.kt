package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Test

/**
 * Property 4: Spatial separation invariant
 * Validates: Requirements 6.2
 */
class SpatialSeparationTest {

    private fun makePointer(id: Int, x: Float, y: Float) = PointerData(
        pointerId = id, pointerIndex = id, x = x, y = y,
        pressure = 0.5f, size = 0.03f, toolType = 1,
        orientation = 0f, touchMajor = 10f, touchMinor = 10f, timestamp = 0L
    )

    @Test fun `200px separation is above threshold`() {
        val ghost = listOf(makePointer(0, 100f, 100f))
        val human = listOf(makePointer(1, 300f, 100f))
        assertTrue(SpatialSeparationGate.isSeparated(ghost, human))
    }

    @Test fun `exactly 150px separation is at threshold (allowed)`() {
        val ghost = listOf(makePointer(0, 0f, 0f))
        val human = listOf(makePointer(1, 150f, 0f))
        assertTrue(SpatialSeparationGate.isSeparated(ghost, human))
    }

    @Test fun `149px separation is below threshold (not separated)`() {
        val ghost = listOf(makePointer(0, 0f, 0f))
        val human = listOf(makePointer(1, 149f, 0f))
        assertFalse(SpatialSeparationGate.isSeparated(ghost, human))
    }

    @Test fun `empty ghost list returns MAX_VALUE distance (always separated)`() {
        val human = listOf(makePointer(1, 500f, 500f))
        assertEquals(Float.MAX_VALUE, SpatialSeparationGate.calculateMinDistance(emptyList(), human), 0.01f)
        assertTrue(SpatialSeparationGate.isSeparated(emptyList(), human))
    }

    @Test fun `multiple ghosts - minimum distance used`() {
        val ghosts = listOf(makePointer(0, 100f, 100f), makePointer(1, 200f, 200f))
        val human  = listOf(makePointer(2, 300f, 100f))
        // dist(ghost0,human) = 200px, dist(ghost1,human) = ~141px
        val minDist = SpatialSeparationGate.calculateMinDistance(ghosts, human)
        assertTrue(minDist < 200f)
        assertTrue(minDist > 140f)
    }

    @Test fun `evaluate returns SeparationResult with correct factor`() {
        val ghost = listOf(makePointer(0, 0f, 0f))
        val human = listOf(makePointer(1, 200f, 0f))
        val result = SpatialSeparationGate.evaluate(ghost, human)
        assertTrue(result.isSeparated)
        assertTrue(result.factors["spatial_separation_allowed"] == true)
    }

    @Test fun `property ghost at 100,100 human at 300,100 always returns HUMAN path`() {
        val ghost = listOf(makePointer(0, 100f, 100f))
        val human = listOf(makePointer(1, 300f, 100f))
        val result = SpatialSeparationGate.evaluate(ghost, human)
        assertTrue("Human pointer at (300,100) must be allowed when ghost is at (100,100)", result.isSeparated)
        assertEquals(200f, result.minDistance, 0.01f)
    }
}
