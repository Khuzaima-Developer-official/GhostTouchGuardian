package com.ghosttouch.guardian

import kotlin.math.sqrt

/**
 * Spatial separation gate for multi-pointer ghost filtering.
 *
 * When ghost and human pointers are spatially separated by >= 150px, the human
 * pointers can be safely allowed even if ghost pointers are present. This prevents
 * false blocking of legitimate touches during heavy ghost spam scenarios.
 *
 * Tasks 13.1–13.2.
 */
object SpatialSeparationGate {

    const val SEPARATION_THRESHOLD_PX = 150f

    // -------------------------------------------------------------------------
    // Task 13.1: Minimum distance calculation
    // -------------------------------------------------------------------------

    /**
     * Calculates the minimum Euclidean distance between any ghost-human pointer pair.
     *
     * Returns [Float.MAX_VALUE] if either list is empty (no comparison possible).
     */
    fun calculateMinDistance(
        ghostPointers: List<PointerData>,
        humanPointers: List<PointerData>
    ): Float {
        if (ghostPointers.isEmpty() || humanPointers.isEmpty()) return Float.MAX_VALUE

        var minDist = Float.MAX_VALUE
        for (ghost in ghostPointers) {
            for (human in humanPointers) {
                val dx = ghost.x - human.x
                val dy = ghost.y - human.y
                val dist = sqrt(dx * dx + dy * dy)
                if (dist < minDist) minDist = dist
            }
        }
        return minDist
    }

    // -------------------------------------------------------------------------
    // Task 13.2: Threshold check
    // -------------------------------------------------------------------------

    /**
     * Returns true if ghost and human pointers are spatially separated by
     * >= [SEPARATION_THRESHOLD_PX] pixels.
     *
     * When true, human pointers can be safely allowed regardless of ghost activity.
     */
    fun isSeparated(
        ghostPointers: List<PointerData>,
        humanPointers: List<PointerData>
    ): Boolean = calculateMinDistance(ghostPointers, humanPointers) >= SEPARATION_THRESHOLD_PX

    /**
     * Full evaluation result for spatial separation, including the min distance
     * and the [factors] map used by downstream decision fusion.
     *
     * Requirements 6.2, 6.6
     */
    data class SeparationResult(
        val isSeparated: Boolean,
        val minDistance: Float,
        val factors: MutableMap<String, Boolean> = mutableMapOf()
    )

    /**
     * Evaluates spatial separation between ghost and human pointers.
     *
     * Sets [SeparationResult.factors]["spatial_separation_allowed"] = true when
     * [SEPARATION_THRESHOLD_PX] is met, indicating human pointers may be safely allowed.
     * Logs the distance and decision.
     *
     * Requirements 6.2, 6.6
     */
    fun evaluate(
        ghostPointers: List<PointerData>,
        humanPointers: List<PointerData>
    ): SeparationResult {
        val minDist = calculateMinDistance(ghostPointers, humanPointers)
        val separated = minDist >= SEPARATION_THRESHOLD_PX
        val factors = mutableMapOf<String, Boolean>()
        if (separated) {
            factors["spatial_separation_allowed"] = true
            L.d(Tags.DETECTION, "SpatialSeparation: dist=${"%.1f".format(minDist)}px ALLOWED")
        } else {
            L.d(Tags.DETECTION, "SpatialSeparation: dist=${"%.1f".format(minDist)}px BLOCKED")
        }
        return SeparationResult(separated, minDist, factors)
    }
}
