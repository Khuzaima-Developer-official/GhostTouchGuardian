package com.ghosttouch.guardian

import kotlin.math.sqrt

/**
 * Tier 4 — Meta-analysis clustering factors.
 *
 * Computes a composite cluster score from temporal and spatial proximity to the
 * previous touch. A high cluster score boosts the effective ghost vote count in
 * the decision fusion engine (Task 10.1).
 *
 * Tasks 9.1–9.2.
 */
object TierFourMetaAnalysis {

    data class ClusterResult(
        val temporalClusterScore: Float,
        val spatialClusterScore: Float,
        val factors: MutableMap<String, Boolean> = mutableMapOf()
    ) {
        /** Combined cluster score used to boost ghost votes. */
        val totalScore: Float get() = temporalClusterScore + spatialClusterScore
    }

    // -------------------------------------------------------------------------
    // Task 9.1: Temporal clustering factor
    // -------------------------------------------------------------------------

    /**
     * Returns 0.15 if the interval since the last touch is in [1ms, 200ms].
     * Rapid repeated touches at any location suggest interference clustering.
     */
    fun temporalClustering(ctx: Ctx, result: ClusterResult) {
        if (ctx.iv in 1L..200L) {
            result.factors["temporal_cluster"] = true
        }
    }

    // -------------------------------------------------------------------------
    // Task 9.2: Spatial clustering factor
    // -------------------------------------------------------------------------

    /**
     * Returns 0.10 if the distance from the previous touch is < 80px
     * (and the previous touch was within 500ms).
     */
    fun spatialClustering(ctx: Ctx, result: ClusterResult) {
        if (ctx.iv > 500L) return
        val dx = ctx.px - St.lx
        val dy = ctx.py - St.ly
        val dist = sqrt(dx * dx + dy * dy)
        if (dist < 80f) {
            result.factors["spatial_cluster"] = true
        }
    }

    // -------------------------------------------------------------------------
    // Combined evaluation
    // -------------------------------------------------------------------------

    fun evaluate(ctx: Ctx): ClusterResult {
        var temporal = 0f
        var spatial  = 0f
        val factors  = mutableMapOf<String, Boolean>()

        if (ctx.iv in 1L..200L) {
            temporal = 0.15f
            factors["temporal_cluster"] = true
        }

        if (ctx.iv <= 500L) {
            val dx = ctx.px - St.lx
            val dy = ctx.py - St.ly
            if (sqrt(dx * dx + dy * dy) < 80f) {
                spatial = 0.10f
                factors["spatial_cluster"] = true
            }
        }

        return ClusterResult(temporal, spatial, factors)
    }
}
