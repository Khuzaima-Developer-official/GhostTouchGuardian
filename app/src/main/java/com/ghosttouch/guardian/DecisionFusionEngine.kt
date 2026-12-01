package com.ghosttouch.guardian

/**
 * Decision Fusion Engine — combines Tier 3 votes and Tier 4 clustering into a final verdict.
 *
 * Task 10.1 — voting threshold logic
 * Task 10.2 — confidence score calculation
 */
object DecisionFusionEngine {

    /** Mode-specific voting thresholds. Balanced is the default. */
    enum class VoteMode {
        BALANCED,  // H >= 2, G >= 3  (default)
        STRICT,    // H >= 3, G >= 2  (more ghost-sensitive)
        LENIENT    // H >= 1, G >= 4  (more human-friendly)
    }

    data class FusionResult(
        val verdict: Verdict,
        val confidence: Float,
        val humanVotes: Int,
        val ghostVotes: Int,
        val effectiveGhostVotes: Int,
        val factors: Map<String, Boolean>
    ) {
        /** True when spam mode is active and the verdict is ambiguous — signals that
         *  a secondary analysis pass should be performed before allowing the touch. */
        val requiresPhase2: Boolean get() = factors["phase2_required"] == true
    }

    /**
     * Fuse Tier 3 votes and Tier 4 cluster score into a final verdict.
     *
     * @param votes       Accumulated human and ghost votes from TierThreeSignals
     * @param cluster     Cluster score from TierFourMetaAnalysis
     * @param mode        Current protection mode (default BALANCED)
     * @param spamActive  When true, the ghost threshold is raised by 1 so that the engine
     *                    is harder to push into a GHOST verdict during high-spam conditions.
     *                    Requirement 6.4 — Task 14.1.
     */
    fun evaluate(
        votes: TierThreeSignals.VoteAccumulator,
        cluster: TierFourMetaAnalysis.ClusterResult,
        mode: VoteMode = VoteMode.BALANCED,
        spamActive: Boolean = false
    ): FusionResult {
        val (humanThreshold, baseGhostThreshold) = thresholdsFor(mode)
        // Raise ghost threshold by 1 during spam mode — harder to block as ghost (Req 6.4)
        val ghostThreshold = if (spamActive) baseGhostThreshold + 1 else baseGhostThreshold

        // Apply meta-analysis boost to ghost votes (Task 10.1)
        val effectiveGhostVotes = votes.ghostVotes + (cluster.totalScore * 2).toInt()

        // Merge factors from both tiers
        val factors = (votes.factors + cluster.factors).toMutableMap()

        // Verdict + confidence (Tasks 10.1 & 10.2)
        val verdict: Verdict
        val confidence: Float

        when {
            votes.humanVotes >= humanThreshold -> {
                verdict = Verdict.HUMAN
                // Task 10.2: HUMAN confidence
                confidence = (votes.humanVotes.toFloat() / humanThreshold).coerceIn(0.5f, 1.0f)
            }
            effectiveGhostVotes >= ghostThreshold && votes.humanVotes == 0 -> {
                verdict = Verdict.GHOST
                // Task 10.2: GHOST confidence
                confidence = (effectiveGhostVotes.toFloat() / ghostThreshold).coerceIn(0.5f, 1.0f)
            }
            else -> {
                // Ambiguous — default allow (zero false blocks)
                verdict = Verdict.HUMAN
                // Task 10.2: ambiguous confidence
                confidence = 0.5f
                factors["ambiguous_allow"] = true
                // Phase 2 trigger: when spam is active, flag ambiguous cases for secondary analysis
                if (spamActive) {
                    factors["phase2_required"] = true
                }
            }
        }

        return FusionResult(
            verdict = verdict,
            confidence = confidence,
            humanVotes = votes.humanVotes,
            ghostVotes = votes.ghostVotes,
            effectiveGhostVotes = effectiveGhostVotes,
            factors = factors
        )
    }

    private fun thresholdsFor(mode: VoteMode): Pair<Int, Int> = when (mode) {
        VoteMode.BALANCED -> K.HT to K.GT              // 2, 3
        VoteMode.STRICT   -> (K.HT + 1) to (K.GT - 1) // 3, 2
        VoteMode.LENIENT  -> (K.HT - 1) to (K.GT + 1) // 1, 4
    }
}
