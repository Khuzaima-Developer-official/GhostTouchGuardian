package com.ghosttouch.guardian

import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.mockito.Mockito.mockStatic

/**
 * Task 33.4 — Integration test: multi-pointer classification and EventInjector.
 *
 * Tests:
 *  1. 2 pointers (1 ghost + 1 human): reconstructEvent returns non-null with 1 pointer
 *  2. 3 pointers (2 ghost + 1 human): reconstructEvent removes 2, keeps 1
 *  3. POINTER_DOWN → ACTION_DOWN when only human remains
 *  4. All ghost → reconstructEvent returns null
 *  5. Spatial separation with real PointerData objects (200px apart)
 *  6. Full pipeline → EventInjector consistency (TierThreeSignals classification feeds into EventInjector)
 */
class MultiPointerIntegrationTest {

    // -------------------------------------------------------------------------
    // MotionEvent mock helpers (reused from EventInjectorTest pattern)
    // -------------------------------------------------------------------------

    private fun mockEventWithPointers(
        maskedAction: Int,
        actionIndex: Int,
        pointerCount: Int
    ): MotionEvent {
        val encodedAction = maskedAction or (actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val ev = mock(MotionEvent::class.java)
        `when`(ev.actionMasked).thenReturn(maskedAction)
        `when`(ev.actionIndex).thenReturn(actionIndex)
        `when`(ev.action).thenReturn(encodedAction)
        `when`(ev.pointerCount).thenReturn(pointerCount)
        for (i in 0 until pointerCount) {
            `when`(ev.getPointerId(i)).thenReturn(i)
        }
        return ev
    }

    /** Stubs the minimum fields that reconstructEvent's MotionEvent.obtain() path needs. */
    private fun stubEventFields(ev: MotionEvent) {
        `when`(ev.downTime).thenReturn(1000L)
        `when`(ev.eventTime).thenReturn(1010L)
        `when`(ev.metaState).thenReturn(0)
        `when`(ev.buttonState).thenReturn(0)
        `when`(ev.xPrecision).thenReturn(1f)
        `when`(ev.yPrecision).thenReturn(1f)
        `when`(ev.deviceId).thenReturn(0)
        `when`(ev.edgeFlags).thenReturn(0)
        `when`(ev.source).thenReturn(0)
        `when`(ev.flags).thenReturn(0)
    }

    private fun pointsWithJitter(count: Int, jitter: Float): List<Pair<Float, Float>> {
        val step = (2.0 * Math.PI / count).toFloat()
        return (0 until count).map { i ->
            val angle = i * step
            100f + jitter * kotlin.math.cos(angle.toDouble()).toFloat() to
            100f + jitter * kotlin.math.sin(angle.toDouble()).toFloat()
        }
    }

    @Before
    fun setUp() {
        St.reset()
        MarginTolerance.reset()
        Rec.aJG = K.JG
        Rec.aJH = K.JH
        TierTwoValidators.onScreenOn()
    }

    // -------------------------------------------------------------------------
    // Test 1: 2 pointers (0→GHOST, 1→HUMAN), ACTION_MOVE
    //         reconstructEvent returns non-null with 1 pointer
    // -------------------------------------------------------------------------

    @Test
    fun `2-pointer event 1-ghost-1-human returns non-null event with 1 pointer`() {
        val ev = mockEventWithPointers(MotionEvent.ACTION_MOVE, 0, 2)
        stubEventFields(ev)
        `when`(ev.action).thenReturn(MotionEvent.ACTION_MOVE)

        val classMap = mapOf(
            0 to PointerClassification.GHOST,
            1 to PointerClassification.HUMAN
        )

        val reconstructedMock = mock(MotionEvent::class.java)
        `when`(reconstructedMock.pointerCount).thenReturn(1)

        mockStatic(MotionEvent::class.java).use { staticMock ->
            staticMock.`when`<MotionEvent?> {
                MotionEvent.obtain(
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any()
                )
            }.thenReturn(reconstructedMock)

            val result = EventInjector.reconstructEvent(ev, classMap)

            assertNotNull("1 ghost + 1 human must produce non-null result", result)
            assertNotSame("Result must be a new event (not original)", ev, result)
            assertEquals("Reconstructed event must have 1 pointer", 1, result!!.pointerCount)
        }
    }

    // -------------------------------------------------------------------------
    // Test 2: 3 pointers (0→GHOST, 1→GHOST, 2→HUMAN), ACTION_MOVE
    //         reconstructEvent removes 2 ghosts, keeps 1 human
    // -------------------------------------------------------------------------

    @Test
    fun `3-pointer event 2-ghost-1-human returns non-null event with 1 pointer`() {
        val ev = mockEventWithPointers(MotionEvent.ACTION_MOVE, 0, 3)
        stubEventFields(ev)
        `when`(ev.action).thenReturn(MotionEvent.ACTION_MOVE)

        val classMap = mapOf(
            0 to PointerClassification.GHOST,
            1 to PointerClassification.GHOST,
            2 to PointerClassification.HUMAN
        )

        val reconstructedMock = mock(MotionEvent::class.java)
        `when`(reconstructedMock.pointerCount).thenReturn(1)

        mockStatic(MotionEvent::class.java).use { staticMock ->
            staticMock.`when`<MotionEvent?> {
                MotionEvent.obtain(
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any()
                )
            }.thenReturn(reconstructedMock)

            val result = EventInjector.reconstructEvent(ev, classMap)

            assertNotNull("2 ghosts + 1 human must produce non-null result", result)
            assertNotSame(ev, result)
            assertEquals("Must retain only the 1 human pointer", 1, result!!.pointerCount)
        }
    }

    // -------------------------------------------------------------------------
    // Test 3: ACTION_POINTER_DOWN → ACTION_DOWN when only human remains
    //
    // Setup: 2-pointer event, actionIndex=0, classMap = {0→HUMAN, 1→GHOST}
    // humanIndices = [0]. origActionIndex=0, newIdx = 0 → ACTION_DOWN
    // -------------------------------------------------------------------------

    @Test
    fun `ACTION_POINTER_DOWN becomes ACTION_DOWN when acting pointer is the only human`() {
        // actionIndex=0 is the acting pointer and is HUMAN; pointer 1 is GHOST.
        // humanIndices after filtering = [0]. newIdx = indexOf(0) in [0] = 0 → ACTION_DOWN.
        val ev = mockEventWithPointers(MotionEvent.ACTION_POINTER_DOWN, 0, 2)

        val humanIndices = listOf(0)   // only pointer 0 is human
        val newAction = EventInjector.recalculateAction(ev, humanIndices)

        assertEquals(
            "POINTER_DOWN with acting human pointer at newIdx=0 must become ACTION_DOWN",
            MotionEvent.ACTION_DOWN, newAction
        )
    }

    // -------------------------------------------------------------------------
    // Test 4: All ghost → reconstructEvent returns null
    // -------------------------------------------------------------------------

    @Test
    fun `all-ghost classMap returns null from reconstructEvent`() {
        // Single pointer classified as GHOST
        val ev = mockEventWithPointers(MotionEvent.ACTION_DOWN, 0, 1)
        val classMap = mapOf(0 to PointerClassification.GHOST)

        val result = EventInjector.reconstructEvent(ev, classMap)
        assertNull("All-ghost event must return null", result)
    }

    @Test
    fun `two-pointer all-ghost classMap returns null`() {
        val ev = mockEventWithPointers(MotionEvent.ACTION_MOVE, 0, 2)
        val classMap = mapOf(
            0 to PointerClassification.GHOST,
            1 to PointerClassification.GHOST
        )
        val result = EventInjector.reconstructEvent(ev, classMap)
        assertNull("All-ghost 2-pointer event must return null", result)
    }

    // -------------------------------------------------------------------------
    // Test 5: Spatial separation with real PointerData objects
    // Ghost at (100, 100), human at (300, 100) → 200px separation
    // -------------------------------------------------------------------------

    @Test
    fun `spatial separation - ghost at 100x100 human at 300x100 is separated`() {
        val ghostPtrs = listOf(
            PointerData(0, 0, 100f, 100f, 0.030f, 0.012f, 1, 0f, 5f, 2f, 1000L)
        )
        val humanPtrs = listOf(
            PointerData(1, 1, 300f, 100f, 0.085f, 0.040f, 1, 0f, 15f, 12f, 1000L)
        )

        val result = SpatialSeparationGate.evaluate(ghostPtrs, humanPtrs)

        assertTrue("200px separation must be detected as isSeparated=true", result.isSeparated)
    }

    @Test
    fun `spatial separation - minDistance is 200px for pointers at (100,100) and (300,100)`() {
        val ghostPtrs = listOf(
            PointerData(0, 0, 100f, 100f, 0.030f, 0.012f, 1, 0f, 5f, 2f, 1000L)
        )
        val humanPtrs = listOf(
            PointerData(1, 1, 300f, 100f, 0.085f, 0.040f, 1, 0f, 15f, 12f, 1000L)
        )

        val minDist = SpatialSeparationGate.calculateMinDistance(ghostPtrs, humanPtrs)
        assertEquals("Distance between (100,100) and (300,100) must be 200px",
            200f, minDist, 0.001f)
    }

    @Test
    fun `spatial separation - pointers within 150px are NOT separated`() {
        val ghostPtrs = listOf(
            PointerData(0, 0, 100f, 100f, 0.030f, 0.012f, 1, 0f, 5f, 2f, 1000L)
        )
        val humanPtrs = listOf(
            PointerData(1, 1, 200f, 100f, 0.085f, 0.040f, 1, 0f, 15f, 12f, 1000L)
        )
        // Distance = 100px < SEPARATION_THRESHOLD_PX=150
        val result = SpatialSeparationGate.evaluate(ghostPtrs, humanPtrs)
        assertFalse("100px separation is below threshold, must NOT be separated", result.isSeparated)
    }

    @Test
    fun `spatial separation - factors contains spatial_separation_allowed when separated`() {
        val ghostPtrs = listOf(PointerData(0, 0, 100f, 100f, 0.03f, 0.01f, 1, 0f, 5f, 2f, 1000L))
        val humanPtrs = listOf(PointerData(1, 1, 300f, 100f, 0.08f, 0.04f, 1, 0f, 15f, 12f, 1000L))

        val result = SpatialSeparationGate.evaluate(ghostPtrs, humanPtrs)
        assertTrue("factors must have spatial_separation_allowed=true when separated",
            result.factors["spatial_separation_allowed"] == true)
    }

    // -------------------------------------------------------------------------
    // Test 6: Full pipeline → EventInjector consistency
    //
    // Run TierThreeSignals on a clear ghost Ctx → PointerClassification.GHOST
    // Run TierThreeSignals on a clear human Ctx → PointerClassification.HUMAN
    // Feed those to EventInjector reconstructEvent → verify correct filtering
    // -------------------------------------------------------------------------

    /** Classify a Ctx through Tier 3 + Fusion and return a PointerClassification. */
    private fun classifyViaFullPipeline(ctx: Ctx): PointerClassification {
        val votes   = TierThreeSignals.evaluate(ctx, ProtectionMode.BALANCED)
        val cluster = TierFourMetaAnalysis.evaluate(ctx)
        val fusion  = DecisionFusionEngine.evaluate(
            votes, cluster, DecisionFusionEngine.VoteMode.BALANCED
        )
        return when (fusion.verdict) {
            Verdict.GHOST   -> PointerClassification.GHOST
            Verdict.HUMAN   -> PointerClassification.HUMAN
            Verdict.UNKNOWN -> PointerClassification.UNKNOWN
        }
    }

    private fun ghostCtx(): Ctx = Ctx(
        dw    = 45,
        pts   = pointsWithJitter(10, 1.5f),
        ecc   = 2.8f,
        acc   = 0.003f,
        iv    = 500L,
        px    = 100f, py = 100f,
        prs   = 0.030f, p0 = 0.028f, pMx = 0.032f,
        hpv   = 0.00005f,
        sz    = 0.012f,
        ori   = 0.1f,
        tsDn  = 1000L, tsUp = 1045L,
        tsSty = -1L
    )

    private fun humanCtx(): Ctx = Ctx(
        dw    = 160,
        pts   = pointsWithJitter(10, 4.5f),
        ecc   = 1.5f,
        acc   = 0.013f,
        iv    = 500L,
        px    = 300f, py = 300f,
        prs   = 0.085f, p0 = 0.05f, pMx = 0.095f,
        hpv   = 0.0005f,
        sz    = 0.040f,
        ori   = 0.1f,
        tsDn  = 1000L, tsUp = 1160L,
        tsSty = -1L
    )

    @Test
    fun `TierThreeSignals classifies ghost ctx as GHOST`() {
        val ghostClass = classifyViaFullPipeline(ghostCtx())
        assertEquals("Ghost profile must classify as GHOST", PointerClassification.GHOST, ghostClass)
    }

    @Test
    fun `TierThreeSignals classifies human ctx as HUMAN`() {
        val humanClass = classifyViaFullPipeline(humanCtx())
        assertEquals("Human profile must classify as HUMAN", PointerClassification.HUMAN, humanClass)
    }

    @Test
    fun `full pipeline EventInjector consistency - ghost-ptr0 human-ptr1 filters correctly`() {
        // Classify both pointers through the real pipeline
        val ghostClass = classifyViaFullPipeline(ghostCtx())
        val humanClass = classifyViaFullPipeline(humanCtx())

        // Build class map: pointer 0 = ghost result, pointer 1 = human result
        val classMap = mapOf(
            0 to ghostClass,
            1 to humanClass
        )

        // Expect reconstructEvent to remove pointer 0 (ghost) and keep pointer 1 (human)
        assertEquals("Pipeline must classify pointer 0 as GHOST", PointerClassification.GHOST, ghostClass)
        assertEquals("Pipeline must classify pointer 1 as HUMAN", PointerClassification.HUMAN, humanClass)

        // Now feed into EventInjector with a mock event
        val ev = mockEventWithPointers(MotionEvent.ACTION_MOVE, 0, 2)
        stubEventFields(ev)
        `when`(ev.action).thenReturn(MotionEvent.ACTION_MOVE)

        val reconstructedMock = mock(MotionEvent::class.java)
        `when`(reconstructedMock.pointerCount).thenReturn(1)

        mockStatic(MotionEvent::class.java).use { staticMock ->
            staticMock.`when`<MotionEvent?> {
                MotionEvent.obtain(
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any(),
                    org.mockito.kotlin.any(), org.mockito.kotlin.any()
                )
            }.thenReturn(reconstructedMock)

            val result = EventInjector.reconstructEvent(ev, classMap)

            assertNotNull("Ghost removed, human kept → non-null event", result)
            assertNotSame("Must be reconstructed, not original", ev, result)
            assertEquals("Reconstructed event must have 1 human pointer", 1, result!!.pointerCount)
        }
    }

    @Test
    fun `full pipeline EventInjector consistency - all-ghost classMap returns null`() {
        // Classify ghost ctx
        val ghostClass = classifyViaFullPipeline(ghostCtx())
        assertEquals(PointerClassification.GHOST, ghostClass)

        // Both pointers are ghost
        val classMap = mapOf(0 to ghostClass, 1 to ghostClass)

        val ev = mockEventWithPointers(MotionEvent.ACTION_MOVE, 0, 2)
        stubEventFields(ev)

        val result = EventInjector.reconstructEvent(ev, classMap)
        assertNull("All-ghost classification must return null from reconstructEvent", result)
    }
}
