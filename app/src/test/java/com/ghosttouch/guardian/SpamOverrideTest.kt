package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class SpamOverrideTest {

    private lateinit var spam: SpamOverride

    @Before
    fun setup() {
        spam = SpamOverride()
    }

    private fun ghostVerdicts(count: Int): Map<Int, PointerClassification> =
        (0 until count).associate { it to PointerClassification.GHOST }

    private fun humanVerdicts(count: Int): Map<Int, PointerClassification> =
        (0 until count).associate { it to PointerClassification.HUMAN }

    // --- Activation ---

    @Test fun `activates with exactly 5 ghost pointers in 500ms`() {
        val t = 1000L
        // Send 5 ghost events within 500ms window
        for (i in 0..4) {
            spam.update(ghostVerdicts(1), t + i * 50L)
        }
        assertTrue("Should be active after 5 ghosts in 500ms", spam.isActiveAt(t + 250L))
    }

    @Test fun `does not activate with only 4 ghost pointers`() {
        val t = 1000L
        for (i in 0..3) {
            spam.update(ghostVerdicts(1), t + i * 50L)
        }
        assertFalse("Should NOT be active with only 4 ghosts", spam.isActiveAt(t + 200L))
    }

    @Test fun `does not activate when ghosts are spread across more than 500ms`() {
        // 5 ghosts but spread 200ms apart — only 2-3 fit in any 500ms window
        val t = 1000L
        for (i in 0..4) {
            spam.update(ghostVerdicts(1), t + i * 200L)
        }
        assertFalse("Should NOT be active when ghosts are spread out", spam.isActiveAt(t + 1000L))
    }

    @Test fun `activates immediately when 5 ghosts arrive in same event`() {
        // 5 ghost pointers in one MotionEvent
        spam.update(ghostVerdicts(5), 1000L)
        assertTrue(spam.isActiveAt(1000L))
    }

    // --- Extension ---

    @Test fun `extension increases duration by 1000ms`() {
        // Activate first
        spam.update(ghostVerdicts(5), 1000L)
        assertTrue(spam.isActiveAt(1000L))

        // Extend with human pointer
        spam.update(humanVerdicts(1), 1500L)
        assertEquals(1, spam.extensionCount)

        // Should still be active 2500ms after activation (initial 2000ms + 1000ms extension)
        assertTrue("Should be active at 2500ms after activation with 1 extension",
            spam.isActiveAt(1000L + 2000L + 500L)) // 3500ms total — within 3000ms window
    }

    @Test fun `max duration capped at 5000ms`() {
        spam.update(ghostVerdicts(5), 1000L)
        // Apply many extensions
        for (i in 1..10) {
            spam.update(humanVerdicts(1), 1000L + i * 100L)
        }
        // Max duration is 5000ms — should NOT be active 5001ms after activation
        assertFalse("Should NOT be active after max duration",
            spam.isActiveAt(1000L + 5001L))
    }

    @Test fun `extension count increments correctly`() {
        spam.update(ghostVerdicts(5), 1000L)
        spam.update(humanVerdicts(1), 1100L)
        spam.update(humanVerdicts(1), 1200L)
        spam.update(humanVerdicts(1), 1300L)
        assertEquals(3, spam.extensionCount)
    }

    // --- Deactivation ---

    @Test fun `deactivates after duration expires`() {
        spam.update(ghostVerdicts(5), 1000L)
        assertTrue(spam.isActiveAt(1000L))
        // 2001ms after activation — should be expired
        // But update() must be called to trigger expiry check
        spam.update(emptyMap(), 1000L + 2001L)
        assertFalse("Should be inactive after initial 2000ms", spam.isActiveAt(1000L + 2001L))
    }

    @Test fun `reset clears all state`() {
        spam.update(ghostVerdicts(5), 1000L)
        assertTrue(spam.isActiveAt(1000L))
        spam.reset()
        assertFalse(spam.isActiveAt(1000L))
        assertEquals(0, spam.extensionCount)
    }
}
