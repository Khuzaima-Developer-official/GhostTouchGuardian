package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Property-based tests for Tier 2 blocking invariants.
 *
 * **Validates: Requirements 4.5**
 *
 * Property 2: Burst pattern enforcement — Any Ctx with burst pattern
 * (interval in 1 until 50ms, distance < 55px) must return GHOST regardless
 * of other signals.
 */
class TierTwoPropertyTest {

    // MotionEvent.TOOL_TYPE_FINGER = 1, TOOL_TYPE_STYLUS = 2
    // Using integer literals to avoid runtime dependency on android.jar stub.
    private val TOOL_TYPE_FINGER  = 1
    private val TOOL_TYPE_STYLUS  = 2

    private fun makeCtx(
        iv: Long = Long.MAX_VALUE,
        px: Float = 500f, py: Float = 500f,
        tsSty: Long = -1L, acc: Float = 0f, dw: Int = 10,
        tsDn: Long = 100L, tsUp: Long = 110L
    ) = Ctx(
        dw = dw, pts = emptyList(), ecc = 2.0f, acc = acc, iv = iv,
        px = px, py = py, prs = 0f, p0 = 0f, pMx = 0f, hpv = 0f,
        sz = 0f, ori = 0f, tsDn = tsDn, tsUp = tsUp, tsSty = tsSty
    )

    @Before
    fun setup() {
        St.reset()
        TierTwoValidators.onScreenOn()
    }

    // --- Burst pattern ---

    @Test
    fun `burst pattern detected when interval and distance both below thresholds`() {
        St.lx = 495f; St.ly = 500f   // distance = 5px < 55px
        val ctx = makeCtx(iv = 30L, px = 500f, py = 500f)  // interval = 30ms < 50ms
        val result = TierTwoValidators.checkBurstPattern(ctx)
        assertEquals(Verdict.GHOST, result.verdict)
        assertTrue(result.reason.startsWith("Burst:"))
    }

    @Test
    fun `burst pattern not triggered when interval is at or above K_BI (50ms)`() {
        St.lx = 495f; St.ly = 500f
        val ctx = makeCtx(iv = 50L)  // exactly at threshold — not in range 1 until 50
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkBurstPattern(ctx).verdict)
    }

    @Test
    fun `burst pattern not triggered when distance exceeds K_BD (55px)`() {
        St.lx = 400f; St.ly = 400f  // distance from (500,500) = ~141px > 55px
        val ctx = makeCtx(iv = 30L, px = 500f, py = 500f)
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkBurstPattern(ctx).verdict)
    }

    @Test
    fun `burst pattern not triggered when interval is 0`() {
        St.lx = 495f; St.ly = 500f
        val ctx = makeCtx(iv = 0L)  // 0 not in range 1 until 50
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkBurstPattern(ctx).verdict)
    }

    @Test
    fun `burst multiple burst touches all return GHOST`() {
        St.lx = 495f; St.ly = 500f
        for (iv in 1L..49L step 5L) {
            val ctx = makeCtx(iv = iv, px = 500f, py = 500f)
            val result = TierTwoValidators.checkBurstPattern(ctx)
            assertEquals("iv=$iv should be GHOST", Verdict.GHOST, result.verdict)
        }
    }

    // --- Display off ---

    @Test
    fun `display off returns GHOST`() {
        TierTwoValidators.onScreenOff()
        assertEquals(Verdict.GHOST, TierTwoValidators.checkDisplayOff().verdict)
    }

    @Test
    fun `display on returns UNKNOWN from display check`() {
        TierTwoValidators.onScreenOn()
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkDisplayOff().verdict)
    }

    @Test
    fun `display state toggles correctly`() {
        TierTwoValidators.onScreenOff()
        assertEquals(Verdict.GHOST, TierTwoValidators.checkDisplayOff().verdict)
        TierTwoValidators.onScreenOn()
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkDisplayOff().verdict)
    }

    // --- Pen exclusive mode ---

    @Test
    fun `pen mode blocks non-stylus touch`() {
        val ctx = makeCtx()
        val result = TierTwoValidators.checkPenExclusiveMode(ctx, penMode = true, toolType = TOOL_TYPE_FINGER)
        assertEquals(Verdict.GHOST, result.verdict)
    }

    @Test
    fun `pen mode allows stylus touch`() {
        val ctx = makeCtx()
        val result = TierTwoValidators.checkPenExclusiveMode(ctx, penMode = true, toolType = TOOL_TYPE_STYLUS)
        assertEquals(Verdict.UNKNOWN, result.verdict)
    }

    @Test
    fun `pen mode off does not block non-stylus touch`() {
        val ctx = makeCtx()
        val result = TierTwoValidators.checkPenExclusiveMode(ctx, penMode = false, toolType = TOOL_TYPE_FINGER)
        assertEquals(Verdict.UNKNOWN, result.verdict)
    }
}
