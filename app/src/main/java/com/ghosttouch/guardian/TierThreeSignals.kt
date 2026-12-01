package com.ghosttouch.guardian

/**
 * Tier 3 — Multi-signal voting system.
 *
 * Accumulates human votes and ghost votes across multiple independent signals.
 * Tasks 7.1–7.7 implement human signals; Tasks 8.1–8.8 implement ghost signals.
 */
object TierThreeSignals {

    data class VoteAccumulator(
        var humanVotes: Int = 0,
        var ghostVotes: Int = 0,
        val factors: MutableMap<String, Boolean> = mutableMapOf()
    )

    // =========================================================================
    // Human signals (Tasks 7.1–7.7)
    // =========================================================================

    /** Task 7.1 — spatial jitter >= adaptive threshold (default K.JH = 3.5px).
     *  Task 23.1–23.2: values within the 5% margin zone are treated as ambiguous
     *  and do not increment vote counters. */
    fun humanJitter(ctx: Ctx, acc: VoteAccumulator) {
        val j = sj(ctx.pts)
        if (j < 0f) return  // insufficient points
        val zone = MarginTolerance.zoneFor(Rec.aJH)
        if (zone.contains(j)) {
            // Ambiguous: in margin zone — do not vote
            acc.factors["jitter_margin"] = true
            MarginTolerance.recordMarginHit("jitter_human")
            return
        }
        if (j >= Rec.aJH) {
            acc.humanVotes++
            acc.factors["jitter_human"] = true
        }
    }

    /** Task 7.2 — high-pass pressure variance > adaptive threshold (Rec.aPVH) */
    fun humanPressureVariance(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.hpv > Rec.aPVH) {
            acc.humanVotes++
            acc.factors["pressure_variance_human"] = true
        }
    }

    /** Task 7.3 — partial accelerometer signal >= 60% of K.AT */
    fun humanPartialAccel(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.acc >= K.AT * 0.60f) {
            acc.humanVotes++
        }
    }

    /** Task 7.4 — partial flesh contact (relaxed thresholds: sz>=0.023, prs>=0.05) */
    fun humanPartialFlesh(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.sz >= 0.023f && ctx.prs >= 0.05f) {
            acc.humanVotes++
            acc.factors["partial_flesh_human"] = true
        }
    }

    /** Task 7.5 — eccentricity < 1.85 (rounder blob = human) */
    fun humanEccentricity(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.ecc < 1.85f) {
            acc.humanVotes++
            acc.factors["eccentricity_human"] = true
        }
    }

    /** Task 7.6 — pressure magnitude >= K.PH */
    fun humanPressureMagnitude(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.prs >= K.PH) {
            acc.humanVotes++
        }
    }

    /** Task 7.7 — touch size >= 0.023 */
    fun humanSize(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.sz >= 0.023f) {
            acc.humanVotes++
        }
    }

    // =========================================================================
    // Ghost signals stubs (Tasks 8.1–8.8 — implemented later)
    // =========================================================================

    /** Task 8.1 / 17.1 — spatial jitter <= Rec.aJG * leakPreventionFactor AND dw >= K.DL.
     *  Task 23.1–23.2: values within the 5% margin zone are treated as ambiguous
     *  and do not increment vote counters. */
    fun ghostJitter(ctx: Ctx, acc: VoteAccumulator, mode: ProtectionMode = ProtectionMode.BALANCED) {
        val j = sj(ctx.pts)
        if (j < 0f) return  // insufficient points (sj() returns -1f when < 4 pts)
        val threshold = Rec.aJG * mode.leakPreventionFactor
        val zone = MarginTolerance.zoneFor(threshold)
        if (zone.contains(j)) {
            // Ambiguous: in margin zone — do not vote
            acc.factors["jitter_margin"] = true
            MarginTolerance.recordMarginHit("jitter_ghost")
            return
        }
        if (j in 0f..threshold && ctx.dw >= K.DL) {
            acc.ghostVotes++
            acc.factors["jitter_ghost"] = true
        }
    }

    /** Task 8.2 / 17.1 — high-pass pressure variance < 0.00008 * leakPreventionFactor AND dw >= K.DL */
    fun ghostPressureVariance(ctx: Ctx, acc: VoteAccumulator, mode: ProtectionMode = ProtectionMode.BALANCED) {
        val adjustedThreshold = 0.00008f * mode.leakPreventionFactor
        if (ctx.hpv < adjustedThreshold && ctx.dw >= K.DL) {
            acc.ghostVotes++
            acc.factors["pressure_variance_ghost"] = true
        }
    }

    /** Task 8.3 — contact duration < 60ms */
    fun ghostDuration(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.dw < 60) {
            acc.ghostVotes++
            acc.factors["duration_ghost"] = true
        }
    }

    /** Task 8.4 — eccentricity > Rec.aEG (adaptive threshold, default K.EG = 2.4) */
    fun ghostEccentricity(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.ecc > Rec.aEG) {
            acc.ghostVotes++
            acc.factors["eccentricity_ghost"] = true
        }
    }

    /** Task 8.5 — orientation variance < 0.06 (999f sentinel = < 5 samples, excluded by >= 0f check) */
    fun ghostOrientationVariance(ctx: Ctx, acc: VoteAccumulator) {
        val ov = St.oriVar()
        if (ov < 0.06f && ov >= 0f) {
            acc.ghostVotes++
            acc.factors["orientation_variance_ghost"] = true
        }
    }

    /** Task 8.6 — pressure magnitude < 0.040 */
    fun ghostPressureMagnitude(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.prs < 0.040f) {
            acc.ghostVotes++
            acc.factors["pressure_magnitude_ghost"] = true
        }
    }

    /** Task 8.7 — touch size < 0.017 */
    fun ghostSize(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.sz < 0.017f) {
            acc.ghostVotes++
            acc.factors["size_ghost"] = true
        }
    }

    /** Task 8.8 — weak accelerometer < 0.006 */
    fun ghostWeakAccel(ctx: Ctx, acc: VoteAccumulator) {
        if (ctx.acc < 0.006f) {
            acc.ghostVotes++
            acc.factors["weak_accel_ghost"] = true
        }
    }

    // =========================================================================
    // Run all signals and return accumulated votes
    // =========================================================================

    fun evaluate(ctx: Ctx, mode: ProtectionMode = ProtectionMode.BALANCED): VoteAccumulator {
        val acc = VoteAccumulator()

        // Human signals
        humanJitter(ctx, acc)
        humanPressureVariance(ctx, acc)
        humanPartialAccel(ctx, acc)
        humanPartialFlesh(ctx, acc)
        humanEccentricity(ctx, acc)
        humanPressureMagnitude(ctx, acc)
        humanSize(ctx, acc)

        // Ghost signals
        ghostJitter(ctx, acc, mode)
        ghostPressureVariance(ctx, acc, mode)
        ghostDuration(ctx, acc)
        ghostEccentricity(ctx, acc)
        ghostOrientationVariance(ctx, acc)
        ghostPressureMagnitude(ctx, acc)
        ghostSize(ctx, acc)
        ghostWeakAccel(ctx, acc)

        return acc
    }
}
