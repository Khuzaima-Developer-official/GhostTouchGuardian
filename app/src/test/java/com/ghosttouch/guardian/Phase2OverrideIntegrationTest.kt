package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Task 33.3 — Integration test: Phase 2 override logic.
 *
 * Phase 2 is triggered when: spamActive=true AND fusion verdict is ambiguous.
 *
 * Tests:
 *  1. votes(1, 2), spamActive=true  → ambiguous → requiresPhase2 = true
 *  2. votes(0, 3), spamActive=false → GHOST verdict, requiresPhase2 = false
 *  3. Phase2Evaluator with BALANCED  (threshold=0.80): secondaryConf=0.5 < 0.8 → not confirmed
 *  4. Phase2Evaluator with LENIENT   (threshold=0.60): secondaryConf=0.5 < 0.6 → not confirmed
 *  5. Phase2Evaluator with TRAINING  (threshold=0.50): secondaryConf=0.5 >= 0.5 → confirmed
 */
class Phase2OverrideIntegrationTest {

    private fun noCluster() = TierFourMetaAnalysis.ClusterResult(0f, 0f)
    private fun votes(h: Int, g: Int) = TierThreeSignals.VoteAccumulator(h, g)

    @Before
    fun setUp() {
        St.reset()
    }

    // -------------------------------------------------------------------------
    // Test 1: votes(1,2) + spamActive=true → ambiguous → requiresPhase2 = true
    // -------------------------------------------------------------------------

    @Test
    fun `ambiguous votes with spamActive=true sets requiresPhase2`() {
        // BALANCED: H>=2 for HUMAN, G>=3 for GHOST. h=1 g=2 is ambiguous.
        // spamActive=true raises ghost threshold by 1 → G>=4 needed. Still ambiguous.
        val fusion = DecisionFusionEngine.evaluate(
            votes(1, 2),
            noCluster(),
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = true
        )
        assertEquals("Ambiguous+spam must remain HUMAN (default allow)", Verdict.HUMAN, fusion.verdict)
        assertTrue("requiresPhase2 must be true when spamActive and ambiguous", fusion.requiresPhase2)
    }

    @Test
    fun `ambiguous votes with spamActive=true contains ambiguous_allow factor`() {
        val fusion = DecisionFusionEngine.evaluate(
            votes(1, 2), noCluster(),
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = true
        )
        assertTrue("factors must contain 'ambiguous_allow'", fusion.factors["ambiguous_allow"] == true)
        assertTrue("factors must contain 'phase2_required'", fusion.factors["phase2_required"] == true)
    }

    // -------------------------------------------------------------------------
    // Test 2: votes(0, 3), spamActive=false → clear GHOST, requiresPhase2 = false
    // -------------------------------------------------------------------------

    @Test
    fun `clear GHOST verdict does not set requiresPhase2`() {
        val fusion = DecisionFusionEngine.evaluate(
            votes(0, 3),
            noCluster(),
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = false
        )
        assertEquals("votes(0,3) BALANCED must be GHOST", Verdict.GHOST, fusion.verdict)
        assertFalse("requiresPhase2 must be false for clear GHOST", fusion.requiresPhase2)
    }

    // -------------------------------------------------------------------------
    // Test 3: Phase2Evaluator — BALANCED mode (threshold=0.80), input votes(1,2)+spam
    //
    // secondaryConfidence = effectiveGhostVotes / (ghostVotes + humanVotes + 1)
    //                     = 2 / (2 + 1 + 1) = 0.5
    // 0.5 < 0.80 → NOT confirmed
    // -------------------------------------------------------------------------

    @Test
    fun `Phase2Evaluator BALANCED threshold=0_80 secondaryConf=0_5 is not confirmed`() {
        // Build the ambiguous fusion result
        val ambiguousFusion = DecisionFusionEngine.evaluate(
            votes(1, 2),
            noCluster(),
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = true
        )
        assertTrue("Pre-condition: requiresPhase2 must be true", ambiguousFusion.requiresPhase2)

        val p2 = Phase2Evaluator.evaluate(ambiguousFusion, ProtectionMode.BALANCED)
        assertFalse("BALANCED Phase 2 must NOT confirm GHOST when conf=0.5 < 0.80",
            p2.confirmed)
        assertEquals(ProtectionMode.BALANCED, p2.mode)
        // secondaryConf = 2 / (2+1+1) = 0.5
        assertEquals(0.5f, p2.confidence, 0.01f)
    }

    // -------------------------------------------------------------------------
    // Test 4: Phase2Evaluator — LENIENT mode (threshold=0.60), same input
    //
    // secondaryConfidence = 2 / (2 + 1 + 1) = 0.5
    // 0.5 < 0.60 → NOT confirmed
    // -------------------------------------------------------------------------

    @Test
    fun `Phase2Evaluator LENIENT threshold=0_60 secondaryConf=0_5 is not confirmed`() {
        val ambiguousFusion = DecisionFusionEngine.evaluate(
            votes(1, 2),
            noCluster(),
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = true
        )
        assertTrue(ambiguousFusion.requiresPhase2)

        val p2 = Phase2Evaluator.evaluate(ambiguousFusion, ProtectionMode.LENIENT)
        assertFalse("LENIENT Phase 2 must NOT confirm GHOST when conf=0.5 < 0.60",
            p2.confirmed)
        assertEquals(0.5f, p2.confidence, 0.01f)
    }

    // -------------------------------------------------------------------------
    // Test 5: Phase2Evaluator — TRAINING mode (threshold=0.50), same input
    //
    // secondaryConfidence = 2 / (2 + 1 + 1) = 0.5
    // 0.5 >= 0.50 → confirmed
    // -------------------------------------------------------------------------

    @Test
    fun `Phase2Evaluator TRAINING threshold=0_50 secondaryConf=0_5 IS confirmed`() {
        val ambiguousFusion = DecisionFusionEngine.evaluate(
            votes(1, 2),
            noCluster(),
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = true
        )
        assertTrue(ambiguousFusion.requiresPhase2)

        val p2 = Phase2Evaluator.evaluate(ambiguousFusion, ProtectionMode.TRAINING)
        assertTrue("TRAINING Phase 2 MUST confirm GHOST when conf=0.5 >= 0.50",
            p2.confirmed)
        assertEquals(0.5f, p2.confidence, 0.01f)
    }

    // -------------------------------------------------------------------------
    // Edge: Phase2Evaluator on a non-phase2 fusion result → never confirms
    // -------------------------------------------------------------------------

    @Test
    fun `Phase2Evaluator on non-requiresPhase2 fusion returns confirmed=false`() {
        // Clear GHOST result — requiresPhase2 is false
        val clearGhost = DecisionFusionEngine.evaluate(
            votes(0, 3), noCluster(),
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = false
        )
        assertFalse(clearGhost.requiresPhase2)

        val p2 = Phase2Evaluator.evaluate(clearGhost, ProtectionMode.TRAINING)
        assertFalse("Phase 2 on a non-flagged fusion result must not confirm", p2.confirmed)
    }

    // -------------------------------------------------------------------------
    // Edge: spamActive=false for ambiguous input → no phase2 flag
    // -------------------------------------------------------------------------

    @Test
    fun `ambiguous votes without spam do NOT set requiresPhase2`() {
        val fusion = DecisionFusionEngine.evaluate(
            votes(1, 2), noCluster(),
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = false
        )
        assertEquals(Verdict.HUMAN, fusion.verdict)
        assertFalse("No spam → no phase2 trigger", fusion.requiresPhase2)
    }

    // -------------------------------------------------------------------------
    // STRICT mode threshold verification
    // -------------------------------------------------------------------------

    @Test
    fun `STRICT mode votes(0,3) spamActive=false returns GHOST (threshold G=2)`() {
        // STRICT threshold: G >= 2
        val fusion = DecisionFusionEngine.evaluate(
            votes(0, 3), noCluster(),
            mode       = DecisionFusionEngine.VoteMode.STRICT,
            spamActive = false
        )
        assertEquals(Verdict.GHOST, fusion.verdict)
    }
}
