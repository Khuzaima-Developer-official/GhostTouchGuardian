package com.ghosttouch.guardian

/**
 * Gesture Continuity Tracker — ensures smooth human gestures are never interrupted.
 *
 * PRINCIPLE: Once a pointer is classified as HUMAN at DOWN, all subsequent MOVE/UP
 * events for that pointer ID pass through WITHOUT re-classification.
 *
 * Ghost detection still happens at DOWN — but once a gesture starts, it's trusted.
 * This eliminates mid-gesture jank from ambiguous MOVE events.
 */
object GestureContinuityTracker {

    private val lockedGestures = mutableMapOf<Int, GestureLock>()

    data class GestureLock(
        val pointerId: Int,
        val startTime: Long,
        val verdict: PointerClassification,
        val reason: String,
        var lastMoveTime: Long = startTime
    )

    /**
     * Lock a gesture as HUMAN after DOWN classification.
     * All subsequent MOVE/UP for this pointer will auto-pass.
     */
    fun lockGesture(pointerId: Int, verdict: PointerClassification, eventTime: Long, reason: String) {
        if (verdict == PointerClassification.HUMAN) {
            lockedGestures[pointerId] = GestureLock(pointerId, eventTime, verdict, reason)
            L.d(Tags.DETECTION, "GestureLock: pid=$pointerId LOCKED as HUMAN ($reason)")
        }
    }

    /**
     * Check if a pointer is locked. If locked as HUMAN, return HUMAN immediately.
     * This bypasses full classification for MOVE events.
     */
    fun isLocked(pointerId: Int): GestureLock? = lockedGestures[pointerId]

    /**
     * Update last activity time for locked gesture (called on MOVE).
     */
    fun touchGesture(pointerId: Int, eventTime: Long) {
        lockedGestures[pointerId]?.lastMoveTime = eventTime
    }

    /**
     * Release lock when pointer lifts (UP/CANCEL).
     */
    fun unlockGesture(pointerId: Int) {
        val lock = lockedGestures.remove(pointerId)
        if (lock != null) {
            val duration = lock.lastMoveTime - lock.startTime
            L.d(Tags.DETECTION, "GestureLock: pid=$pointerId UNLOCKED (duration=${duration}ms)")
        }
    }

    /**
     * Emergency unlock — if gesture becomes stationary for >1s, re-evaluate.
     * Prevents ghost touches from locking indefinitely.
     */
    fun expireStaleGestures(currentTime: Long, maxIdleMs: Long = 1000L) {
        val stale = lockedGestures.filter { (_, lock) ->
            (currentTime - lock.lastMoveTime) > maxIdleMs
        }
        stale.keys.forEach { pid ->
            L.w(Tags.DETECTION, "GestureLock: pid=$pid EXPIRED (idle>${maxIdleMs}ms)")
            lockedGestures.remove(pid)
        }
    }

    fun clear() {
        lockedGestures.clear()
    }
}
