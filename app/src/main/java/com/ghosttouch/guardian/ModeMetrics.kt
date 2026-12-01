package com.ghosttouch.guardian

import java.util.concurrent.atomic.AtomicLong

/**
 * Per-mode accuracy tracking.
 *
 * Task 18.1 — leak rate and false positive rate per mode.
 * Requirements: 11.2
 *
 * Thread-safe via AtomicLong counters.
 */
object ModeMetrics {

    private val leaks       = mutableMapOf<ProtectionMode, AtomicLong>()
    private val falseBlocks = mutableMapOf<ProtectionMode, AtomicLong>()
    private val totals      = mutableMapOf<ProtectionMode, AtomicLong>()

    init {
        ProtectionMode.entries.forEach { m ->
            leaks[m]       = AtomicLong(0)
            falseBlocks[m] = AtomicLong(0)
            totals[m]      = AtomicLong(0)
        }
    }

    /**
     * Records a correctly-handled touch (not a leak or false block).
     * Increments only the total counter for the given mode.
     */
    fun recordTouch(mode: ProtectionMode) {
        totals[mode]!!.incrementAndGet()
    }

    /**
     * Records a leaked ghost touch (ghost that passed through as human).
     * Increments both the leak counter and the total counter.
     */
    fun recordLeak(mode: ProtectionMode) {
        leaks[mode]!!.incrementAndGet()
        totals[mode]!!.incrementAndGet()
    }

    /**
     * Records a false block (human touch incorrectly classified as ghost).
     * Increments both the falseBlock counter and the total counter.
     */
    fun recordFalseBlock(mode: ProtectionMode) {
        falseBlocks[mode]!!.incrementAndGet()
        totals[mode]!!.incrementAndGet()
    }

    /**
     * Returns the fraction of touches that were leaked ghosts.
     * Returns 0.0 when no touches have been recorded.
     */
    fun leakRate(mode: ProtectionMode): Float {
        val t = totals[mode]!!.get()
        return if (t == 0L) 0f else leaks[mode]!!.get().toFloat() / t.toFloat()
    }

    /**
     * Returns the fraction of touches that were false blocks.
     * Returns 0.0 when no touches have been recorded.
     */
    fun falsePositiveRate(mode: ProtectionMode): Float {
        val t = totals[mode]!!.get()
        return if (t == 0L) 0f else falseBlocks[mode]!!.get().toFloat() / t.toFloat()
    }

    /** Returns a human-readable summary string for the given mode. */
    fun stats(mode: ProtectionMode): String =
        "${mode.displayName}: total=${totals[mode]!!.get()} " +
        "leaks=${leaks[mode]!!.get()} (rate=${"%.4f".format(leakRate(mode))}) " +
        "falseBlocks=${falseBlocks[mode]!!.get()} (rate=${"%.4f".format(falsePositiveRate(mode))})"

    /** Resets all counters across all modes. */
    fun reset() {
        ProtectionMode.entries.forEach { m ->
            leaks[m]!!.set(0)
            falseBlocks[m]!!.set(0)
            totals[m]!!.set(0)
        }
    }

    /**
     * Recommend a protection mode based on observed rates.
     * Does NOT auto-switch — the UI should display the recommendation.
     * Requirements: 11.3
     */
    fun recommendMode(currentMode: ProtectionMode): ProtectionMode {
        val lr  = leakRate(currentMode)
        val fpr = falsePositiveRate(currentMode)
        return when {
            lr  > 0.001f -> ProtectionMode.STRICT   // Too many ghost leaks
            fpr > 0.01f  -> ProtectionMode.LENIENT  // Too many false blocks
            else         -> ProtectionMode.BALANCED  // Balanced is good
        }
    }
}
