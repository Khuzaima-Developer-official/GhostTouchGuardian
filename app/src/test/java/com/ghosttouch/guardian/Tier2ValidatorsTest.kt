package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.*

/**
 * Unit tests for Tier 2 validators — boundary values and edge cases not
 * already covered by TierTwoPropertyTest.
 */
class Tier2ValidatorsTest {

    // MotionEvent tool type constants (avoid android.jar stub dependency)
    private val TOOL_TYPE_FINGER = 1
    private val TOOL_TYPE_STYLUS = 2
    private val TOOL_TYPE_MOUSE  = 3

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

    /** checkStylusEchoWindow takes a Sen param but doesn't use it — provide a mock. */
    private val dummySen = mock(Sen::class.java)

    @Before
    fun setUp() {
        St.reset()
        StylusMonitor.reset()
        TierTwoValidators.onScreenOn()
    }

    // -------------------------------------------------------------------------
    // Burst — boundary values iv=1 and iv=49
    // -------------------------------------------------------------------------

    @Test
    fun `burst iv=1 (minimum valid) with nearby position returns GHOST`() {
        St.lx = 495f; St.ly = 500f   // distance = 5px < K.BD(55px)
        val ctx = makeCtx(iv = 1L, px = 500f, py = 500f)
        assertEquals(Verdict.GHOST, TierTwoValidators.checkBurstPattern(ctx).verdict)
    }

    @Test
    fun `burst iv=49 (maximum valid) with nearby position returns GHOST`() {
        St.lx = 495f; St.ly = 500f   // distance = 5px < K.BD(55px)
        val ctx = makeCtx(iv = 49L, px = 500f, py = 500f)
        assertEquals(Verdict.GHOST, TierTwoValidators.checkBurstPattern(ctx).verdict)
    }

    @Test
    fun `burst same interval but 56px apart returns UNKNOWN distance exceeds K_BD`() {
        // distance = 56px, K.BD = 55px
        St.lx = 444f; St.ly = 500f   // distance exactly 56px
        val ctx = makeCtx(iv = 30L, px = 500f, py = 500f)
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkBurstPattern(ctx).verdict)
    }

    // -------------------------------------------------------------------------
    // Echo window — tsSty=-1 (no stylus recorded)
    // -------------------------------------------------------------------------

    @Test
    fun `echo window with tsSty=-1 (no stylus) returns UNKNOWN`() {
        val ctx = makeCtx(tsSty = -1L, acc = 0f, dw = 50)
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkStylusEchoWindow(ctx, dummySen).verdict)
    }

    // -------------------------------------------------------------------------
    // Echo window — accelerometer impact suppresses echo
    // -------------------------------------------------------------------------

    @Test
    fun `echo window acc at or above K_AT suppresses echo and returns UNKNOWN`() {
        // Prime StylusMonitor so echo window is active
        StylusMonitor.recordStylusTouch(0L)
        // tsSty within echo window (K.E0=50..K.E1=500), acc >= K.AT suppresses
        val ctx = makeCtx(tsSty = 200L, acc = K.AT, dw = 80, tsUp = 300L)
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkStylusEchoWindow(ctx, dummySen).verdict)
    }

    // -------------------------------------------------------------------------
    // Echo window — long duration suppresses echo
    // -------------------------------------------------------------------------

    @Test
    fun `echo window dw at or above 150 suppresses echo and returns UNKNOWN`() {
        StylusMonitor.recordStylusTouch(0L)
        val ctx = makeCtx(tsSty = 200L, acc = 0f, dw = 150, tsUp = 300L)
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkStylusEchoWindow(ctx, dummySen).verdict)
    }

    @Test
    fun `echo window dw = 149 and low acc returns GHOST`() {
        StylusMonitor.recordStylusTouch(0L)
        val ctx = makeCtx(tsSty = 200L, acc = 0f, dw = 149, tsUp = 300L)
        assertEquals(Verdict.GHOST, TierTwoValidators.checkStylusEchoWindow(ctx, dummySen).verdict)
    }

    // -------------------------------------------------------------------------
    // Display-off — verify toggle works bidirectionally
    // -------------------------------------------------------------------------

    @Test
    fun `display off flag set off returns GHOST`() {
        TierTwoValidators.onScreenOff()
        assertEquals(Verdict.GHOST, TierTwoValidators.checkDisplayOff().verdict)
    }

    @Test
    fun `display off flag set on returns UNKNOWN`() {
        TierTwoValidators.onScreenOff()
        TierTwoValidators.onScreenOn()
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkDisplayOff().verdict)
    }

    @Test
    fun `display toggle works bidirectionally — off then on then off`() {
        TierTwoValidators.onScreenOn()
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkDisplayOff().verdict)

        TierTwoValidators.onScreenOff()
        assertEquals(Verdict.GHOST, TierTwoValidators.checkDisplayOff().verdict)

        TierTwoValidators.onScreenOn()
        assertEquals(Verdict.UNKNOWN, TierTwoValidators.checkDisplayOff().verdict)
    }

    // -------------------------------------------------------------------------
    // Pen mode — TOOL_TYPE_MOUSE (not stylus, not finger) returns GHOST
    // -------------------------------------------------------------------------

    @Test
    fun `pen mode with TOOL_TYPE_MOUSE returns GHOST`() {
        val ctx = makeCtx()
        val result = TierTwoValidators.checkPenExclusiveMode(ctx, penMode = true, toolType = TOOL_TYPE_MOUSE)
        assertEquals(Verdict.GHOST, result.verdict)
    }

    @Test
    fun `pen mode off with TOOL_TYPE_MOUSE returns UNKNOWN`() {
        val ctx = makeCtx()
        val result = TierTwoValidators.checkPenExclusiveMode(ctx, penMode = false, toolType = TOOL_TYPE_MOUSE)
        assertEquals(Verdict.UNKNOWN, result.verdict)
    }
}
