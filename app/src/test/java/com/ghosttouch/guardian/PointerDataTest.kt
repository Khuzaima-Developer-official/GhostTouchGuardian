package com.ghosttouch.guardian

import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.*

/**
 * Unit tests for PointerData extraction.
 * Requirements: 1.1, 1.4
 */
class PointerDataTest {

    // -------------------------------------------------------------------------
    // Helper: build a mock MotionEvent for a given set of pointers
    // -------------------------------------------------------------------------

    private data class FakePointer(
        val id: Int,
        val x: Float, val y: Float,
        val pressure: Float = 0.5f,
        val size: Float = 0.3f,
        val toolType: Int = MotionEvent.TOOL_TYPE_FINGER,
        val orientation: Float = 0f,
        val touchMajor: Float = 20f,
        val touchMinor: Float = 15f
    )

    private fun mockEvent(pointers: List<FakePointer>, eventTime: Long = 123456L): MotionEvent {
        val event = mock(MotionEvent::class.java)
        `when`(event.pointerCount).thenReturn(pointers.size)
        `when`(event.eventTime).thenReturn(eventTime)
        pointers.forEachIndexed { index, p ->
            `when`(event.getPointerId(index)).thenReturn(p.id)
            `when`(event.getX(index)).thenReturn(p.x)
            `when`(event.getY(index)).thenReturn(p.y)
            `when`(event.getPressure(index)).thenReturn(p.pressure)
            `when`(event.getSize(index)).thenReturn(p.size)
            `when`(event.getToolType(index)).thenReturn(p.toolType)
            `when`(event.getOrientation(index)).thenReturn(p.orientation)
            `when`(event.getTouchMajor(index)).thenReturn(p.touchMajor)
            `when`(event.getTouchMinor(index)).thenReturn(p.touchMinor)
        }
        return event
    }

    // -------------------------------------------------------------------------
    // 1. extractPointer — single pointer, all 11 fields verified
    // -------------------------------------------------------------------------

    @Test
    fun `extractPointer returns all 11 fields correctly for a single-pointer event`() {
        val fake = FakePointer(
            id = 7, x = 320f, y = 480f,
            pressure = 0.6f, size = 0.4f,
            toolType = MotionEvent.TOOL_TYPE_FINGER,
            orientation = 0.1f, touchMajor = 22f, touchMinor = 18f
        )
        val event = mockEvent(listOf(fake), eventTime = 999L)

        val pd = PointerData.extractPointer(event, 0)

        assertEquals("pointerId",    7,       pd.pointerId)
        assertEquals("pointerIndex", 0,       pd.pointerIndex)
        assertEquals("x",           320f,     pd.x, 0f)
        assertEquals("y",           480f,     pd.y, 0f)
        assertEquals("pressure",    0.6f,     pd.pressure, 0f)
        assertEquals("size",        0.4f,     pd.size, 0f)
        assertEquals("toolType",    MotionEvent.TOOL_TYPE_FINGER, pd.toolType)
        assertEquals("orientation", 0.1f,     pd.orientation, 0f)
        assertEquals("touchMajor",  22f,      pd.touchMajor, 0f)
        assertEquals("touchMinor",  18f,      pd.touchMinor, 0f)
        assertEquals("timestamp",   999L,     pd.timestamp)
    }

    // -------------------------------------------------------------------------
    // 2. extractAllPointers — 5 simultaneous pointers, count and distinct IDs
    // -------------------------------------------------------------------------

    @Test
    fun `extractAllPointers returns 5 entries for a 5-pointer event`() {
        val fivePointers = (0 until 5).map { i ->
            FakePointer(id = i * 10, x = i * 100f, y = i * 50f)
        }
        val event = mockEvent(fivePointers)

        val result = PointerData.extractAllPointers(event)

        assertEquals("pointer count", 5, result.size)
    }

    @Test
    fun `extractAllPointers assigns distinct pointer IDs for a 5-pointer event`() {
        val fivePointers = (0 until 5).map { i ->
            FakePointer(id = i * 10, x = i * 100f, y = i * 50f)
        }
        val event = mockEvent(fivePointers)

        val result = PointerData.extractAllPointers(event)
        val ids = result.map { it.pointerId }

        assertEquals("all IDs must be distinct", ids.size, ids.toSet().size)
        // Verify exact IDs match the ones assigned (0, 10, 20, 30, 40)
        ids.forEachIndexed { index, id ->
            assertEquals("pointerId for index $index", index * 10, id)
        }
    }

    // -------------------------------------------------------------------------
    // 3. Pointer ID consistency across DOWN → MOVE → UP
    // -------------------------------------------------------------------------

    @Test
    fun `pointer ID is stable across DOWN then MOVE events for the same pointer`() {
        val pointer = FakePointer(id = 3, x = 100f, y = 200f)

        // DOWN event
        val downEvent = mockEvent(listOf(pointer), eventTime = 1000L)
        val pdDown = PointerData.extractPointer(downEvent, 0)

        // MOVE event: same pointer ID, different coordinates
        val movedPointer = pointer.copy(x = 110f, y = 210f)
        val moveEvent = mockEvent(listOf(movedPointer), eventTime = 1016L)
        val pdMove = PointerData.extractPointer(moveEvent, 0)

        // UP event: same pointer ID
        val upEvent = mockEvent(listOf(movedPointer.copy(x = 115f, y = 215f)), eventTime = 1032L)
        val pdUp = PointerData.extractPointer(upEvent, 0)

        assertEquals("ID must be same in DOWN and MOVE", pdDown.pointerId, pdMove.pointerId)
        assertEquals("ID must be same in DOWN and UP",   pdDown.pointerId, pdUp.pointerId)
        assertEquals("pointer ID is 3 throughout", 3, pdDown.pointerId)
    }

    // -------------------------------------------------------------------------
    // 4. Batch extraction preserves order: extractAllPointers[i].pointerIndex == i
    // -------------------------------------------------------------------------

    @Test
    fun `extractAllPointers preserves order so each entry pointerIndex equals its list index`() {
        val threePointers = listOf(
            FakePointer(id = 1, x = 10f, y = 10f),
            FakePointer(id = 2, x = 20f, y = 20f),
            FakePointer(id = 3, x = 30f, y = 30f)
        )
        val event = mockEvent(threePointers)

        val result = PointerData.extractAllPointers(event)

        result.forEachIndexed { i, pd ->
            assertEquals("pointerIndex at list position $i", i, pd.pointerIndex)
        }
    }
}
