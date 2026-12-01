package com.ghosttouch.guardian

import java.util.concurrent.atomic.AtomicInteger

/**
 * Tracks collected training samples. Future feature placeholder.
 * Task 21.3.
 */
object TrainingSampleTracker {
    private val count = AtomicInteger(0)
    const val THRESHOLD = 100  // Changed from 10 to 100 per spec; display progress toward threshold

    fun recordSample() = count.incrementAndGet()
    fun sampleCount(): Int = count.get()
    fun progressText(): String = "Samples collected: ${count.get()}/$THRESHOLD"
    fun hasEnoughSamples(): Boolean = count.get() >= THRESHOLD
    fun reset() = count.set(0)
}
