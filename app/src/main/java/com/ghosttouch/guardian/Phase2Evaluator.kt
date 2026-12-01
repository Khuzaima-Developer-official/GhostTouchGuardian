package com.ghosttouch.guardian

/**
 * Phase 2 protective confirmation.
 *
 * When Phase 1 verdict is ambiguous (or spamActive+ambiguous), Phase 2 runs
 * a secondary pass using the mode-specific confidence threshold.
 *
 * Task 17.2.
 */
object Phase2Evaluator {

    data class Phase2Result(
        val confirmed: Boolean,     // true = confirmed GHOST, false = allow
        val confidence: Float,
        val mode: ProtectionMode
    )

    /**
     * Evaluate whether an ambiguous Phase 1 result should be overridden to GHOST.
     *
     * Uses [ProtectionMode.phase2ConfidenceThreshold]:
     * - Balanced:  0.80
     * - Strict:    0.90
     * - Lenient:   0.60
     * - Training:  0.50
     *
     * Returns confirmed=true only when ghostConfidence >= threshold.
     */
    fun evaluate(
        fusionResult: DecisionFusionEngine.FusionResult,
        mode: ProtectionMode
    ): Phase2Result {
        // Phase 2 only applies to ambiguous cases flagged by requiresPhase2
        if (!fusionResult.requiresPhase2) {
            return Phase2Result(confirmed = false, confidence = fusionResult.confidence, mode = mode)
        }

        val threshold = mode.phase2ConfidenceThreshold

        // For ambiguous cases the confidence is 0.5 — we can't confirm GHOST without
        // additional signal. Phase 2 uses the effectiveGhostVotes ratio as a secondary
        // confidence estimate:
        val secondaryConfidence = (fusionResult.effectiveGhostVotes.toFloat() /
            (fusionResult.ghostVotes + fusionResult.humanVotes + 1).toFloat())
            .coerceIn(0f, 1f)

        val confirmed = secondaryConfidence >= threshold
        L.d(Tags.DETECTION,
            "Phase2: mode=$mode threshold=$threshold secondaryConf=${"%.2f".format(secondaryConfidence)} confirmed=$confirmed")

        return Phase2Result(confirmed = confirmed, confidence = secondaryConfidence, mode = mode)
    }
}
