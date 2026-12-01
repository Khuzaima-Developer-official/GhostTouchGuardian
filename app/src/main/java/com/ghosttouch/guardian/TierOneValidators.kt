package com.ghosttouch.guardian

import android.view.MotionEvent

/**
 * Tier 1 — Unconditional Allow validators.
 *
 * Each validator returns a [TierResult] with verdict=HUMAN on match,
 * or verdict=UNKNOWN if the validator cannot make a determination.
 *
 * Tasks 5.1–5.5 implement these validators.
 */
object TierOneValidators {

    data class TierResult(
        val verdict: Verdict,
        val reason: String
    )

    private val UNKNOWN = TierResult(Verdict.UNKNOWN, "")

    // -------------------------------------------------------------------------
    // Task 5.1: Safe zone membership check
    // -------------------------------------------------------------------------

    /**
     * Returns HUMAN if the pointer (x, y) falls within any configured safe zone.
     * Safe zones always allow — bypass all other detection.
     */
    fun checkSafeZone(x: Float, y: Float, zones: List<Z>): TierResult {
        if (zones.any { it.has(x, y) }) {
            return TierResult(Verdict.HUMAN, "SafeZone")
        }
        return UNKNOWN
    }

    // -------------------------------------------------------------------------
    // Tasks 5.2–5.5 stubs (implemented in later tasks)
    // -------------------------------------------------------------------------

    fun checkAccelerometerImpact(ctx: Ctx, sen: Sen): TierResult {
        val impact = sen.analyzeImpact(ctx.tsDn, ctx.tsUp)
        return if (impact.confidence >= 0.70f) {
            TierResult(Verdict.HUMAN, "Impact:${"%.2f".format(impact.confidence)}")
        } else {
            UNKNOWN
        }
    }
    fun checkFleshContact(ctx: Ctx): TierResult {
        return if (ctx.sz >= K.SH && ctx.prs >= K.PH && ctx.ecc < 1.9f) {
            TierResult(Verdict.HUMAN, "Flesh")
        } else {
            UNKNOWN
        }
    }
    fun checkPressureRamp(ctx: Ctx): TierResult {
        if (ctx.dw < K.DL) return UNKNOWN
        val slope = pSlp(ctx)
        return if (slope >= K.PST) {
            TierResult(Verdict.HUMAN, "PSlp:${"%.4f".format(slope)}")
        } else {
            UNKNOWN
        }
    }
    fun checkStylusToolType(event: MotionEvent, pointerIndex: Int): TierResult {
        return if (event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS) {
            StylusMonitor.recordStylusTouch(event.eventTime)
            TierResult(Verdict.HUMAN, "Stylus")
        } else {
            UNKNOWN
        }
    }

    // -------------------------------------------------------------------------
    // Combined Tier 1 evaluation (short-circuits on first match)
    // -------------------------------------------------------------------------

    /**
     * Run all Tier 1 validators in order. Returns the first HUMAN result found,
     * or UNKNOWN if none match.
     */
    fun evaluate(
        x: Float, y: Float,
        ctx: Ctx,
        event: MotionEvent,
        pointerIndex: Int,
        sen: Sen,
        zones: List<Z>
    ): TierResult {
        val safeZone = checkSafeZone(x, y, zones)
        if (safeZone.verdict != Verdict.UNKNOWN) return safeZone

        val stylus = checkStylusToolType(event, pointerIndex)
        if (stylus.verdict != Verdict.UNKNOWN) return stylus

        val impact = checkAccelerometerImpact(ctx, sen)
        if (impact.verdict != Verdict.UNKNOWN) return impact

        val flesh = checkFleshContact(ctx)
        if (flesh.verdict != Verdict.UNKNOWN) return flesh

        val pSlp = checkPressureRamp(ctx)
        if (pSlp.verdict != Verdict.UNKNOWN) return pSlp

        return UNKNOWN
    }
}
