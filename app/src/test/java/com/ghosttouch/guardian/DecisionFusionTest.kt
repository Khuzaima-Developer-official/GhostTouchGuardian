package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Test

/**
 * Tests for DecisionFusionEngine.evaluate() — voting logic, confidence, determinism.
 *
 * Task 10.3 — Property 3: Voting consistency.
 * Validates: Requirements 4.8
 *
 * K.HT = 2, K.GT = 3
 * BALANCED: human threshold = 2, ghost threshold = 3
 * STRICT:   human threshold = 3, ghost threshold = 2
 * LENIENT:  human threshold = 1, ghost threshold = 4
 */
class DecisionFusionTest {

    private fun noCluster() = TierFourMetaAnalysis.ClusterResult(0f, 0f)
    private fun votes(h: Int, g: Int) = TierThreeSignals.VoteAccumulator(h, g)

    // --- HUMAN verdict ---

    @Test fun `BALANCED mode h=2 g=0 returns HUMAN`() {
        val r = DecisionFusionEngine.evaluate(votes(2, 0), noCluster())
        assertEquals(Verdict.HUMAN, r.verdict)
    }

    @Test fun `BALANCED mode h=3 g=5 returns HUMAN (human wins)`() {
        val r = DecisionFusionEngine.evaluate(votes(3, 5), noCluster())
        assertEquals(Verdict.HUMAN, r.verdict)
    }

    // --- GHOST verdict ---

    @Test fun `BALANCED mode h=0 g=3 returns GHOST`() {
        val r = DecisionFusionEngine.evaluate(votes(0, 3), noCluster())
        assertEquals(Verdict.GHOST, r.verdict)
    }

    @Test fun `BALANCED mode h=0 g=5 returns GHOST`() {
        val r = DecisionFusionEngine.evaluate(votes(0, 5), noCluster())
        assertEquals(Verdict.GHOST, r.verdict)
    }

    @Test fun `GHOST verdict has confidence at least 0_5`() {
        val r = DecisionFusionEngine.evaluate(votes(0, 3), noCluster())
        assertTrue(r.confidence >= 0.5f)
    }

    // --- Ambiguous cases default to HUMAN ---

    @Test fun `BALANCED mode h=1 g=2 is ambiguous and returns HUMAN`() {
        val r = DecisionFusionEngine.evaluate(votes(1, 2), noCluster())
        assertEquals(Verdict.HUMAN, r.verdict)
        assertEquals(0.5f, r.confidence, 0.001f)
    }

    @Test fun `BALANCED mode h=0 g=2 is ambiguous and returns HUMAN`() {
        val r = DecisionFusionEngine.evaluate(votes(0, 2), noCluster())
        assertEquals(Verdict.HUMAN, r.verdict)
    }

    @Test fun `ambiguous result always has confidence 0_5`() {
        val r = DecisionFusionEngine.evaluate(votes(0, 0), noCluster())
        assertEquals(Verdict.HUMAN, r.verdict)
        assertEquals(0.5f, r.confidence, 0.001f)
    }

    // --- Determinism ---

    @Test fun `same inputs produce same verdict on repeated calls`() {
        val v = votes(0, 3)
        val c = noCluster()
        val r1 = DecisionFusionEngine.evaluate(v, c)
        val r2 = DecisionFusionEngine.evaluate(v, c)
        assertEquals(r1.verdict, r2.verdict)
        assertEquals(r1.confidence, r2.confidence, 0.001f)
    }

    // --- Cluster score boost ---

    @Test fun `cluster score boosts ghost votes`() {
        // totalScore = 0.3 + 0.2 = 0.5; boost = (0.5 * 2).toInt() = 1; g=2 -> effective=3 -> GHOST
        val cluster = TierFourMetaAnalysis.ClusterResult(0.3f, 0.2f)
        val r = DecisionFusionEngine.evaluate(votes(0, 2), cluster)
        assertEquals("Ghost with boost should be GHOST", Verdict.GHOST, r.verdict)
        assertEquals(3, r.effectiveGhostVotes)
    }

    // --- STRICT mode ---

    @Test fun `STRICT mode h=0 g=2 returns GHOST (threshold is 2)`() {
        val r = DecisionFusionEngine.evaluate(votes(0, 2), noCluster(), DecisionFusionEngine.VoteMode.STRICT)
        assertEquals(Verdict.GHOST, r.verdict)
    }

    // --- LENIENT mode ---

    @Test fun `LENIENT mode h=1 g=0 returns HUMAN`() {
        val r = DecisionFusionEngine.evaluate(votes(1, 0), noCluster(), DecisionFusionEngine.VoteMode.LENIENT)
        assertEquals(Verdict.HUMAN, r.verdict)
    }

    @Test fun `LENIENT mode h=0 g=4 returns GHOST`() {
        val r = DecisionFusionEngine.evaluate(votes(0, 4), noCluster(), DecisionFusionEngine.VoteMode.LENIENT)
        assertEquals(Verdict.GHOST, r.verdict)
    }

    // --- GHOST requires humanVotes == 0 ---

    @Test fun `GHOST not returned when humanVotes nonzero even with high ghost votes`() {
        // h=1 below threshold=2 (not HUMAN), g=10 above threshold=3 BUT humanVotes != 0 -> ambiguous -> HUMAN
        val r = DecisionFusionEngine.evaluate(votes(1, 10), noCluster())
        assertEquals(Verdict.HUMAN, r.verdict)
    }
}
