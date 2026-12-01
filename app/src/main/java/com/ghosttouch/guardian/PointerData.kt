package com.ghosttouch.guardian

import android.view.MotionEvent

/**
 * Immutable snapshot of a single pointer's state at one point in time.
 * Extracted from MotionEvent to allow processing after the event is recycled.
 */
data class PointerData(
    val pointerId: Int,       // MotionEvent.getPointerId(pointerIndex)
    val pointerIndex: Int,    // index within the event
    val x: Float,             // getX(pointerIndex)
    val y: Float,             // getY(pointerIndex)
    val pressure: Float,      // getPressure(pointerIndex)
    val size: Float,          // getSize(pointerIndex)
    val toolType: Int,        // getToolType(pointerIndex)  — MotionEvent.TOOL_TYPE_*
    val orientation: Float,   // getOrientation(pointerIndex)
    val touchMajor: Float,    // getTouchMajor(pointerIndex)
    val touchMinor: Float,    // getTouchMinor(pointerIndex)
    val timestamp: Long       // event.eventTime (ms since boot)
) {
    companion object {
        /**
         * Extract PointerData for a single pointer index from a MotionEvent.
         * Must be called while the event is still valid (before recycling).
         */
        fun extractPointer(event: MotionEvent, pointerIndex: Int): PointerData =
            PointerData(
                pointerId    = event.getPointerId(pointerIndex),
                pointerIndex = pointerIndex,
                x            = event.getX(pointerIndex),
                y            = event.getY(pointerIndex),
                pressure     = event.getPressure(pointerIndex),
                size         = event.getSize(pointerIndex),
                toolType     = event.getToolType(pointerIndex),
                orientation  = event.getOrientation(pointerIndex),
                touchMajor   = event.getTouchMajor(pointerIndex),
                touchMinor   = event.getTouchMinor(pointerIndex),
                timestamp    = event.eventTime
            )

        /**
         * Extract PointerData for all active pointers in the event.
         */
        fun extractAllPointers(event: MotionEvent): List<PointerData> =
            (0 until event.pointerCount).map { extractPointer(event, it) }
    }
}
