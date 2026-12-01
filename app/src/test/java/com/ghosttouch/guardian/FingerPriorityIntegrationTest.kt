package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Integration test for the finger-priority (spam override) system.
 *
 * Validates that when spam mode is active:
 * - Ghost voting threshold is increased (harder to classify as ghost)
 * - Human votes still win at the same threshold
 * - Ambiguous cases flag phase2_required
 * - Spatial separation allows human touches near ghost touches
 */
class FingerPriorityIntegrationTest {

    private lateinit var spam: SpamOverride

    @Before
    fun setup() {
        spam = SpamOverride()
        St.reset()
    }

    private fun ghostVerdicts(n: Int) = (0 until n).associate { it to PointerClassification.GHOST }
    private fun humanVerdicts(n: Int) = (0 until n).associate { it to PointerClassification.HUMAN }

    private fun noCluster() = TierFourMetaAnalysis.ClusterResult(0f, 0f)
    private fun votes(h: Int, g: Int) = TierThreeSignals.VoteAccumulator(h, g)

    // --- Threshold adjustment ---

    @Test fun `spam mode raises ghost threshold by 1 in BALANCED mode`() {
        // Normal: G >= 3 needed. During spam: G >= 4 needed.
        val normalResult = DecisionFusionEngine.evaluate(votes(0, 3), noCluster(), spamActive = false)
        val spamResult   = DecisionFusionEngine.evaluate(votes(0, 3), noCluster(), spamActive = true)

        assertEquals("Normal: g=3 should be GHOST",   Verdict.GHOST,  normalResult.verdict)
        assertEquals("Spam:   g=3 should be HUMAN (threshold raised)", Verdict.HUMAN, spamResult.verdict)
    }

    @Test fun `spam mode g=4 still returns GHOST (new threshold met)`() {
        val result = DecisionFusionEngine.evaluate(votes(0, 4), noCluster(), spamActive = true)
        assertEquals(Verdict.GHOST, result.verdict)
    }

    @Test fun `human votes still win at h=2 during spam mode`() {
        val result = DecisionFusionEngine.evaluate(votes(2, 0), noCluster(), spamActive = true)
        assertEquals(Verdict.HUMAN, result.verdict)
    }

    // --- Phase 2 flag ---

    @Test fun `ambiguous case during spam sets requiresPhase2`() {
        // h=1 g=2 — ambiguous under BALANCED mode (needs H>=2 or G>=3+spam=4)
        val result = DecisionFusionEngine.evaluate(votes(1, 2), noCluster(), spamActive = true)
        assertEquals(Verdict.HUMAN, result.verdict) // default allow
        assertTrue("requiresPhase2 must be true during spam+ambiguous", result.requiresPhase2)
    }

    @Test fun `ambiguous case without spam does NOT set requiresPhase2`() {
        val result = DecisionFusionEngine.evaluate(votes(1, 2), noCluster(), spamActive = false)
        assertEquals(Verdict.HUMAN, result.verdict)
        assertFalse(result.requiresPhase2)
    }

    @Test fun `clear GHOST verdict does not set requiresPhase2`() {
        val result = DecisionFusionEngine.evaluate(votes(0, 4), noCluster(), spamActive = true)
        assertEquals(Verdict.GHOST, result.verdict)
        assertFalse(result.requiresPhase2)
    }

    // --- Spatial separation during spam ---

    @Test fun `human pointer spatially separated from ghost is always allowed during spam`() {
        // Activate spam
        spam.update(ghostVerdicts(5), 1000L)
        assertTrue(spam.isActiveAt(1000L))

        // Human at (300,100), ghost at (100,100) — 200px apart
        val ghostPtrs = listOf(PointerData(0, 0, 100f, 100f, 0.3f, 0.02f, 1, 0f, 5f, 5f, 1000L))
        val humanPtrs = listOf(PointerData(1, 1, 300f, 100f, 0.5f, 0.04f, 1, 0f, 15f, 12f, 1000L))

        val sep = SpatialSeparationGate.evaluate(ghostPtrs, humanPtrs)
        assertTrue("Human pointer 200px from ghost must be spatially separated", sep.isSeparated)
        assertTrue(sep.factors["spatial_separation_allowed"] == true)
    }

    // --- Full spam pipeline integration ---

    @Test fun `spam activates then human touch is protected`() {
        // 1) Build up ghost spam
        for (i in 0..4) spam.update(ghostVerdicts(1), 1000L + i * 50L)
        assertTrue("Spam must be active after 5 ghosts", spam.isActiveAt(1250L))

        // 2) Human touch arrives — should be HUMAN even if ghost threshold not met
        val result = DecisionFusionEngine.evaluate(
            votes(h = 2, g = 2), // h meets threshold (2 >= 2)
            noCluster(),
            spamActive = spam.isActiveAt(1300L)
        )
        assertEquals("Human touch must be allowed during spam mode", Verdict.HUMAN, result.verdict)
    }
}
