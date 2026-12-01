package com.ghosttouch.guardian

/**
 * Protection mode profiles controlling detection aggressiveness.
 *
 * Tasks 16.1–16.5.
 */
enum class ProtectionMode(
    val displayName: String,
    val humanVoteThreshold: Int,
    val ghostVoteThreshold: Int,
    val leakPreventionFactor: Float,
    val phase2ConfidenceThreshold: Float,
    val echoWindowEndMs: Long,          // stylus echo window end (start always 50ms)
    val burstGateIntervalMs: Long,      // burst gate interval threshold
    val enableFullLogging: Boolean
) {
    BALANCED(
        displayName               = "Balanced",
        humanVoteThreshold        = 2,
        ghostVoteThreshold        = 3,
        leakPreventionFactor      = 1.0f,
        phase2ConfidenceThreshold = 0.80f,
        echoWindowEndMs           = 500L,
        burstGateIntervalMs       = 50L,
        enableFullLogging         = false
    ),
    STRICT(
        displayName               = "Strict",
        humanVoteThreshold        = 3,
        ghostVoteThreshold        = 2,
        leakPreventionFactor      = 1.3f,
        phase2ConfidenceThreshold = 0.90f,
        echoWindowEndMs           = 700L,
        burstGateIntervalMs       = 50L,
        enableFullLogging         = false
    ),
    LENIENT(
        displayName               = "Lenient",
        humanVoteThreshold        = 1,
        ghostVoteThreshold        = 4,
        leakPreventionFactor      = 0.7f,
        phase2ConfidenceThreshold = 0.60f,
        echoWindowEndMs           = 500L,
        burstGateIntervalMs       = 70L,
        enableFullLogging         = false
    ),
    TRAINING(
        displayName               = "Training",
        humanVoteThreshold        = 1,
        ghostVoteThreshold        = 4,
        leakPreventionFactor      = 1.0f,
        phase2ConfidenceThreshold = 0.50f,
        echoWindowEndMs           = 500L,
        burstGateIntervalMs       = 50L,
        enableFullLogging         = true
    );

    /** Maps to DecisionFusionEngine.VoteMode for the voting engine. */
    fun toVoteMode(): DecisionFusionEngine.VoteMode = when (this) {
        BALANCED -> DecisionFusionEngine.VoteMode.BALANCED
        STRICT   -> DecisionFusionEngine.VoteMode.STRICT
        LENIENT, TRAINING -> DecisionFusionEngine.VoteMode.LENIENT
    }

    companion object {
        /** Parse from persisted string, defaulting to BALANCED on unknown values. */
        fun fromString(value: String): ProtectionMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: BALANCED

        const val DEFAULT_KEY = "protection_mode"
    }
}
