package com.ghosttouch.guardian

import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.*

/**
 * Unit tests for Tier 1 validators — boundary values and edge cases not
 * already covered by TierOnePropertyTest.
 */
class Tier1ValidatorsTest {

    // MotionEvent tool type constants (avoid android.jar stub dependency)
    private val TOOL_TYPE_FINGER = 1
    private val TOOL_TYPE_STYLUS = 2

    private fun makeCtx(
        sz: Float = 0f,
        prs: Float = 0f,
        ecc: Float = 2.0f,
        acc: Float = 0f,
        dw: Int = 100,
        pMx: Float = 0f,
        p0: Float = 0f,
        tsDn: Long = 100L,
        tsUp: Long = 200L
    ) = Ctx(
        dw = dw, pts = emptyList(), ecc = ecc, acc = acc, iv = Long.MAX_VALUE,
        px = 500f, py = 500f, prs = prs, p0 = p0, pMx = pMx, hpv = 0f,
        sz = sz, ori = 0f, tsDn = tsDn, tsUp = tsUp, tsSty = -1L
    )

    @Before
    fun setUp() {
        St.reset()
        StylusMonitor.reset()
    }

    // -------------------------------------------------------------------------
    // Accelerometer impact — boundary at confidence=0.70
    // -------------------------------------------------------------------------

    /**
     * analyzeImpact returns confidence >= 0.70 when steady baseline + spike during.
     * We fake a Sen whose analyzeImpact returns the right confidence by using a subclass
     * that overrides the method via a fake inner class — not possible without DI.
     * Instead we use Mockito to mock Sen.
     */
    @Test
    fun `accelerometer impact confidence exactly 0_70 returns HUMAN`() {
        // Sen.analyzeImpact is called by checkAccelerometerImpact.
        // We mock Sen so analyzeImpact returns confidence=0.70.
        val sen = mock(Sen::class.java)
        val impact = ImpactAnalysis(peak = 0.016f, hasSteadyBaseline = true, hasSharpSpike = false, confidence = 0.70f)
        `when`(sen.analyzeImpact(anyLong(), anyLong())).thenReturn(impact)

        val ctx = makeCtx()
        val result = TierOneValidators.checkAccelerometerImpact(ctx, sen)
        assertEquals(Verdict.HUMAN, result.verdict)
        assertTrue("Reason should contain 'Impact'", result.reason.contains("Impact"))
    }

    @Test
    fun `accelerometer impact confidence 0_69 returns UNKNOWN`() {
        val sen = mock(Sen::class.java)
        val impact = ImpactAnalysis(peak = 0.014f, hasSteadyBaseline = true, hasSharpSpike = false, confidence = 0.69f)
        `when`(sen.analyzeImpact(anyLong(), anyLong())).thenReturn(impact)

        val ctx = makeCtx()
        val result = TierOneValidators.checkAccelerometerImpact(ctx, sen)
        assertEquals(Verdict.UNKNOWN, result.verdict)
    }

    // -------------------------------------------------------------------------
    // Flesh contact — size boundary at exactly K.SH (0.030)
    // -------------------------------------------------------------------------

    @Test
    fun `flesh contact sz exactly K_SH (0_030) returns HUMAN`() {
        // sz=0.030 >= K.SH, prs=0.08 >= K.PH, ecc=1.5 < 1.9
        val ctx = makeCtx(sz = K.SH, prs = 0.08f, ecc = 1.5f)
        assertEquals(Verdict.HUMAN, TierOneValidators.checkFleshContact(ctx).verdict)
    }

    @Test
    fun `flesh contact sz 0_029 (just below K_SH) returns UNKNOWN`() {
        val ctx = makeCtx(sz = 0.029f, prs = 0.08f, ecc = 1.5f)
        assertEquals(Verdict.UNKNOWN, TierOneValidators.checkFleshContact(ctx).verdict)
    }

    // -------------------------------------------------------------------------
    // Pressure ramp — slope boundary at exactly K.PST
    // -------------------------------------------------------------------------

    @Test
    fun `pressure ramp slope exactly K_PST returns HUMAN`() {
        // slope = (pMx - p0) / dw = K.PST  →  pMx - p0 = K.PST * dw
        // Let dw=100, p0=0.07: pMx = 0.07 + 0.0008*100 = 0.07 + 0.08 = 0.15
        val dw = 100
        val p0 = 0.07f
        val pMx = p0 + K.PST * dw
        val ctx = makeCtx(dw = dw, p0 = p0, pMx = pMx)
        val result = TierOneValidators.checkPressureRamp(ctx)
        assertEquals(Verdict.HUMAN, result.verdict)
    }

    @Test
    fun `pressure ramp slope just below K_PST returns UNKNOWN`() {
        val dw = 100
        val p0 = 0.07f
        val pMx = p0 + (K.PST - 0.00001f) * dw
        val ctx = makeCtx(dw = dw, p0 = p0, pMx = pMx)
        assertEquals(Verdict.UNKNOWN, TierOneValidators.checkPressureRamp(ctx).verdict)
    }

    @Test
    fun `pressure ramp dw 59ms is below K_DL guard — returns UNKNOWN even with valid slope`() {
        // dw=59 < K.DL(60) → guard trips regardless of slope
        val dw = 59
        val p0 = 0.07f
        val pMx = p0 + K.PST * dw + 0.01f  // slope well above threshold
        val ctx = makeCtx(dw = dw, p0 = p0, pMx = pMx)
        assertEquals(Verdict.UNKNOWN, TierOneValidators.checkPressureRamp(ctx).verdict)
    }

    // -------------------------------------------------------------------------
    // Safe zone — multi-zone, point in zone 2
    // -------------------------------------------------------------------------

    @Test
    fun `multi-zone test — point in zone 2 returns HUMAN`() {
        val zone1 = Z(0f, 0f, 100f, 100f)
        val zone2 = Z(300f, 300f, 200f, 200f)
        val zone3 = Z(700f, 700f, 100f, 100f)
        val zones = listOf(zone1, zone2, zone3)

        // Point in zone 2: (400, 400)
        val result = TierOneValidators.checkSafeZone(400f, 400f, zones)
        assertEquals(Verdict.HUMAN, result.verdict)
        assertTrue(result.reason.contains("SafeZone"))
    }

    @Test
    fun `multi-zone test — point outside all zones returns UNKNOWN`() {
        val zone1 = Z(0f, 0f, 100f, 100f)
        val zone2 = Z(300f, 300f, 200f, 200f)
        val zone3 = Z(700f, 700f, 100f, 100f)
        val zones = listOf(zone1, zone2, zone3)

        assertEquals(Verdict.UNKNOWN, TierOneValidators.checkSafeZone(200f, 200f, zones).verdict)
    }

    // -------------------------------------------------------------------------
    // Stylus + StylusMonitor.recordStylusTouch is called
    // -------------------------------------------------------------------------

    @Test
    fun `stylus tool type calls StylusMonitor_recordStylusTouch and updates lSty`() {
        StylusMonitor.reset()
        val preStylusTime = St.lSty  // should be 0 after reset

        val event = mock(MotionEvent::class.java)
        `when`(event.getToolType(0)).thenReturn(MotionEvent.TOOL_TYPE_STYLUS)
        `when`(event.eventTime).thenReturn(12345L)

        val result = TierOneValidators.checkStylusToolType(event, 0)

        assertEquals(Verdict.HUMAN, result.verdict)
        // StylusMonitor should now report echo risk active (recently recorded stylus touch)
        assertTrue("StylusMonitor should be active after stylus touch",
            StylusMonitor.isEchoRiskActive(12345L + 100L))
        // St.lSty should be updated
        assertEquals(12345L, St.lSty)
    }

    @Test
    fun `non-stylus tool type does NOT call recordStylusTouch`() {
        StylusMonitor.reset()
        val event = mock(MotionEvent::class.java)
        `when`(event.getToolType(0)).thenReturn(MotionEvent.TOOL_TYPE_FINGER)

        TierOneValidators.checkStylusToolType(event, 0)

        // StylusMonitor should remain inactive
        assertFalse("StylusMonitor should not activate on finger touch",
            StylusMonitor.isEchoRiskActive(System.currentTimeMillis()))
        assertEquals("St.lSty should remain 0", 0L, St.lSty)
    }
}
