package com.ghosttouch.guardian

import kotlin.math.sqrt

/**
 * Velocity-based ghost detection enhancement.
 *
 * INSIGHT: Ghost touches are STATIONARY (velocity ~0px/s).
 * Human gestures have velocity > 100px/s (swipes > 500px/s).
 *
 * This adds velocity as a Tier 3 signal:
 * - velocity < 50px/s → +1 ghost vote
 * - velocity > 200px/s → +1 human vote
 */
object VelocityAnalyzer {

    data class VelocityResult(
        val velocity: Float,         // px/sec
        val isStationary: Boolean,   // velocity < 50px/s
        val isFastSwipe: Boolean     // velocity > 500px/s
    )

    /**
     * Calculate instantaneous velocity from last two samples.
     */
    fun analyze(pts: List<Pt>): VelocityResult {
        if (pts.size < 2) {
            return VelocityResult(0f, true, false)
        }

        val p1 = pts[pts.size - 2]
        val p2 = pts[pts.size - 1]
        val dt = (p2.ts - p1.ts).coerceAtLeast(1L)  // avoid div by zero

        val dx = p2.x - p1.x
        val dy = p2.y - p1.y
        val dist = sqrt(dx * dx + dy * dy)

        val velocity = (dist / dt) * 1000f  // px/sec

        return VelocityResult(
            velocity = velocity,
            isStationary = velocity < 50f,
            isFastSwipe = velocity > 500f
        )
    }

    /**
     * Calculate average velocity over entire gesture.
     */
    fun analyzeGesture(pts: List<Pt>): VelocityResult {
        if (pts.size < 2) {
            return VelocityResult(0f, true, false)
        }

        val first = pts.first()
        val last = pts.last()
        val dt = (last.ts - first.ts).coerceAtLeast(1L)

        val dx = last.x - first.x
        val dy = last.y - first.y
        val dist = sqrt(dx * dx + dy * dy)

        val velocity = (dist / dt) * 1000f

        return VelocityResult(
            velocity = velocity,
            isStationary = velocity < 50f,
            isFastSwipe = velocity > 500f
        )
    }
}
