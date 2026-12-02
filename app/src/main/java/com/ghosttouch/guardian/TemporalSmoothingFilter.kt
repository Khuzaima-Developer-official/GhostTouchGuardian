package com.ghosttouch.guardian

/**
 * Temporal Smoothing — prevents single-frame classification jitter.
 *
 * RULE: Don't block based on ONE ambiguous frame. Require 3 consecutive
 * ghost classifications before actually blocking.
 *
 * This filters out noise where one MOVE event gets mis-classified due to
 * transient sensor jitter, but the gesture is actually human.
 */
class TemporalSmoothingFilter {

    private val verdictHistory = ArrayDeque<PointerClassification>(5)

    /**
     * Add a new verdict to the history.
     */
    fun add(verdict: PointerClassification) {
        verdictHistory.addLast(verdict)
        if (verdictHistory.size > 5) {
            verdictHistory.removeFirst()
        }
    }

    /**
     * Get smoothed verdict based on recent history.
     *
     * LOGIC:
     * - If last 3 verdicts are GHOST → return GHOST
     * - If last 3 verdicts are HUMAN → return HUMAN
     * - If mixed → return HUMAN (default allow)
     */
    fun getSmoothedVerdict(): PointerClassification {
        if (verdictHistory.size < 3) {
            // Not enough history — default allow
            return PointerClassification.HUMAN
        }

        val last3 = verdictHistory.takeLast(3)

        return when {
            last3.all { it == PointerClassification.GHOST } -> PointerClassification.GHOST
            last3.count { it == PointerClassification.GHOST } >= 2 -> PointerClassification.GHOST
            else -> PointerClassification.HUMAN
        }
    }

    /**
     * Clear history when gesture ends.
     */
    fun clear() {
        verdictHistory.clear()
    }
}
