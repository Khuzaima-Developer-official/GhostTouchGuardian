package com.ghosttouch.guardian

import kotlin.math.sqrt

/**
 * Spatial Confidence Inheritance — multi-touch intelligence.
 *
 * INSIGHT: When user has 2+ fingers down, if one finger is DEFINITELY human,
 * nearby fingers are probably also human (not independent ghost touches).
 *
 * RULE: If ANY pointer has confidence > 0.85 (strong human), boost confidence
 * of all pointers within 150px by +0.25.
 */
object SpatialConfidenceInheritance {

    /**
     * Apply confidence boost to ambiguous pointers near strong-confidence human pointers.
     */
    fun applyInheritance(
        verdicts: MutableMap<Int, PointerClassification>,
        event: android.view.MotionEvent
    ) {
        // Find strong-confidence human pointers
        val strongHumans = verdicts.filter { (_, classification) ->
            classification == PointerClassification.HUMAN
            // TODO: Add confidence field to PointerClassification to check > 0.85
        }

        if (strongHumans.isEmpty()) return

        // Boost nearby ambiguous pointers
        for ((pid, classification) in verdicts) {
            if (classification != PointerClassification.UNKNOWN) continue

            // Find this pointer's coordinates
            val idx = (0 until event.pointerCount).find { event.getPointerId(it) == pid } ?: continue
            val x = event.getX(idx)
            val y = event.getY(idx)

            // Check distance to any strong human
            for ((strongPid, _) in strongHumans) {
                val strongIdx = (0 until event.pointerCount).find { event.getPointerId(it) == strongPid } ?: continue
                val sx = event.getX(strongIdx)
                val sy = event.getY(strongIdx)

                val dx = x - sx
                val dy = y - sy
                val dist = sqrt(dx * dx + dy * dy)

                if (dist < 150f) {
                    // Inherit human classification
                    verdicts[pid] = PointerClassification.HUMAN
                    L.d(Tags.DETECTION, "SpatialInheritance: pid=$pid inherited HUMAN from pid=$strongPid (dist=${"%.1f".format(dist)}px)")
                    break
                }
            }
        }
    }
}
