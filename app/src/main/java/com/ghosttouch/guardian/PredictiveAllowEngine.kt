package com.ghosttouch.guardian

/**
 * Predictive Early Allow — detects obvious human touches at DOWN+MOVE,
 * allowing the gesture immediately without waiting for UP.
 *
 * CRITERIA for early allow (any 2 of):
 * 1. Accelerometer >= 0.020 m/s² (strong impact)
 * 2. Contact size >= 0.035 (flesh)
 * 3. Velocity > 300px/s after 50ms (intentional swipe)
 * 4. Touch inside safe zone
 *
 * Result: Gesture allowed within 50-100ms of DOWN instead of 200-500ms at UP.
 */
object PredictiveAllowEngine {

    data class EarlySignal(
        val hasStrongImpact: Boolean,
        val hasFleshContact: Boolean,
        val hasFastMotion: Boolean,
        val inSafeZone: Boolean,
        val score: Int  // 0-4
    )

    /**
     * Evaluate early signals at DOWN + first few MOVE events.
     * Returns score 0-4. If score >= 2, gesture is obvious HUMAN.
     */
    fun evaluate(
        ctx: Ctx,
        event: android.view.MotionEvent,
        pointerIndex: Int,
        sen: Sen,
        zones: List<Z>
    ): EarlySignal {
        var score = 0

        // 1. Strong accelerometer impact
        val impact = sen.analyzeImpact(ctx.tsDn, event.eventTime)
        val hasStrongImpact = impact.peak >= 0.020f
        if (hasStrongImpact) score++

        // 2. Flesh contact
        val pressure = event.getPressure(pointerIndex)
        val size = event.getSize(pointerIndex)
        val hasFleshContact = pressure >= 0.08f && size >= 0.035f
        if (hasFleshContact) score++

        // 3. Fast motion
        val velocity = if (ctx.pts.size >= 2) {
            VelocityAnalyzer.analyze(ctx.pts).velocity
        } else 0f
        val hasFastMotion = velocity > 300f
        if (hasFastMotion) score++

        // 4. Safe zone
        val x = event.getX(pointerIndex)
        val y = event.getY(pointerIndex)
        val inSafeZone = zones.any { it.has(x, y) }
        if (inSafeZone) score++

        return EarlySignal(
            hasStrongImpact, hasFleshContact, hasFastMotion, inSafeZone, score
        )
    }

    /**
     * Returns true if gesture should be pre-allowed (score >= 2).
     */
    fun shouldPreAllow(signal: EarlySignal): Boolean = signal.score >= 2
}
