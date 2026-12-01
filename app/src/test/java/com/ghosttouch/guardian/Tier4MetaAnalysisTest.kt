package com.ghosttouch.guardian

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import kotlin.math.sqrt

/**
 * Unit tests for Tier 4 meta-analysis (temporal and spatial clustering).
 *
 * Tests verify score values, boundary conditions, and the ghost-vote boost
 * formula used by DecisionFusionEngine.
 */
class Tier4MetaAnalysisTest {

    private fun makeCtx(
        iv: Long,
        px: Float = 500f,
        py: Float = 500f
    ) = Ctx(
        dw = 100, pts = emptyList(), ecc = 2.0f, acc = 0f, iv = iv,
        px = px, py = py, prs = 0f, p0 = 0f, pMx = 0f, hpv = 0f,
        sz = 0f, ori = 0f, tsDn = 100L, tsUp = 200L, tsSty = -1L
    )

    @Before
    fun setUp() {
        St.reset()
    }

    // -------------------------------------------------------------------------
    // Temporal clustering
    // -------------------------------------------------------------------------

    @Test
    fun `temporal clustering iv=1 (minimum) gives score=0_15 and sets factor`() {
        val ctx = makeCtx(iv = 1L)
        val result = TierFourMetaAnalysis.evaluate(ctx)
        assertEquals("temporalClusterScore should be 0.15", 0.15f, result.temporalClusterScore, 0.001f)
        assertEquals(true, result.factors["temporal_cluster"])
    }

    @Test
    fun `temporal clustering iv=200 (boundary) gives score=0_15 and sets factor`() {
        val ctx = makeCtx(iv = 200L)
        val result = TierFourMetaAnalysis.evaluate(ctx)
        assertEquals("temporalClusterScore should be 0.15 at boundary iv=200", 0.15f, result.temporalClusterScore, 0.001f)
        assertEquals(true, result.factors["temporal_cluster"])
    }

    @Test
    fun `temporal clustering iv=201 (outside range) gives score=0_0`() {
        val ctx = makeCtx(iv = 201L, px = 500f, py = 500f)
        St.lx = 500f; St.ly = 500f   // same location → spatial would fire if not excluded
        val result = TierFourMetaAnalysis.evaluate(ctx)
        assertEquals("temporalClusterScore should be 0.0 for iv=201", 0.0f, result.temporalClusterScore, 0.001f)
        assertNull("temporal_cluster factor should not be set for iv=201", result.factors["temporal_cluster"])
    }

    // -------------------------------------------------------------------------
    // Spatial clustering
    // -------------------------------------------------------------------------

    @Test
    fun `spatial clustering iv=100 dist~22px gives score=0_10`() {
        // Previous touch at (500,500); current at (520,510)
        // distance = sqrt((520-500)^2 + (510-500)^2) = sqrt(400+100) = sqrt(500) ≈ 22.4px < 80px
        St.lx = 500f; St.ly = 500f
        val ctx = makeCtx(iv = 100L, px = 520f, py = 510f)
        val result = TierFourMetaAnalysis.evaluate(ctx)
        assertEquals("spatialClusterScore should be 0.10", 0.10f, result.spatialClusterScore, 0.001f)
        assertEquals(true, result.factors["spatial_cluster"])
    }

    @Test
    fun `spatial clustering iv=100 dist=100px gives score=0_0 (exceeds 80px)`() {
        // Previous touch at (500,500); current at (600,500)
        // distance = 100px > 80px
        St.lx = 500f; St.ly = 500f
        val ctx = makeCtx(iv = 100L, px = 600f, py = 500f)
        val result = TierFourMetaAnalysis.evaluate(ctx)
        assertEquals("spatialClusterScore should be 0.0 for distance > 80px", 0.0f, result.spatialClusterScore, 0.001f)
        assertNull("spatial_cluster should not be set when distance > 80px", result.factors["spatial_cluster"])
    }

    @Test
    fun `spatial clustering iv=600 gives score=0_0 (outside 500ms window)`() {
        // iv > 500 → spatial check is skipped entirely
        St.lx = 500f; St.ly = 500f
        val ctx = makeCtx(iv = 600L, px = 505f, py = 500f)  // very close but iv too large
        val result = TierFourMetaAnalysis.evaluate(ctx)
        assertEquals("spatialClusterScore should be 0.0 for iv=600", 0.0f, result.spatialClusterScore, 0.001f)
        assertNull("spatial_cluster should not be set when iv > 500", result.factors["spatial_cluster"])
    }

    // -------------------------------------------------------------------------
    // Total score = temporal + spatial
    // -------------------------------------------------------------------------

    @Test
    fun `totalScore equals temporalClusterScore plus spatialClusterScore`() {
        St.lx = 500f; St.ly = 500f
        // iv=100 → temporal=0.15; dist=22px < 80px → spatial=0.10 → total=0.25
        val ctx = makeCtx(iv = 100L, px = 520f, py = 510f)
        val result = TierFourMetaAnalysis.evaluate(ctx)
        assertEquals("totalScore should be 0.25", 0.25f, result.totalScore, 0.001f)
    }

    // -------------------------------------------------------------------------
    // Ghost vote boost formula: (totalScore * 2).toInt()
    // -------------------------------------------------------------------------

    @Test
    fun `ghost vote boost at totalScore 0_25 boost equals 0_25 times 2 toInt equals 0`() {
        // (0.25 * 2).toInt() = (0.5).toInt() = 0 → no extra ghost vote
        St.lx = 500f; St.ly = 500f
        val ctx = makeCtx(iv = 100L, px = 520f, py = 510f)
        val result = TierFourMetaAnalysis.evaluate(ctx)
        val boost = (result.totalScore * 2).toInt()
        assertEquals("Boost should be 0 when totalScore=0.25", 0, boost)
    }

    @Test
    fun `ghost vote boost at totalScore 0_5 or above boosts by 1 vote`() {
        // Need totalScore >= 0.5 → temporal(0.15) + spatial(0.10) = 0.25, not enough.
        // We test the formula directly with a ClusterResult that has totalScore = 0.5.
        val cluster = TierFourMetaAnalysis.ClusterResult(temporalClusterScore = 0.3f, spatialClusterScore = 0.2f)
        assertEquals("totalScore should be 0.5", 0.5f, cluster.totalScore, 0.001f)
        val boost = (cluster.totalScore * 2).toInt()
        assertEquals("Boost should be 1 when totalScore=0.5", 1, boost)
    }

    // -------------------------------------------------------------------------
    // ClusterResult.totalScore = temporalClusterScore + spatialClusterScore
    // -------------------------------------------------------------------------

    @Test
    fun `ClusterResult totalScore is sum of temporal and spatial`() {
        val r1 = TierFourMetaAnalysis.ClusterResult(0.15f, 0.10f)
        assertEquals(0.25f, r1.totalScore, 0.001f)

        val r2 = TierFourMetaAnalysis.ClusterResult(0.0f, 0.0f)
        assertEquals(0.0f, r2.totalScore, 0.001f)

        val r3 = TierFourMetaAnalysis.ClusterResult(0.15f, 0.0f)
        assertEquals(0.15f, r3.totalScore, 0.001f)
    }

    // -------------------------------------------------------------------------
    // Spatial clustering — boundary at exactly 80px
    // -------------------------------------------------------------------------

    @Test
    fun `spatial clustering dist exactly 80px does NOT fire condition is strictly less than`() {
        // sqrt((dx)^2 + 0) = 80 → dx = 80
        St.lx = 500f; St.ly = 500f
        val ctx = makeCtx(iv = 100L, px = 580f, py = 500f)
        val result = TierFourMetaAnalysis.evaluate(ctx)
        assertEquals("distance == 80px should NOT fire spatial cluster (< 80)", 0.0f, result.spatialClusterScore, 0.001f)
    }

    @Test
    fun `spatial clustering dist 79px fires (just inside boundary)`() {
        St.lx = 500f; St.ly = 500f
        val ctx = makeCtx(iv = 100L, px = 579f, py = 500f)
        val result = TierFourMetaAnalysis.evaluate(ctx)
        assertEquals("distance == 79px should fire spatial cluster", 0.10f, result.spatialClusterScore, 0.001f)
    }
}
