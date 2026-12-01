package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.sqrt

/**
 * Unit tests for Tier 3 voting signals — signal independence and boundary values.
 *
 * Each test verifies that a specific signal fires (or doesn't fire) only for the
 * correct input values, while all other inputs are set to neutral/ambiguous values.
 */
class Tier3VotingTest {

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    /**
     * Generate a list of points with the given count and RMS jitter.
     * Points are arranged in a circle of radius r around (100, 100) so the
     * computed sj() equals r exactly.
     */
    private fun generatePoints(count: Int, jitter: Float): List<Pair<Float, Float>> {
        if (count == 0) return emptyList()
        val points = mutableListOf<Pair<Float, Float>>()
        val step = (2 * Math.PI / count).toFloat()
        for (i in 0 until count) {
            val angle = i * step
            points.add(
                100f + jitter * kotlin.math.cos(angle.toDouble()).toFloat() to
                100f + jitter * kotlin.math.sin(angle.toDouble()).toFloat()
            )
        }
        return points
    }

    /**
     * Neutral context: all values in ambiguous mid-range so no Tier 3 signal fires
     * on its own. We adjust individual fields per test.
     *
     * Jitter: 5 points at radius 5px.  sj() result is ~5px.
     *   aJH ≈ K.JH = 3.5 → 5% margin zone = [3.325, 3.675]; 5px is above that → humanJitter fires.
     *   aJG ≈ K.JG = 2.8 → 5% margin zone = [2.66, 2.94]; 5px is above that → ghostJitter does NOT fire.
     *   So for a neutral jitter, we set jitter = 4.0 (above human margin = fires humanJitter).
     *   That's not "neutral" for humanVotes. Use fewer points to get -1 (insufficient).
     *
     * To avoid ANY jitter vote, we pass fewer than 4 points so sj() returns -1f.
     */
    private fun neutralCtx() = Ctx(
        dw = 200,
        pts = emptyList(),           // < 4 points → sj() = -1f → no jitter vote
        ecc = 1.9f,                  // between human (<1.85) and ghost (>2.4)
        acc = 0.012f,                // >= 60% of K.AT(0.016) → humanPartialAccel fires, keep it here
        iv = Long.MAX_VALUE,
        px = 500f, py = 500f,
        prs = 0.055f,                // between ghost (<0.040) and human (>=0.07)
        p0 = 0.03f, pMx = 0.055f,
        hpv = 0.00015f,              // between ghost (<0.00008) and human (>0.0003)
        sz = 0.020f,                 // between ghost (<0.017) and human (>=0.023)
        ori = 0.1f,
        tsDn = 100L, tsUp = 300L,
        tsSty = -1L
    )

    @Before
    fun setUp() {
        St.reset()
        MarginTolerance.reset()
        Rec.aJG = K.JG
        Rec.aJH = K.JH
    }

    // -------------------------------------------------------------------------
    // Ghost duration signal
    // -------------------------------------------------------------------------

    @Test
    fun `ghost duration dw=59 fires ghostVotes and sets duration_ghost factor`() {
        val ctx = neutralCtx().copy(dw = 59)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostDuration(ctx, acc)
        assertTrue("ghostVotes should be >= 1", acc.ghostVotes >= 1)
        assertEquals(true, acc.factors["duration_ghost"])
    }

    @Test
    fun `ghost duration dw=60 does NOT fire ghost vote`() {
        val ctx = neutralCtx().copy(dw = 60)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostDuration(ctx, acc)
        assertEquals(0, acc.ghostVotes)
        assertNull("duration_ghost should not be set", acc.factors["duration_ghost"])
    }

    // -------------------------------------------------------------------------
    // Human eccentricity signal
    // -------------------------------------------------------------------------

    @Test
    fun `human eccentricity ecc=1_84 fires humanVotes and sets eccentricity_human factor`() {
        val ctx = neutralCtx().copy(ecc = 1.84f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.humanEccentricity(ctx, acc)
        assertTrue("humanVotes should be >= 1", acc.humanVotes >= 1)
        assertEquals(true, acc.factors["eccentricity_human"])
    }

    @Test
    fun `human eccentricity ecc=1_85 does NOT fire human vote`() {
        val ctx = neutralCtx().copy(ecc = 1.85f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.humanEccentricity(ctx, acc)
        assertEquals(0, acc.humanVotes)
    }

    // -------------------------------------------------------------------------
    // Ghost eccentricity signal
    // -------------------------------------------------------------------------

    @Test
    fun `ghost eccentricity ecc=2_41 fires ghostVotes`() {
        val ctx = neutralCtx().copy(ecc = 2.41f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostEccentricity(ctx, acc)
        assertTrue("ghostVotes should be >= 1", acc.ghostVotes >= 1)
    }

    @Test
    fun `ghost eccentricity ecc=2_40 does NOT fire ghost vote boundary is strictly above K_EG`() {
        // K.EG = 2.4; condition is ctx.ecc > K.EG, so exactly 2.4 does NOT fire
        val ctx = neutralCtx().copy(ecc = K.EG)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostEccentricity(ctx, acc)
        assertEquals(0, acc.ghostVotes)
    }

    // -------------------------------------------------------------------------
    // Human pressure magnitude signal
    // -------------------------------------------------------------------------

    @Test
    fun `human pressure magnitude prs=0_07 fires humanVotes`() {
        val ctx = neutralCtx().copy(prs = 0.07f)  // exactly K.PH
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.humanPressureMagnitude(ctx, acc)
        assertTrue("humanVotes should be >= 1", acc.humanVotes >= 1)
    }

    @Test
    fun `human pressure magnitude prs=0_069 does NOT fire human vote`() {
        val ctx = neutralCtx().copy(prs = 0.069f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.humanPressureMagnitude(ctx, acc)
        assertEquals(0, acc.humanVotes)
    }

    // -------------------------------------------------------------------------
    // Ghost pressure magnitude signal
    // -------------------------------------------------------------------------

    @Test
    fun `ghost pressure magnitude prs=0_039 fires ghostVotes`() {
        val ctx = neutralCtx().copy(prs = 0.039f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostPressureMagnitude(ctx, acc)
        assertTrue("ghostVotes should be >= 1", acc.ghostVotes >= 1)
    }

    @Test
    fun `ghost pressure magnitude prs=0_040 does NOT fire ghost vote boundary is strictly below 0_040`() {
        val ctx = neutralCtx().copy(prs = 0.040f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostPressureMagnitude(ctx, acc)
        assertEquals(0, acc.ghostVotes)
    }

    // -------------------------------------------------------------------------
    // Human size signal
    // -------------------------------------------------------------------------

    @Test
    fun `human size sz=0_023 fires humanVotes`() {
        val ctx = neutralCtx().copy(sz = 0.023f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.humanSize(ctx, acc)
        assertTrue("humanVotes should be >= 1", acc.humanVotes >= 1)
    }

    @Test
    fun `human size sz=0_022 does NOT fire human vote`() {
        val ctx = neutralCtx().copy(sz = 0.022f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.humanSize(ctx, acc)
        assertEquals(0, acc.humanVotes)
    }

    // -------------------------------------------------------------------------
    // Ghost size signal
    // -------------------------------------------------------------------------

    @Test
    fun `ghost size sz=0_016 fires ghostVotes`() {
        val ctx = neutralCtx().copy(sz = 0.016f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostSize(ctx, acc)
        assertTrue("ghostVotes should be >= 1", acc.ghostVotes >= 1)
    }

    @Test
    fun `ghost size sz=0_017 does NOT fire ghost vote boundary is strictly below 0_017`() {
        val ctx = neutralCtx().copy(sz = 0.017f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostSize(ctx, acc)
        assertEquals(0, acc.ghostVotes)
    }

    // -------------------------------------------------------------------------
    // Weak accelerometer ghost signal
    // -------------------------------------------------------------------------

    @Test
    fun `weak accel ghost acc=0_005 fires ghostVotes`() {
        val ctx = neutralCtx().copy(acc = 0.005f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostWeakAccel(ctx, acc)
        assertTrue("ghostVotes should be >= 1", acc.ghostVotes >= 1)
    }

    @Test
    fun `weak accel ghost acc=0_006 does NOT fire ghost vote boundary is strictly below 0_006`() {
        val ctx = neutralCtx().copy(acc = 0.006f)
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostWeakAccel(ctx, acc)
        assertEquals(0, acc.ghostVotes)
    }

    // -------------------------------------------------------------------------
    // Orientation variance ghost signal — reads St.oriVar()
    // -------------------------------------------------------------------------

    @Test
    fun `ghost orientation variance ov above 0_06 does NOT fire ghost vote`() {
        // Push 10 orientation values with large variance > 0.06
        St.reset()
        // Push values alternating 0.0 and 1.0 → variance ≈ 0.25
        for (i in 0 until 10) St.pushOri(if (i % 2 == 0) 0.0f else 1.0f)

        val ctx = neutralCtx()
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostOrientationVariance(ctx, acc)
        assertEquals("ov > 0.06 should produce 0 ghost votes", 0, acc.ghostVotes)
    }

    @Test
    fun `ghost orientation variance ov in 0_to_0_059 fires ghostVotes`() {
        // Push 10 nearly-identical values → low variance < 0.06
        St.reset()
        for (i in 0 until 10) St.pushOri(0.5f + i * 0.001f)   // tiny variation → ov ≈ 0.0

        val oriVar = St.oriVar()
        assertTrue("oriVar should be < 0.06 for this setup, got $oriVar", oriVar < 0.06f)

        val ctx = neutralCtx()
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostOrientationVariance(ctx, acc)
        assertTrue("ghostVotes should be >= 1 when ov < 0.06", acc.ghostVotes >= 1)
    }

    @Test
    fun `ghost orientation variance with fewer than 5 samples returns sentinel 999f — no vote`() {
        // St with < 5 samples returns 999f sentinel; condition ov >= 0f guards it
        St.reset()
        for (i in 0 until 4) St.pushOri(0.1f)

        val ctx = neutralCtx()
        val acc = TierThreeSignals.VoteAccumulator()
        TierThreeSignals.ghostOrientationVariance(ctx, acc)
        assertEquals("Sentinel 999f should not fire ghost vote", 0, acc.ghostVotes)
    }

    // -------------------------------------------------------------------------
    // Vote counting accuracy with neutral context
    // -------------------------------------------------------------------------

    @Test
    fun `neutral ctx has predictable humanVotes and ghostVotes from full evaluate`() {
        // neutralCtx() with acc=0.012:
        //   humanPartialAccel: 0.012 >= 0.016 * 0.60 = 0.0096 → YES (+1 human)
        //   humanPressureMagnitude: prs=0.055 < 0.07 → NO
        //   humanSize: sz=0.020 < 0.023 → NO
        //   humanPartialFlesh: sz=0.020 < 0.023 → NO
        //   humanEccentricity: ecc=1.9 >= 1.85 → NO
        //   humanPressureVariance: hpv=0.00015 < 0.0003 → NO
        //   humanJitter: pts empty → sj=-1 → NO
        //   ghostDuration: dw=200 >= 60 → NO
        //   ghostEccentricity: ecc=1.9 <= 2.4 → NO
        //   ghostPressureMagnitude: prs=0.055 >= 0.040 → NO
        //   ghostSize: sz=0.020 >= 0.017 → NO
        //   ghostWeakAccel: acc=0.012 >= 0.006 → NO
        //   ghostPressureVariance: hpv=0.00015 >= 0.00008 → NO
        //   ghostJitter: pts empty → sj=-1 → NO
        //   ghostOrientationVariance: St fresh → < 5 samples → sentinel → NO
        St.reset()
        val ctx = neutralCtx()
        val votes = TierThreeSignals.evaluate(ctx)

        // Only humanPartialAccel should fire → humanVotes == 1, ghostVotes == 0
        assertEquals("Expected exactly 1 humanVote from neutralCtx", 1, votes.humanVotes)
        assertEquals("Expected 0 ghostVotes from neutralCtx", 0, votes.ghostVotes)
    }
}
