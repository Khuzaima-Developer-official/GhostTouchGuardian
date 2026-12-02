package com.ghosttouch.guardian

import java.util.concurrent.ConcurrentHashMap

/**
 * Margin tolerance system — 5% buffer zone around adaptive thresholds.
 *
 * Values falling inside the margin zone are treated as ambiguous: they do
 * not increment vote counters. This prevents borderline values from tipping
 * the vote either way and feeds ambiguous cases to Phase 2.
 *
 * Tasks 23.1–23.2.
 */
object MarginTolerance {

    const val MARGIN_PCT = 0.05f  // 5%

    /** Margin zone around a threshold: [t*(1-m), t*(1+m)]. */
    data class MarginZone(val low: Float, val high: Float) {
        fun contains(v: Float) = v in low..high
    }

    fun zoneFor(threshold: Float): MarginZone =
        MarginZone(threshold * (1f - MARGIN_PCT), threshold * (1f + MARGIN_PCT))

    // Margin hit statistics (task 23.2) — ConcurrentHashMap for thread-safe concurrent onMotionEvent calls
    private val marginHits = ConcurrentHashMap<String, Int>()

    fun recordMarginHit(factor: String) {
        marginHits[factor] = (marginHits[factor] ?: 0) + 1
    }

    fun marginHitCount(factor: String): Int = marginHits[factor] ?: 0

    fun stats(): String = marginHits.entries.joinToString(", ") { "${it.key}=${it.value}" }

    fun reset() = marginHits.clear()
}

