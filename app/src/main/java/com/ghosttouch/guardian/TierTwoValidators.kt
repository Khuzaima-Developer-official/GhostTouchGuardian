package com.ghosttouch.guardian

import android.view.MotionEvent
import kotlin.math.sqrt

/**
 * Tier 2 — Unconditional Block validators.
 *
 * Each validator returns a [TierOneValidators.TierResult] with verdict=GHOST on match,
 * or UNKNOWN if the validator cannot make a determination.
 *
 * Task 6.1 — burst pattern validator
 * Task 6.2 — stylus echo window validator
 * Task 6.3 — pen-exclusive mode validator
 * Task 6.4 — display-off state validator
 */
object TierTwoValidators {

    private val UNKNOWN = TierOneValidators.TierResult(Verdict.UNKNOWN, "")

    // -------------------------------------------------------------------------
    // Task 6.4: Screen state — updated by Svc.kt Scr BroadcastReceiver
    // -------------------------------------------------------------------------

    /** Set to false by ACTION_SCREEN_OFF, back to true by ACTION_SCREEN_ON. Volatile for thread safety. */
    @Volatile var isScreenOn: Boolean = true
        private set

    fun onScreenOn()  { isScreenOn = true  }
    fun onScreenOff() { isScreenOn = false }

    // -------------------------------------------------------------------------
    // Task 6.1: Burst pattern validator
    // -------------------------------------------------------------------------

    /**
     * Returns GHOST if this touch arrives within [mode.burstGateIntervalMs] ms of the previous
     * touch at the same location (distance < [K.BD] px), indicating an interference echo
     * or water bridge repeating at the same point.
     */
    fun checkBurstPattern(ctx: Ctx, mode: ProtectionMode = ProtectionMode.BALANCED): TierOneValidators.TierResult {
        if (ctx.iv !in 1L until mode.burstGateIntervalMs) return UNKNOWN
        val dx = ctx.px - St.lx
        val dy = ctx.py - St.ly
        return if (sqrt(dx * dx + dy * dy) < K.BD) {
            TierOneValidators.TierResult(Verdict.GHOST, "Burst:${ctx.iv}ms")
        } else {
            UNKNOWN
        }
    }

    // -------------------------------------------------------------------------
    // Task 6.2: Stylus echo window validator
    // -------------------------------------------------------------------------

    /**
     * Returns GHOST when all three conditions hold simultaneously:
     * 1. The touch falls inside the S-Pen EMR echo window ([K.E0]..[mode.echoWindowEndMs] ms after stylus lift).
     *    The end boundary is mode-specific so AGGRESSIVE uses a wider window (700 ms) while
     *    BALANCED/GENTLE use the standard 500 ms.
     * 2. Accelerometer peak is below [K.AT] (no physical impact — ghost touch signature).
     * 3. Contact duration is under 150 ms (brief spike, not an intentional press).
     *
     * Returns UNKNOWN when no stylus activity has been recorded (ctx.tsSty < 0) or
     * when [StylusMonitor.getEchoWindow] reports the echo risk is no longer active.
     *
     * Requirements: 4.5, 14.3, 14.4
     */
    fun checkStylusEchoWindow(ctx: Ctx, sen: Sen, mode: ProtectionMode = ProtectionMode.BALANCED): TierOneValidators.TierResult {
        if (ctx.tsSty < 0L) return UNKNOWN  // No stylus activity recorded

        // Check echo risk is active at all (stylus was used recently)
        StylusMonitor.getEchoWindow(ctx.tsUp) ?: return UNKNOWN
        // Use mode-specific end of echo window rather than the fixed K.E1 constant
        if (ctx.tsSty !in K.E0..mode.echoWindowEndMs) return UNKNOWN

        // Echo window active — check suppressing conditions
        return if (ctx.acc < K.AT && ctx.dw < 150) {
            TierOneValidators.TierResult(Verdict.GHOST, "Echo:${ctx.tsSty}ms")
        } else {
            UNKNOWN
        }
    }

    // -------------------------------------------------------------------------
    // Task 6.3: Pen-exclusive mode validator
    // -------------------------------------------------------------------------

    /**
     * Returns GHOST if pen-exclusive mode is active and the touch tool type is
     * not TOOL_TYPE_STYLUS (i.e. a finger or unknown input source touched the
     * screen while pen-only mode is enabled).
     *
     * Requirements: 4.5
     */
    fun checkPenExclusiveMode(ctx: Ctx, penMode: Boolean, toolType: Int): TierOneValidators.TierResult {
        return if (penMode && toolType != MotionEvent.TOOL_TYPE_STYLUS) {
            TierOneValidators.TierResult(Verdict.GHOST, "PenMode")
        } else {
            UNKNOWN
        }
    }

    // -------------------------------------------------------------------------
    // Task 6.4: Display-off state validator
    // -------------------------------------------------------------------------

    /**
     * Returns GHOST if the screen is currently off.
     *
     * Any touch arriving while the display is off is definitively a ghost touch —
     * the user cannot physically interact with a dark screen.
     *
     * Requirements: 4.5, 16.1
     */
    fun checkDisplayOff(): TierOneValidators.TierResult {
        return if (!isScreenOn) {
            TierOneValidators.TierResult(Verdict.GHOST, "ScreenOff")
        } else {
            UNKNOWN
        }
    }

    // -------------------------------------------------------------------------
    // Combined Tier 2 evaluation (short-circuits on first match)
    // -------------------------------------------------------------------------

    /**
     * Run all Tier 2 validators in order. Returns the first GHOST result found,
     * or UNKNOWN if none match.
     */
    fun evaluate(ctx: Ctx, sen: Sen, penMode: Boolean, toolType: Int, mode: ProtectionMode = ProtectionMode.BALANCED): TierOneValidators.TierResult {
        val burst = checkBurstPattern(ctx, mode)
        if (burst.verdict != Verdict.UNKNOWN) return burst

        val echo = checkStylusEchoWindow(ctx, sen, mode)
        if (echo.verdict != Verdict.UNKNOWN) return echo

        val pen = checkPenExclusiveMode(ctx, penMode, toolType)
        if (pen.verdict != Verdict.UNKNOWN) return pen

        val display = checkDisplayOff()
        if (display.verdict != Verdict.UNKNOWN) return display

        return UNKNOWN
    }
}
