package com.ghosttouch.guardian

import android.view.MotionEvent
import org.junit.Test
import org.junit.Assert.*
import org.mockito.Mockito.*

/**
 * Property tests for Tier 1 validators.
 *
 * **Validates: Requirements 4.2**
 * Property 1: Tier 1 bypass completeness — if any single Tier 1 condition is
 * satisfied, the validator returns HUMAN.
 */
class TierOnePropertyTest {

    // -------------------------------------------------------------------------
    // Helper
    // -------------------------------------------------------------------------

    private fun makeCtx(
        sz: Float = 0f,
        prs: Float = 0f,
        ecc: Float = 2.0f,
        acc: Float = 0f,
        dw: Int = 10,
        pMx: Float = 0f,
        p0: Float = 0f,
        tsDn: Long = 100L,
        tsUp: Long = 110L
    ): Ctx = Ctx(
        dw = dw, pts = emptyList(), ecc = ecc, acc = acc, iv = Long.MAX_VALUE,
        px = 500f, py = 500f, prs = prs, p0 = p0, pMx = pMx, hpv = 0f,
        sz = sz, ori = 0f, tsDn = tsDn, tsUp = tsUp, tsSty = -1L
    )

    // -------------------------------------------------------------------------
    // Safe zone tests
    // -------------------------------------------------------------------------

    @Test
    fun `test 1 - safe zone hit returns HUMAN with reason SafeZone`() {
        val zone = Z(0f, 0f, 1000f, 1000f)
        val result = TierOneValidators.checkSafeZone(500f, 500f, listOf(zone))
        assertEquals(Verdict.HUMAN, result.verdict)
        assertTrue("Reason should contain 'SafeZone'", result.reason.contains("SafeZone"))
    }

    @Test
    fun `test 2 - safe zone miss returns UNKNOWN`() {
        val zone = Z(0f, 0f, 100f, 100f)
        val result = TierOneValidators.checkSafeZone(500f, 500f, listOf(zone))
        assertEquals(Verdict.UNKNOWN, result.verdict)
    }

    @Test
    fun `test 3 - point inside any of multiple zones returns HUMAN`() {
        // Point in first zone
        val zones = listOf(Z(0f, 0f, 100f, 100f), Z(200f, 200f, 100f, 100f))
        assertEquals(Verdict.HUMAN, TierOneValidators.checkSafeZone(50f, 50f, zones).verdict)

        // Point in second zone
        assertEquals(Verdict.HUMAN, TierOneValidators.checkSafeZone(250f, 250f, zones).verdict)

        // Point outside all zones
        assertEquals(Verdict.UNKNOWN, TierOneValidators.checkSafeZone(150f, 150f, zones).verdict)

        // Edge point exactly on boundary of first zone
        assertEquals(Verdict.HUMAN, TierOneValidators.checkSafeZone(100f, 100f, zones).verdict)

        // Empty zone list returns UNKNOWN
        assertEquals(Verdict.UNKNOWN, TierOneValidators.checkSafeZone(50f, 50f, emptyList()).verdict)
    }

    // -------------------------------------------------------------------------
    // Flesh contact tests
    // -------------------------------------------------------------------------

    @Test
    fun `test 4 - flesh contact with large size and high pressure returns HUMAN`() {
        // sz=0.035 >= K.SH(0.030), prs=0.08 >= K.PH(0.07), ecc=1.5 < 1.9
        val ctx = makeCtx(sz = 0.035f, prs = 0.08f, ecc = 1.5f)
        val result = TierOneValidators.checkFleshContact(ctx)
        assertEquals(Verdict.HUMAN, result.verdict)
        assertTrue("Reason should contain 'Flesh'", result.reason.contains("Flesh"))
    }

    @Test
    fun `test 5 - flesh contact fails if size below threshold`() {
        // sz=0.010 < K.SH(0.030)
        val ctx = makeCtx(sz = 0.010f, prs = 0.08f, ecc = 1.5f)
        assertEquals(Verdict.UNKNOWN, TierOneValidators.checkFleshContact(ctx).verdict)
    }

    @Test
    fun `test 6 - flesh contact fails if pressure below threshold`() {
        // prs=0.05 < K.PH(0.07)
        val ctx = makeCtx(sz = 0.035f, prs = 0.05f, ecc = 1.5f)
        assertEquals(Verdict.UNKNOWN, TierOneValidators.checkFleshContact(ctx).verdict)
    }

    // -------------------------------------------------------------------------
    // Pressure ramp tests
    // -------------------------------------------------------------------------

    @Test
    fun `test 7 - pressure ramp passes at exact threshold slope`() {
        // slope = (pMx - p0) / dw = (0.15 - 0.07) / 100 = 0.0008 = K.PST
        val ctx = makeCtx(dw = 100, pMx = 0.15f, p0 = 0.07f)
        assertEquals(Verdict.HUMAN, TierOneValidators.checkPressureRamp(ctx).verdict)
    }

    @Test
    fun `test 8 - pressure ramp fails when dw below DL threshold`() {
        // dw=30 < K.DL(60) → guard fails regardless of slope
        val ctx = makeCtx(dw = 30, pMx = 0.15f, p0 = 0.07f)
        assertEquals(Verdict.UNKNOWN, TierOneValidators.checkPressureRamp(ctx).verdict)
    }

    // -------------------------------------------------------------------------
    // Stylus tool type tests
    // -------------------------------------------------------------------------

    @Test
    fun `test 9 - stylus tool type returns HUMAN with reason Stylus`() {
        val event = mock(MotionEvent::class.java)
        `when`(event.getToolType(0)).thenReturn(MotionEvent.TOOL_TYPE_STYLUS)
        `when`(event.eventTime).thenReturn(1000L)

        val result = TierOneValidators.checkStylusToolType(event, 0)
        assertEquals(Verdict.HUMAN, result.verdict)
        assertTrue("Reason should contain 'Stylus'", result.reason.contains("Stylus"))
    }

    @Test
    fun `test 10 - finger tool type returns UNKNOWN from stylus check`() {
        val event = mock(MotionEvent::class.java)
        `when`(event.getToolType(0)).thenReturn(MotionEvent.TOOL_TYPE_FINGER)

        val result = TierOneValidators.checkStylusToolType(event, 0)
        assertEquals(Verdict.UNKNOWN, result.verdict)
    }
}
