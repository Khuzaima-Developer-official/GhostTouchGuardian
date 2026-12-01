package com.ghosttouch.guardian

import android.os.SystemClock
import android.view.MotionEvent

/**
 * Reconstructs MotionEvents with ghost pointers surgically removed.
 *
 * Task 3.1 — reconstruction logic
 * Task 3.2 — action recalculation
 * Task 3.3 — object pooling
 * Task 3.4 — injection via injectInputEvent()
 */
object EventInjector {

    /**
     * Reconstructs the given event keeping only human (non-ghost) pointers.
     *
     * Returns null if:
     *  - all pointers are classified as GHOST (nothing to inject)
     *  - only one pointer and it is GHOST
     *
     * Returns the original event unchanged if:
     *  - no pointers are classified as GHOST
     *  - classification is missing (UNKNOWN) for a pointer
     *
     * @param original     The original MotionEvent from onMotionEvent()
     * @param classMap     Map of pointerId → PointerClassification
     * @return Reconstructed event with ghost pointers removed, or null if all are ghosts
     */
    fun reconstructEvent(
        original: MotionEvent,
        classMap: Map<Int, PointerClassification>
    ): MotionEvent? {
        val count = original.pointerCount

        // Collect human pointer indices (treat UNKNOWN as HUMAN — default allow)
        val humanIndices = (0 until count).filter { idx ->
            val pid = original.getPointerId(idx)
            classMap[pid] != PointerClassification.GHOST
        }

        // All pointers are ghost — consume the event (return null)
        if (humanIndices.isEmpty()) return null

        // No ghost pointers — return original unchanged (no reconstruction needed)
        if (humanIndices.size == count) return original

        // Build properties and coords arrays for human pointers only (pooled to minimise GC)
        val props  = MotionEventPool.obtainProps(humanIndices.size)
        val coords = MotionEventPool.obtainCoords(humanIndices.size)

        humanIndices.forEachIndexed { newIdx, origIdx ->
            original.getPointerProperties(origIdx, props[newIdx])
            original.getPointerCoords(origIdx, coords[newIdx])
        }

        // Recalculate action for the reconstructed event
        val newAction = recalculateAction(original, humanIndices)

        // MotionEvent.obtain() copies props/coords immediately, so we can recycle right after.
        val reconstructed = MotionEvent.obtain(
            original.downTime,
            original.eventTime,
            newAction,
            humanIndices.size,
            props,
            coords,
            original.metaState,
            original.buttonState,
            original.xPrecision,
            original.yPrecision,
            original.deviceId,
            original.edgeFlags,
            original.source,
            original.flags
        )
        MotionEventPool.recycleProps(props)
        MotionEventPool.recycleCoords(coords)
        return reconstructed
    }

    // -------------------------------------------------------------------------
    // Task 3.4 — injection entry point
    // -------------------------------------------------------------------------

    /**
     * Reconstruct the event (filtering ghost pointers) and inject it via
     * [android.accessibilityservice.AccessibilityService.injectInputEvent].
     *
     * @param original    The original MotionEvent from onMotionEvent()
     * @param classMap    Map of pointerId → PointerClassification
     * @param service     The AccessibilityService instance used for injection
     * @return            True if the event was consumed (should not be passed through),
     *                    false if the original should be allowed through
     */
    fun inject(
        original: MotionEvent,
        classMap: Map<Int, PointerClassification>,
        service: android.accessibilityservice.AccessibilityService
    ): Boolean {
        val startNs = SystemClock.elapsedRealtimeNanos()

        // If no classification map provided (empty), pass through
        if (classMap.isEmpty()) return false

        val reconstructed = reconstructEvent(original, classMap)

        return when {
            // All pointers were ghost — consume the event (return true = do not pass through)
            reconstructed == null -> {
                val elapsedUs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000L
                L.d(Tags.DETECTION, "inject: all-ghost event consumed (${elapsedUs}µs)")
                true
            }

            // No ghosts — original can pass through unchanged (return false = not consumed)
            reconstructed === original -> {
                false
            }

            // Some pointers removed — inject the reconstructed event
            else -> {
                try {
                    // injectInputEvent is a hidden API removed from public SDK stubs in API 35+.
                    // Use reflection to call it at runtime on devices that still have it.
                    val method = service.javaClass.getMethod(
                        "injectInputEvent",
                        android.view.InputEvent::class.java,
                        Int::class.java
                    )
                    method.invoke(service, reconstructed, 0)
                    val elapsedUs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000L
                    L.d(Tags.DETECTION,
                        "inject: reconstructed event injected (${elapsedUs}µs, ${reconstructed.pointerCount} human ptrs)")
                    reconstructed.recycle()
                    true  // consumed — reconstructed version was injected instead
                } catch (e: Exception) {
                    // Injection failed — fallback: let original pass through
                    L.w(Tags.DETECTION, "inject: injection failed, falling back to pass-through", e)
                    reconstructed.recycle()
                    false
                }
            }
        }
    }

    /**
     * Recalculates the action code for a reconstructed event.
     *
     * Requirements 1.4, 18.4
     *
     * - ACTION_POINTER_DOWN with acting pointer at newIdx==0 → ACTION_DOWN
     * - ACTION_POINTER_DOWN with acting pointer being a ghost → ACTION_MOVE
     * - ACTION_POINTER_UP with last human pointer lifting → ACTION_UP
     * - ACTION_POINTER_UP with acting pointer being a ghost → ACTION_MOVE
     * - All other actions (ACTION_DOWN, ACTION_UP, ACTION_MOVE, ACTION_CANCEL, hover) → preserved
     */
    internal fun recalculateAction(
        original: MotionEvent,
        humanIndices: List<Int>   // indices in original event that are human
    ): Int {
        val origActionMasked = original.actionMasked
        val origActionIndex  = original.actionIndex   // only valid for POINTER_DOWN/UP

        return when (origActionMasked) {

            MotionEvent.ACTION_POINTER_DOWN -> {
                // The acting pointer is at origActionIndex in the original event.
                // If that pointer is human, we need to place it in the reconstructed event.
                val newIdx = humanIndices.indexOf(origActionIndex)
                when {
                    newIdx < 0 ->
                        // Acting pointer was a ghost — the DOWN action is consumed.
                        // Return ACTION_MOVE so the remaining human pointers continue their gesture.
                        MotionEvent.ACTION_MOVE

                    newIdx == 0 ->
                        // Acting pointer is now the only or first pointer → downgrade to ACTION_DOWN
                        MotionEvent.ACTION_DOWN

                    else ->
                        // Encode new pointer index into action
                        MotionEvent.ACTION_POINTER_DOWN or (newIdx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val newIdx = humanIndices.indexOf(origActionIndex)
                when {
                    newIdx < 0 ->
                        // The lifting pointer was a ghost — no meaningful UP for humans.
                        // Return ACTION_MOVE so gesture continues.
                        MotionEvent.ACTION_MOVE

                    humanIndices.size == 1 ->
                        // Last human pointer is lifting → downgrade to ACTION_UP
                        MotionEvent.ACTION_UP

                    else ->
                        MotionEvent.ACTION_POINTER_UP or (newIdx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                }
            }

            // For ACTION_DOWN, ACTION_UP, ACTION_MOVE, ACTION_CANCEL, ACTION_HOVER_*:
            // preserve the original action exactly (no index encoding needed)
            else -> original.action
        }
    }
}
