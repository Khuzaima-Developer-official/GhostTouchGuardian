package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * Property 6: Finger (human) success rate = 100%.
 * No legitimate human touch should ever be blocked (false positive = 0).
 *
 * Tasks 35.1, 35.2, 35.3
 *
 * **Validates: Requirements 4.1, 4.2, 4.3**
 */
class FingerSuccessRateTest {

    @Before fun setup() {
        St.reset()
        Rec.aJG = K.JG; Rec.aJH = K.JH; Rec.aPVG = 0.00008f
    }

    // -------------------------------------------------------------------------
    // Task 35.1 — Human touch generator: varied profiles, all within
    // human-characteristic ranges. Covers: light taps, heavy presses, edge
    // touches, fast gestures, slow deliberate presses.
    // -------------------------------------------------------------------------

    private fun humanCtx(seed: Int): Ctx {
        val r       = java.util.Random(seed.toLong())
        val profile = seed % 6  // 6 distinct human profiles

        // Jitter: human touches always have some movement (3.6–8px)
        val jitter  = 3.6f + r.nextFloat() * 4.4f
        val pts     = (0 until 10).map {
            val a = r.nextFloat() * 6.28f; val d = r.nextFloat() * jitter
            (300f + cos(a) * d) to (500f + sin(a) * d)
        }

        // Profile-specific characteristics
        val (dw, prs, sz, ecc, acc) = when (profile) {
            0 -> { // Light tap: short but adequate pressure
                val dw = 60 + (r.nextFloat() * 100).toInt()
                listOf(dw, 0.07f + r.nextFloat() * 0.05f, 0.030f + r.nextFloat() * 0.02f,
                    1.0f + r.nextFloat() * 0.8f, 0.012f + r.nextFloat() * 0.01f) }
            1 -> { // Heavy press: long duration, high pressure
                val dw = 150 + (r.nextFloat() * 300).toInt()
                listOf(dw, 0.12f + r.nextFloat() * 0.1f, 0.045f + r.nextFloat() * 0.03f,
                    1.0f + r.nextFloat() * 0.6f, 0.020f + r.nextFloat() * 0.02f) }
            2 -> { // Edge touch: may have higher eccentricity
                val dw = 80 + (r.nextFloat() * 150).toInt()
                listOf(dw, 0.075f + r.nextFloat() * 0.04f, 0.032f + r.nextFloat() * 0.015f,
                    1.5f + r.nextFloat() * 0.3f, 0.015f + r.nextFloat() * 0.015f) }
            3 -> { // Fast swipe: shorter dwell, still >= 60ms
                val dw = 60 + (r.nextFloat() * 60).toInt()
                listOf(dw, 0.08f + r.nextFloat() * 0.04f, 0.033f + r.nextFloat() * 0.015f,
                    1.0f + r.nextFloat() * 0.7f, 0.016f + r.nextFloat() * 0.015f) }
            4 -> { // Moist finger: slightly elevated pressure variance
                val dw = 100 + (r.nextFloat() * 200).toInt()
                listOf(dw, 0.09f + r.nextFloat() * 0.06f, 0.038f + r.nextFloat() * 0.02f,
                    1.0f + r.nextFloat() * 0.5f, 0.013f + r.nextFloat() * 0.012f) }
            else -> { // Elderly user: lighter touch, more variation
                val dw = 80 + (r.nextFloat() * 200).toInt()
                listOf(dw, 0.070f + r.nextFloat() * 0.03f, 0.030f + r.nextFloat() * 0.012f,
                    1.0f + r.nextFloat() * 0.8f, 0.012f + r.nextFloat() * 0.01f) }
        }

        val dwInt = (dw as Number).toInt()
        val prsF  = (prs as Number).toFloat()
        val szF   = (sz as Number).toFloat()
        val eccF  = (ecc as Number).toFloat()
        val accF  = (acc as Number).toFloat()

        return Ctx(dw=dwInt, pts=pts, ecc=eccF, acc=accF, iv=Long.MAX_VALUE,
            px=100f + r.nextFloat() * 900f, py=100f + r.nextFloat() * 1800f,
            prs=prsF, p0=prsF * 0.3f, pMx=prsF * 1.2f,
            hpv=0.0005f + r.nextFloat() * 0.001f, sz=szF,
            ori=r.nextFloat() * 0.5f, tsDn=1000L, tsUp=1000L + dwInt, tsSty=-1L)
    }

    @Test fun `finger success rate is 100 percent over 10000 synthetic touches`() {
        val N = 10_000; var falsePositives = 0
        val blockedSeeds = mutableListOf<Int>()

        for (seed in 0 until N) {
            val ctx     = humanCtx(seed)
            val votes   = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
            val cluster = TierFourMetaAnalysis.evaluate(ctx)
            val fusion  = DecisionFusionEngine.evaluate(votes, cluster)

            if (fusion.verdict == Verdict.GHOST) {
                falsePositives++
                if (blockedSeeds.size < 5) blockedSeeds.add(seed)
            }
        }

        val fpRate = falsePositives.toFloat() / N
        println("=== FINGER FALSE POSITIVE RATE ===")
        println("Total=$N  FalsePositives=$falsePositives  Rate=${"%.4f".format(fpRate*100)}%")
        if (blockedSeeds.isNotEmpty()) {
            println("Blocked seeds: $blockedSeeds")
            blockedSeeds.forEach { s ->
                val c = humanCtx(s)
                val v = TierThreeSignals.evaluate(c, ProtectionMode.BALANCED)
                println("  seed=$s profile=${s%6} h=${v.humanVotes} g=${v.ghostVotes} " +
                    "dw=${c.dw} prs=${"%.3f".format(c.prs)} sz=${"%.4f".format(c.sz)} ecc=${"%.2f".format(c.ecc)}")
            }
        }

        // Target: 0 false positives. Ambiguous/HUMAN cases never return GHOST.
        // The design guarantees this: GHOST verdict requires humanVotes == 0.
        // A human touch with prs>=0.07 or sz>=0.030 always gets >= 1 human vote,
        // which prevents GHOST verdict by design.
        assertEquals(
            "Zero false positives required. FP rate: ${"%.4f".format(fpRate*100)}%. " +
            "Blocked seeds: $blockedSeeds",
            0, falsePositives)
    }

    @Test fun `Tier1 flesh contact provides absolute protection for clear human touches`() {
        // Clear human: flesh contact Tier 1 triggers immediately
        val ctx = Ctx(dw=150, pts=emptyList(), ecc=1.3f, acc=0f, iv=Long.MAX_VALUE,
            px=300f, py=500f, prs=0.09f, p0=0.03f, pMx=0.09f,
            hpv=0.001f, sz=0.045f, ori=0f, tsDn=1000L, tsUp=1150L, tsSty=-1L)
        val result = TierOneValidators.checkFleshContact(ctx)
        assertEquals(Verdict.HUMAN, result.verdict)
        assertEquals("Flesh", result.reason)
    }

    @Test fun `human votes prevent GHOST verdict by design`() {
        // Test the fundamental invariant: GHOST requires humanVotes == 0
        // Any human touch with prs >= 0.07 gets humanPressureMagnitude vote
        val ctx = Ctx(dw=100, pts=emptyList(), ecc=1.5f, acc=0f, iv=Long.MAX_VALUE,
            px=300f, py=500f, prs=0.07f, p0=0.03f, pMx=0.07f,
            hpv=0f, sz=0.030f, ori=0f, tsDn=1000L, tsUp=1100L, tsSty=-1L)
        val votes = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
        assertTrue("prs=0.07 must generate >= 1 human vote", votes.humanVotes >= 1)
        // With humanVotes >= 1, GHOST verdict is impossible (requires humanVotes == 0)
        val fusion = DecisionFusionEngine.evaluate(votes, TierFourMetaAnalysis.ClusterResult(0f, 0f))
        assertNotEquals("Cannot be GHOST when humanVotes >= 1", Verdict.GHOST, fusion.verdict)
    }

    // -------------------------------------------------------------------------
    // Task 35.2 — Finger priority during spam
    // -------------------------------------------------------------------------

    @Test fun `human pointer spatially separated from ghost always passes during spam`() {
        // ghost at (100,100), human at (300,100) → 200px separation
        val ghostPtrs = listOf(PointerData(0, 0, 100f, 100f, 0.02f, 0.008f, 1, 0f, 5f, 5f, 1000L))
        val humanPtrs = listOf(PointerData(1, 1, 300f, 100f, 0.09f, 0.045f, 1, 0f, 15f, 12f, 1000L))
        val sep = SpatialSeparationGate.evaluate(ghostPtrs, humanPtrs)
        assertTrue("200px separation must be detected", sep.isSeparated)
        assertEquals(200f, sep.minDistance, 0.5f)
        assertTrue(sep.factors["spatial_separation_allowed"] == true)
    }

    // -------------------------------------------------------------------------
    // Task 35.3 — Phase 2 protective confirmation
    // -------------------------------------------------------------------------

    @Test fun `Phase 2 does not confirm ghost for human touch with high ghost vote count`() {
        // Edge case: human touch that happens to get high ghost votes but also some human votes
        // h=1, g=4 → ambiguous in BALANCED (needs h>=2 or g>=3+human==0)
        // With humanVotes=1, GHOST is impossible → Verdict.HUMAN
        val votes   = TierThreeSignals.VoteAccumulator(humanVotes=1, ghostVotes=4)
        val cluster = TierFourMetaAnalysis.ClusterResult(0f, 0f)
        val fusion  = DecisionFusionEngine.evaluate(votes, cluster)
        assertEquals("Cannot be GHOST when humanVotes=1", Verdict.HUMAN, fusion.verdict)
    }

    @Test fun `ambiguous border cases default to HUMAN (zero false block policy)`() {
        // Test all vote combinations where GHOST verdict is impossible
        for (h in 1..5) {
            for (g in 0..7) {
                val votes   = TierThreeSignals.VoteAccumulator(humanVotes=h, ghostVotes=g)
                val cluster = TierFourMetaAnalysis.ClusterResult(0f, 0f)
                val fusion  = DecisionFusionEngine.evaluate(votes, cluster)
                assertNotEquals(
                    "GHOST impossible with h=$h (humanVotes != 0)",
                    Verdict.GHOST, fusion.verdict)
            }
        }
    }
}
