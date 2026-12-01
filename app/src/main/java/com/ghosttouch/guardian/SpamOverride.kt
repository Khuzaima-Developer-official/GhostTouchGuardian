package com.ghosttouch.guardian

/**
 * Tracks finger-priority mode (spam override) state.
 *
 * Finger-priority mode activates when >= 5 ghost pointers are detected within 500ms
 * (implemented in task 12.2). Once active, it persists for up to [MAX_DURATION_MS]
 * and can be extended by human pointer events (task 12.4).
 *
 * Tasks 12.1–12.4.
 */
class SpamOverride {

    companion object {
        const val MAX_DURATION_MS = 5000L
        const val INITIAL_DURATION_MS = 2000L
        const val EXTENSION_MS = 1000L
        const val SPAM_WINDOW_MS = 500L
        const val SPAM_THRESHOLD = 5
    }

    // State fields (task 12.1)
    @Volatile private var active: Boolean = false
    @Volatile private var activationTime: Long = 0L
    @Volatile private var currentDuration: Long = INITIAL_DURATION_MS
    @Volatile var extensionCount: Int = 0
        private set

    // Ghost pointer timestamp ring buffer for sliding window detection (task 12.2)
    private val ghostTimestamps = ArrayDeque<Long>(32)

    /**
     * Returns true if finger-priority mode is currently active.
     * Delegates to [isActiveAt] with the current uptime so expiry is checked properly.
     */
    fun isActive(): Boolean = isActiveAt(android.os.SystemClock.uptimeMillis())

    /**
     * Returns true if finger-priority mode is active and not yet expired.
     */
    fun isActiveAt(currentTimeMs: Long): Boolean {
        if (!active) return false
        return (currentTimeMs - activationTime) < currentDuration
    }

    /**
     * Updates state given a new set of per-pointer classifications.
     * Called from onMotionEvent after Tier 3/4 classification.
     *
     * - Counts ghost pointers in this event
     * - Activates finger-priority if threshold exceeded (task 12.2)
     * - Extends duration if human pointer detected while active (task 12.4)
     * - Deactivates if duration expired
     *
     * Full spam detection logic wired in tasks 12.2–12.4.
     */
    fun update(verdicts: Map<Int, PointerClassification>, eventTime: Long) {
        // Deactivate if expired
        if (active && (eventTime - activationTime) >= currentDuration) {
            deactivate()
        }

        // Count ghost pointers in this event (task 12.2)
        val ghostCount = verdicts.values.count { it == PointerClassification.GHOST }
        val humanCount = verdicts.values.count { it == PointerClassification.HUMAN }

        // Record ghost timestamps for sliding window (task 12.2)
        if (ghostCount > 0) {
            repeat(ghostCount) { ghostTimestamps.addLast(eventTime) }
            // Prune timestamps outside the 500ms window
            val cutoff = eventTime - SPAM_WINDOW_MS
            while (ghostTimestamps.isNotEmpty() && ghostTimestamps.first() < cutoff) {
                ghostTimestamps.removeFirst()
            }
        }

        // Spam detection: activate if >= SPAM_THRESHOLD ghosts in window (task 12.2)
        if (!active && ghostTimestamps.size >= SPAM_THRESHOLD) {
            activate(eventTime)
        }

        // Extension: extend duration if human touch while active (task 12.4)
        if (active && humanCount > 0) {
            extend(eventTime)
        }
    }

    // --- Internal activation methods ---

    internal fun activate(eventTime: Long) {
        active = true
        activationTime = eventTime
        currentDuration = INITIAL_DURATION_MS
        extensionCount = 0
        val ghostCount = ghostTimestamps.size
        // Task 12.2 / 12.3: structured log + CSV record
        L.i(Tags.DETECTION, "SpamOverride:ACTIVATED ghostCount=$ghostCount t=$eventTime")
        Rec.recSpam("ACTIVATED", "ghostCount=$ghostCount t=$eventTime")
    }

    internal fun extend(eventTime: Long) {
        val newDuration = (currentDuration + EXTENSION_MS).coerceAtMost(MAX_DURATION_MS)
        if (newDuration > currentDuration) {
            currentDuration = newDuration
            extensionCount++
            // Task 12.4: log extension event
            L.i(Tags.DETECTION, "SpamOverride:EXTENDED duration=${currentDuration}ms extensionCount=$extensionCount t=$eventTime")
            Rec.recSpam("EXTENDED", "duration=${currentDuration}ms extensionCount=$extensionCount t=$eventTime")
        }
    }

    internal fun deactivate() {
        active = false
        activationTime = 0L
        currentDuration = INITIAL_DURATION_MS
        extensionCount = 0
        ghostTimestamps.clear()
        L.d(Tags.DETECTION, "SpamOverride DEACTIVATED")
    }

    /** Resets all state (for testing). */
    fun reset() {
        deactivate()
    }
}
