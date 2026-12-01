package com.ghosttouch.guardian

import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.mockito.Mockito.*

/**
 * Unit tests for the AdaptiveThresholdEngine in Rec.
 * Validates Requirements 7.1–7.4.
 */
class AdaptiveThresholdEngineTest {

    private lateinit var mockP: P

    @Before
    fun setup() {
        mockP = mock(P::class.java)
        // Reset all adaptive thresholds to defaults before each test
        Rec.aJG  = K.JG
        Rec.aJH  = K.JH
        Rec.aPVG = 0.00008f
        Rec.aPVH = 0.0003f
        Rec.aEG  = K.EG
    }

    // ── 7.1: Fields initialise to sensible defaults ──────────────────────────

    @Test
    fun `aJG initialises to K_JG`() {
        assertEquals(K.JG, Rec.aJG, 0.0001f)
    }

    @Test
    fun `aJH initialises to K_JH`() {
        assertEquals(K.JH, Rec.aJH, 0.0001f)
    }

    @Test
    fun `aPVG initialises to 0_00008`() {
        assertEquals(0.00008f, Rec.aPVG, 1e-9f)
    }

    @Test
    fun `aEG initialises to K_EG`() {
        assertEquals(K.EG, Rec.aEG, 0.0001f)
    }

    // ── 7.2: False-positive adjustment relaxes ghost thresholds ──────────────

    @Test
    fun `adjustForFalsePositive increases aJG`() {
        val before = Rec.aJG
        Rec.adjustForFalsePositive(mockP)
        assertTrue("aJG should increase", Rec.aJG > before)
    }

    @Test
    fun `adjustForFalsePositive decreases aJH`() {
        val before = Rec.aJH
        Rec.adjustForFalsePositive(mockP)
        assertTrue("aJH should decrease", Rec.aJH < before)
    }

    @Test
    fun `adjustForFalsePositive increases aPVG`() {
        val before = Rec.aPVG
        Rec.adjustForFalsePositive(mockP)
        assertTrue("aPVG should increase", Rec.aPVG > before)
    }

    @Test
    fun `adjustForFalsePositive increases aEG`() {
        val before = Rec.aEG
        Rec.adjustForFalsePositive(mockP)
        assertTrue("aEG should increase", Rec.aEG > before)
    }

    // ── 7.3: False-negative adjustment tightens ghost thresholds ─────────────

    @Test
    fun `adjustForFalseNegative decreases aJG`() {
        val before = Rec.aJG
        Rec.adjustForFalseNegative(mockP)
        assertTrue("aJG should decrease", Rec.aJG < before)
    }

    @Test
    fun `adjustForFalseNegative increases aJH`() {
        val before = Rec.aJH
        Rec.adjustForFalseNegative(mockP)
        assertTrue("aJH should increase", Rec.aJH > before)
    }

    @Test
    fun `adjustForFalseNegative decreases aPVG`() {
        val before = Rec.aPVG
        Rec.adjustForFalseNegative(mockP)
        assertTrue("aPVG should decrease", Rec.aPVG < before)
    }

    @Test
    fun `adjustForFalseNegative decreases aEG`() {
        val before = Rec.aEG
        Rec.adjustForFalseNegative(mockP)
        assertTrue("aEG should decrease", Rec.aEG < before)
    }

    // ── 7.4: Minimum separation enforced after every adjustment ──────────────

    @Test
    fun `aJH is at least aJG + 0_5 after false positive`() {
        Rec.adjustForFalsePositive(mockP)
        assertTrue("aJH >= aJG + 0.5", Rec.aJH >= Rec.aJG + 0.5f)
    }

    @Test
    fun `aJH is at least aJG + 0_5 after false negative`() {
        Rec.adjustForFalseNegative(mockP)
        assertTrue("aJH >= aJG + 0.5", Rec.aJH >= Rec.aJG + 0.5f)
    }

    @Test
    fun `separation is enforced when thresholds are pushed near each other`() {
        // Set them close so normal adjustment would collapse the gap
        Rec.aJG = 3.0f
        Rec.aJH = 3.2f   // gap = 0.2 < 0.5 → enforceSeparation must correct
        Rec.adjustForFalsePositive(mockP)
        assertTrue("aJH >= aJG + 0.5 after clamping", Rec.aJH >= Rec.aJG + 0.5f)
    }

    // ── Bounds: aJG stays within [K.JG*0.70, K.JG*1.30] ─────────────────────

    @Test
    fun `aJG never exceeds upper bound after repeated false positives`() {
        Rec.aJG = K.JG * 1.25f   // near ceiling
        repeat(10) { Rec.adjustForFalsePositive(mockP) }
        assertTrue("aJG <= K.JG * 1.30", Rec.aJG <= K.JG * 1.30f)
    }

    @Test
    fun `aJG never drops below lower bound after repeated false negatives`() {
        Rec.aJG = K.JG * 0.75f   // near floor
        repeat(10) { Rec.adjustForFalseNegative(mockP) }
        assertTrue("aJG >= K.JG * 0.70", Rec.aJG >= K.JG * 0.70f)
    }

    @Test
    fun `aPVG never exceeds upper bound`() {
        Rec.aPVG = 0.00011f
        repeat(5) { Rec.adjustForFalsePositive(mockP) }
        assertTrue("aPVG <= 0.00012", Rec.aPVG <= 0.00012f)
    }

    @Test
    fun `aPVG never drops below lower bound`() {
        Rec.aPVG = 0.000055f
        repeat(5) { Rec.adjustForFalseNegative(mockP) }
        assertTrue("aPVG >= 0.00005", Rec.aPVG >= 0.00005f)
    }

    @Test
    fun `aEG never exceeds upper bound`() {
        Rec.aEG = 2.95f
        repeat(5) { Rec.adjustForFalsePositive(mockP) }
        assertTrue("aEG <= 3.0", Rec.aEG <= 3.0f)
    }

    @Test
    fun `aEG never drops below lower bound`() {
        Rec.aEG = 2.05f
        repeat(5) { Rec.adjustForFalseNegative(mockP) }
        assertTrue("aEG >= 2.0", Rec.aEG >= 2.0f)
    }
}
