package com.ghosttouch.guardian

import android.view.MotionEvent

/**
 * Shared v5 classification pipeline — Tier 1 → Tier 2 → Tier 3 → Tier 4 → Fusion.
 * Used by the Ovr overlay (blocking path) and available to GTGAccessibilityService
 * for metrics. Requires a Sen and zones supplied by the caller.
 *
 * NOTE: the v4 `qDecide` / `decide` functions in G.kt are kept intact — unit
 * tests (QuickDecideTest, FullDecideTest) still target them. This classifier
 * is the additive v5 replacement wired into the live blocking path.
 */
object V5Classifier {

    /**
     * Quick classification at ACTION_DOWN using instant signals only
     * (stylus, safe zone, burst, echo, pen mode). Returns Vrd-like result.
     */
    fun quickDecide(
        e: MotionEvent, sen: Sen, zones: List<Z>,
        penMode: Boolean, mode: ProtectionMode
    ): Vrd {
        // Stylus always passes
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS)
            return Vrd(false, 9, 0, -1f, "Stylus")
        if (penMode)
            return Vrd(true, 0, 9, -1f, "PenMode")
        if (zones.any { it.has(e.x, e.y) })
            return Vrd(false, 9, 0, -1f, "SafeZone")

        // Burst: rapid same-location repeat. St.lt/lx/ly hold the PREVIOUS touch's
        // DOWN (the caller updates them on every DOWN after this call returns).
        if (St.lt > 0L && (e.eventTime - St.lt) in 1L until mode.burstGateIntervalMs) {
            val dx = e.x - St.lx; val dy = e.y - St.ly
            if (kotlin.math.sqrt(dx * dx + dy * dy) < K.BD)
                return Vrd(true, 0, 7, -1f, "Burst:${e.eventTime - St.lt}ms")
        }

        // Echo window
        val tsSty = if (St.lSty > 0L) e.eventTime - St.lSty else -1L
        if (tsSty in K.E0..mode.echoWindowEndMs && sen.peakNow(e.eventTime) < K.AT)
            return Vrd(true, 0, 7, -1f, "Echo:${tsSty}ms")

        return Vrd(false, 1, 1, -1f, "PassThrough")
    }

    /**
     * Full classification at ACTION_UP with the completed Ctx.
     * Runs Tier 1 → Tier 2 → Tier 3+4 → Fusion → Phase 2.
     */
    fun fullDecide(
        ctx: Ctx, event: MotionEvent, pointerIndex: Int,
        sen: Sen, zones: List<Z>, penMode: Boolean, mode: ProtectionMode,
        spamActive: Boolean
    ): Vrd {
        // Tier 1: unconditional allow
        val t1 = TierOneValidators.evaluate(ctx.px, ctx.py, ctx, event, pointerIndex, sen, zones)
        if (t1.verdict == Verdict.HUMAN) return Vrd(false, 9, 0, sj(ctx.pts), t1.reason)

        // Tier 2: unconditional block
        val toolType = event.getToolType(pointerIndex)
        val t2 = TierTwoValidators.evaluate(ctx, sen, penMode, toolType, mode)
        if (t2.verdict == Verdict.GHOST) return Vrd(true, 0, 9, sj(ctx.pts), t2.reason)

        // Tier 3 + 4 + Fusion
        val votes   = TierThreeSignals.evaluate(ctx, mode)
        val cluster = TierFourMetaAnalysis.evaluate(ctx)
        val fusion  = DecisionFusionEngine.evaluate(votes, cluster, mode.toVoteMode(), spamActive)

        // Phase 2 (spam + ambiguous)
        if (fusion.requiresPhase2) {
            val p2 = Phase2Evaluator.evaluate(fusion, mode)
            if (p2.confirmed)
                return Vrd(true, fusion.humanVotes, fusion.ghostVotes, sj(ctx.pts),
                    "Phase2:${"%.2f".format(p2.confidence)}")
        }

        return if (fusion.verdict == Verdict.GHOST)
            Vrd(true, fusion.humanVotes, fusion.ghostVotes, sj(ctx.pts), "gVote:${fusion.ghostVotes}")
        else
            Vrd(false, fusion.humanVotes, fusion.ghostVotes, sj(ctx.pts),
                if (fusion.humanVotes >= 1) "hVote:${fusion.humanVotes}" else "Ambiguous→Allow")
    }
}
