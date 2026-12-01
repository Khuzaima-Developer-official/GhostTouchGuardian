package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ProtectionModeThresholdTest {

    /**
     * Reset adaptive thresholds to their defaults before each test so that
     * modifications made by other test classes (e.g. AdaptiveThresholdTest)
     * in the same JVM process do not affect our threshold boundary assertions.
     */
    @Before
    fun resetAdaptiveThresholds() {
        Rec.aJG = K.JG   // 2.8f
        Rec.aJH = K.JH   // 3.5f
    }

    /**
     * Helper: builds a Ctx whose spatial jitter (sj()) equals `jitter`.
     *
     * Four symmetric points (-j,0), (j,0), (0,-j), (0,j) around origin:
     *   mean = (0,0)
     *   SS   = j²+j²+j²+j² = 4j²
     *   RMS  = sqrt(4j²/4)  = j
     *
     * dw=100 satisfies the K.DL=60 guard in ghostJitter / ghostPressureVariance.
     */
    private fun makeCtxWithJitter(jitter: Float, dw: Int = 100): Ctx {
        val pts = listOf(-jitter to 0f, jitter to 0f, 0f to -jitter, 0f to jitter)
        return Ctx(
            dw   = dw,
            pts  = pts,
            ecc  = 2.0f,
            acc  = 0f,
            iv   = Long.MAX_VALUE,
            px   = 0f,
            py   = 0f,
            prs  = 0f,
            p0   = 0f,
            pMx  = 0f,
            hpv  = 0f,
            sz   = 0f,
            ori  = 0f,
            tsDn = 0L,
            tsUp = 100L,
            tsSty = -1L
        )
    }

    // =========================================================================
    // Leak-prevention factor (jitter_ghost) tests
    // =========================================================================

    /**
     * Jitter = 3.0px sits between LENIENT threshold (1.96) and STRICT threshold (3.64):
     *   BALANCED: 2.8 * 1.0 = 2.8  → 3.0 > 2.8 → NOT ghost
     *   STRICT:   2.8 * 1.3 = 3.64 → 3.0 < 3.64 → ghost
     *   LENIENT:  2.8 * 0.7 = 1.96 → 3.0 > 1.96 → NOT ghost
     */
    @Test
    fun `jitter 3_0px - ghost in STRICT only`() {
        val ctx = makeCtxWithJitter(3.0f)
        val balanced = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
        val strict   = TierThreeSignals.evaluate(ctx, ProtectionMode.STRICT)
        val lenient  = TierThreeSignals.evaluate(ctx, ProtectionMode.LENIENT)

        assertFalse("BALANCED: jitter 3.0 should NOT be ghost (threshold 2.8)",
            balanced.factors["jitter_ghost"] == true)
        assertTrue("STRICT: jitter 3.0 should be ghost (threshold 3.64)",
            strict.factors["jitter_ghost"] == true)
        assertFalse("LENIENT: jitter 3.0 should NOT be ghost (threshold 1.96)",
            lenient.factors["jitter_ghost"] == true)
    }

    /**
     * Jitter = 1.5px is below every mode's threshold (min is LENIENT at 1.96):
     * All modes classify it as ghost.
     */
    @Test
    fun `jitter 1_5px - ghost in all modes`() {
        val ctx = makeCtxWithJitter(1.5f)
        val balanced = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
        val strict   = TierThreeSignals.evaluate(ctx, ProtectionMode.STRICT)
        val lenient  = TierThreeSignals.evaluate(ctx, ProtectionMode.LENIENT)

        assertTrue("BALANCED ghost", balanced.factors["jitter_ghost"] == true)
        assertTrue("STRICT ghost",   strict.factors["jitter_ghost"] == true)
        assertTrue("LENIENT ghost",  lenient.factors["jitter_ghost"] == true)
    }

    /**
     * Jitter = 4.0px exceeds the highest threshold (STRICT at 3.64):
     * No mode classifies it as ghost.
     */
    @Test
    fun `jitter 4_0px - NOT ghost in any mode`() {
        val ctx = makeCtxWithJitter(4.0f)
        val balanced = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
        val strict   = TierThreeSignals.evaluate(ctx, ProtectionMode.STRICT)
        val lenient  = TierThreeSignals.evaluate(ctx, ProtectionMode.LENIENT)

        assertFalse("BALANCED: jitter 4.0 should NOT be ghost",
            balanced.factors["jitter_ghost"] == true)
        assertFalse("STRICT: jitter 4.0 should NOT be ghost (threshold 3.64)",
            strict.factors["jitter_ghost"] == true)
        assertFalse("LENIENT: jitter 4.0 should NOT be ghost",
            lenient.factors["jitter_ghost"] == true)
    }

    /**
     * Jitter = 2.5px is below BALANCED (2.8) and STRICT (3.64), above LENIENT (1.96):
     *   BALANCED → ghost, STRICT → ghost, LENIENT → NOT ghost.
     */
    @Test
    fun `jitter 2_5px - ghost in BALANCED and STRICT, NOT ghost in LENIENT`() {
        val ctx = makeCtxWithJitter(2.5f)
        val balanced = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
        val strict   = TierThreeSignals.evaluate(ctx, ProtectionMode.STRICT)
        val lenient  = TierThreeSignals.evaluate(ctx, ProtectionMode.LENIENT)

        assertTrue("BALANCED: jitter 2.5 should be ghost (threshold 2.8)",
            balanced.factors["jitter_ghost"] == true)
        assertTrue("STRICT: jitter 2.5 should be ghost (threshold 3.64)",
            strict.factors["jitter_ghost"] == true)
        assertFalse("LENIENT: jitter 2.5 should NOT be ghost (threshold 1.96)",
            lenient.factors["jitter_ghost"] == true)
    }

    // =========================================================================
    // ProtectionMode enum tests
    // =========================================================================

    @Test
    fun `ProtectionMode fromString is case-insensitive`() {
        assertEquals(ProtectionMode.BALANCED, ProtectionMode.fromString("balanced"))
        assertEquals(ProtectionMode.STRICT,   ProtectionMode.fromString("STRICT"))
        assertEquals(ProtectionMode.LENIENT,  ProtectionMode.fromString("Lenient"))
        assertEquals(ProtectionMode.TRAINING, ProtectionMode.fromString("training"))
    }

    @Test
    fun `ProtectionMode fromString defaults to BALANCED for unknown`() {
        assertEquals(ProtectionMode.BALANCED, ProtectionMode.fromString("unknown_mode"))
        assertEquals(ProtectionMode.BALANCED, ProtectionMode.fromString(""))
    }

    @Test
    fun `all modes have distinct leakPreventionFactors`() {
        val factors = ProtectionMode.entries.map { it.leakPreventionFactor }.toSet()
        assertTrue("Modes should have different leak prevention factors", factors.size > 1)
    }

    // =========================================================================
    // Phase 2 confidence threshold tests
    // =========================================================================

    @Test
    fun `Phase 2 thresholds are ordered STRICT greater than BALANCED greater than LENIENT`() {
        assertTrue(
            "STRICT phase2 threshold should exceed BALANCED",
            ProtectionMode.STRICT.phase2ConfidenceThreshold >
            ProtectionMode.BALANCED.phase2ConfidenceThreshold
        )
        assertTrue(
            "BALANCED phase2 threshold should exceed LENIENT",
            ProtectionMode.BALANCED.phase2ConfidenceThreshold >
            ProtectionMode.LENIENT.phase2ConfidenceThreshold
        )
    }

    @Test
    fun `TRAINING mode has the lowest phase 2 threshold`() {
        assertTrue(
            "TRAINING phase2 threshold should be <= LENIENT",
            ProtectionMode.TRAINING.phase2ConfidenceThreshold <=
            ProtectionMode.LENIENT.phase2ConfidenceThreshold
        )
    }
}
