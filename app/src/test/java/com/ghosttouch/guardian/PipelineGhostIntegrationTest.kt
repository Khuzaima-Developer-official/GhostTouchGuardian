package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Task 33.1 — Integration test: known ghost touch through the full Tier 1 → Tier 4 → Fusion pipeline.
 *
 * Ghost touch profile:
 *  - Spatial jitter: 1.5px   (well below aJG=2.8)
 *  - Duration:       45ms    (< 60ms → ghost duration signal)
 *  - Pressure:       0.030   (< 0.040 → ghost pressure)
 *  - Size:           0.012   (< 0.017 → ghost size)
 *  - Eccentricity:   2.8     (> 2.4 → ghost eccentricity)
 *  - Accelerometer:  0.003   (< 0.006 → weak accel ghost)
 *  - Pressure variance: 0.00005 (< 0.00008 — ghost hpv, requires dw >= K.DL so only fires when dw >= 60)
 *  - Interval:       500ms   (no burst)
 *  - No safe zones
 */
class PipelineGhostIntegrationTest {

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * Generates points arranged in a circle to produce exactly the requested
     * RMS jitter (sj() result equals radius).
     */
    private fun pointsWithJitter(count: Int, jitter: Float): List<Pair<Float, Float>> {
        val step = (2.0 * Math.PI / count).toFloat()
        return (0 until count).map { i ->
            val angle = i * step
            100f + jitter * kotlin.math.cos(angle.toDouble()).toFloat() to
            100f + jitter * kotlin.math.sin(angle.toDouble()).toFloat()
        }
    }

    /**
     * Builds a ghost-characteristic Ctx.
     *
     * - dw = 45ms  → triggers ghostDuration
     * - jitter ≈ 1.5px with 10 points → triggers ghostJitter (and ghostPressureVariance blocked
     *   since dw=45 < K.DL=60, so we set dw=65 for a variant to test hpv if needed).
     *   For the base ghost, dw=45 means ghostPressureVariance requires dw>=60 → won't fire.
     *   We'll still get enough ghost votes from the other signals.
     */
    private fun ghostCtx(): Ctx = Ctx(
        dw    = 45,
        pts   = pointsWithJitter(10, 1.5f),   // sj ≈ 1.5px ≤ aJG=2.8 AND dw<K.DL → ghostJitter won't fire
        ecc   = 2.8f,                           // > K.EG=2.4 → ghostEccentricity fires
        acc   = 0.003f,                          // < 0.006 → ghostWeakAccel fires
        iv    = 500L,                            // no burst
        px    = 500f, py = 500f,
        prs   = 0.030f,                          // < 0.040 → ghostPressureMagnitude fires
        p0    = 0.028f, pMx = 0.032f,
        hpv   = 0.00005f,                        // < 0.00008 — won't fire since dw=45<K.DL=60
        sz    = 0.012f,                          // < 0.017 → ghostSize fires
        ori   = 0.1f,
        tsDn  = 1000L, tsUp = 1045L,
        tsSty = -1L                              // no stylus
    )

    @Before
    fun setUp() {
        St.reset()
        MarginTolerance.reset()
        Rec.aJG = K.JG   // 2.8
        Rec.aJH = K.JH   // 3.5
        TierTwoValidators.onScreenOn()
    }

    // -------------------------------------------------------------------------
    // Test 1: Clear ghost → Tier 3 produces enough ghost votes → Fusion = GHOST
    // -------------------------------------------------------------------------

    @Test
    fun `ghost profile passes through Tier3 and Fusion to produce GHOST verdict`() {
        val ctx = ghostCtx()

        // Confirm Tier 1 and Tier 2 do not intercept (no safe zones, screen on, no burst)
        // dw=45 < K.DL=60: ghost jitter won't fire, but we have eccentricity, weak accel,
        // pressure magnitude, size → that's already 4 ghost votes.

        val votes = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)

        // Ghost signals that should fire:
        // - ghostDuration:         dw=45 < 60               → +1 g
        // - ghostEccentricity:     ecc=2.8 > 2.4            → +1 g
        // - ghostWeakAccel:        acc=0.003 < 0.006         → +1 g
        // - ghostPressureMagnitude: prs=0.030 < 0.040        → +1 g
        // - ghostSize:             sz=0.012 < 0.017          → +1 g
        // Total ghost votes ≥ 5; human votes should be 0 (all human signals fail)
        assertTrue("Expected ≥ 3 ghost votes, got ${votes.ghostVotes}", votes.ghostVotes >= 3)
        assertEquals("Expected 0 human votes for clear ghost profile", 0, votes.humanVotes)

        // Fusion with BALANCED mode (K.GT=3, K.HT=2)
        val cluster = TierFourMetaAnalysis.evaluate(ctx)
        val fusion  = DecisionFusionEngine.evaluate(
            votes, cluster,
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = false
        )

        assertEquals("Full pipeline must return GHOST for clear ghost profile",
            Verdict.GHOST, fusion.verdict)
        assertFalse("requiresPhase2 must be false for clear GHOST", fusion.requiresPhase2)
    }

    // -------------------------------------------------------------------------
    // Test 2: Same profile is classified as GHOST in all 3 modes
    // -------------------------------------------------------------------------

    @Test
    fun `clear ghost is GHOST in BALANCED mode`() {
        val ctx    = ghostCtx()
        val votes  = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
        val cluster = TierFourMetaAnalysis.evaluate(ctx)
        val fusion = DecisionFusionEngine.evaluate(
            votes, cluster,
            mode       = DecisionFusionEngine.VoteMode.BALANCED,
            spamActive = false
        )
        assertEquals("BALANCED: clear ghost must be GHOST", Verdict.GHOST, fusion.verdict)
    }

    @Test
    fun `clear ghost is GHOST in STRICT mode`() {
        // STRICT threshold: G >= 2 (lower) so easier to get GHOST
        val ctx    = ghostCtx()
        val votes  = TierThreeSignals.evaluate(ctx, ProtectionMode.STRICT)
        val cluster = TierFourMetaAnalysis.evaluate(ctx)
        val fusion = DecisionFusionEngine.evaluate(
            votes, cluster,
            mode       = DecisionFusionEngine.VoteMode.STRICT,
            spamActive = false
        )
        assertEquals("STRICT: clear ghost must be GHOST", Verdict.GHOST, fusion.verdict)
    }

    @Test
    fun `clear ghost is GHOST in LENIENT mode`() {
        // LENIENT threshold: G >= 4 (higher) — still must be GHOST if we have ≥ 5 votes
        val ctx    = ghostCtx()
        val votes  = TierThreeSignals.evaluate(ctx, ProtectionMode.LENIENT)
        val cluster = TierFourMetaAnalysis.evaluate(ctx)
        val fusion = DecisionFusionEngine.evaluate(
            votes, cluster,
            mode       = DecisionFusionEngine.VoteMode.LENIENT,
            spamActive = false
        )
        assertEquals("LENIENT: clear ghost must still be GHOST (≥5 ghost votes)",
            Verdict.GHOST, fusion.verdict)
    }

    // -------------------------------------------------------------------------
    // Test 3: Ghost with dw ≥ K.DL so ghostJitter AND ghostPressureVariance also fire
    // -------------------------------------------------------------------------

    @Test
    fun `ghost with dw=65 triggers ghostJitter and ghostPressureVariance too`() {
        val ctx = ghostCtx().copy(
            dw   = 65,       // ≥ K.DL=60 → ghostJitter and ghostPressureVariance can fire
            pts  = pointsWithJitter(10, 1.5f),  // sj≈1.5px ≤ aJG=2.8 → ghostJitter fires
            hpv  = 0.00005f  // < 0.00008 → ghostPressureVariance fires when dw≥DL
        )

        val votes = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
        assertTrue("Expected ≥ 5 ghost votes with dw=65", votes.ghostVotes >= 5)
        assertEquals("Expected 0 human votes", 0, votes.humanVotes)

        val cluster = TierFourMetaAnalysis.evaluate(ctx)
        val fusion  = DecisionFusionEngine.evaluate(
            votes, cluster,
            DecisionFusionEngine.VoteMode.BALANCED
        )
        assertEquals("Full pipeline returns GHOST", Verdict.GHOST, fusion.verdict)
    }

    // -------------------------------------------------------------------------
    // Test 4: Ghost touch not in safe zone bypasses Tier 1
    // -------------------------------------------------------------------------

    @Test
    fun `ghost touch not in any safe zone is not intercepted by Tier1 safe zone check`() {
        val ctx    = ghostCtx()
        val zones  = listOf(Z(0f, 0f, 100f, 100f))   // zone is at top-left; touch at (500,500)
        val t1     = TierOneValidators.checkSafeZone(ctx.px, ctx.py, zones)
        assertEquals("Touch outside safe zone must return UNKNOWN from Tier 1",
            Verdict.UNKNOWN, t1.verdict)
    }

    // -------------------------------------------------------------------------
    // Test 5: Tier 1 flesh check rejects ghost profile
    // -------------------------------------------------------------------------

    @Test
    fun `ghost profile fails Tier1 flesh check (sz and prs both below thresholds)`() {
        val ctx = ghostCtx()
        val t1  = TierOneValidators.checkFleshContact(ctx)
        assertEquals("Ghost profile must not trigger flesh contact HUMAN verdict",
            Verdict.UNKNOWN, t1.verdict)
    }
}
