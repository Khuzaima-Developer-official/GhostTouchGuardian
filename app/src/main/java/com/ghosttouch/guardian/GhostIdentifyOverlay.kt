package com.ghosttouch.guardian

import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.*

/**
 * Ghost Identify Mode overlay — shows verdict, votes, factors, confidence bar,
 * and "✓ Correct" / "✗ Wrong" feedback buttons.
 * Displayed at touch location (+80px Y offset) for 2 seconds.
 *
 * Tasks 24.2–24.3, 27.1–27.3 (Requirements: 11.4, 15.3).
 */
class GhostIdentifyOverlay(ctx: Context) : View(ctx) {

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())

    @Volatile var isGhost: Boolean = false
    @Volatile var humanVotes: Int = 0
    @Volatile var ghostVotes: Int = 0
    @Volatile var confidence: Float = 0f
    @Volatile var factors: String = ""

    // --- Spot-blocking rework: WHERE the ghost happened + HOW BIG the contact was ---
    /** Touch location on screen (px). */
    @Volatile var posX: Float = 0f
    @Volatile var posY: Float = 0f
    /** Contact ellipse axes in px (touchMajor/touchMinor). 0 = unknown. */
    @Volatile var touchMajorPx: Float = 0f
    @Volatile var touchMinorPx: Float = 0f

    /** Invoked when the user taps "✗ Wrong" — caller wires threshold adjustment. Task 24.3. */
    var onWrong: (() -> Unit)? = null

    /** Invoked when the user taps "✓ Correct" — caller logs training confirmation. Task 27.3. */
    var onCorrect: (() -> Unit)? = null

    // --- Paints ---
    private val bgPaint = Paint().apply { color = 0xDD111820.toInt() }

    private val humanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00E676.toInt(); textSize = 48f; typeface = Typeface.DEFAULT_BOLD
    }
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF4B4B.toInt(); textSize = 48f; typeface = Typeface.DEFAULT_BOLD
    }
    private val ambigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFD600.toInt(); textSize = 48f; typeface = Typeface.DEFAULT_BOLD
    }
    private val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB0BEC5.toInt(); textSize = 28f; typeface = Typeface.MONOSPACE
    }
    // "✓ Correct" button — green tint
    private val correctBtnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF00E676.toInt(); textSize = 32f; typeface = Typeface.DEFAULT_BOLD
    }
    // "✗ Wrong" button — orange/red tint
    private val wrongBtnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF6E40.toInt(); textSize = 32f; typeface = Typeface.DEFAULT_BOLD
    }
    // Confidence bar background
    private val barBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2A3340.toInt()
    }
    // Confidence bar fill (colour set dynamically from verdict colour)
    private val barFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val rf = RectF()

    // Paint for the ghost-patch outline indicator (spot-blocking rework)
    private val patchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF4B4B.toInt(); style = Paint.Style.STROKE; strokeWidth = 4f
    }
    // Paint for recent-ghost dots
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF4B4B.toInt()
    }
    private val dotLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8E9BAE.toInt(); textSize = 22f; typeface = Typeface.MONOSPACE
    }

    // Card dimensions
    private val cardW = 480f
    private val cardH = 320f

    override fun onDraw(c: Canvas) {
        val pd = 16f

        // Background card
        rf.set(0f, 0f, cardW, cardH)
        c.drawRoundRect(rf, 18f, 18f, bgPaint)

        // Verdict label — green (human), red (ghost), yellow (ambiguous at exactly 0.5)
        val isAmbiguous = confidence == 0.5f
        val verdictPaint = when {
            isAmbiguous -> ambigPaint
            isGhost     -> ghostPaint
            else        -> humanPaint
        }
        val verdictText = when {
            isAmbiguous -> "⚠ AMBIGUOUS"
            isGhost     -> "▣ GHOST"
            else        -> "▢ HUMAN"
        }
        c.drawText(verdictText, pd, pd + 44f, verdictPaint)

        // Confidence percentage next to verdict
        val confPct = "${"%.0f".format(confidence * 100)}%"
        c.drawText(confPct, cardW - pd - infoPaint.measureText(confPct) - 4f, pd + 44f, infoPaint)

        // Vote / factor details row
        c.drawText(
            "H=$humanVotes  G=$ghostVotes  ${factors.take(36)}",
            pd, pd + 80f, infoPaint
        )

        // Spot-blocking rework: WHERE the ghost happened (touch location on screen)
        c.drawText(
            "pos: (${posX.toInt()}, ${posY.toInt()})",
            pd, pd + 140f, infoPaint
        )

        // Spot-blocking rework: HOW BIG the contact area was (ellipse axes in px)
        val areaText = if (touchMajorPx > 0f || touchMinorPx > 0f)
            "area: ${touchMajorPx.toInt()}×${touchMinorPx.toInt()} px"
        else
            "area: n/a"
        c.drawText(areaText, pd, pd + 170f, infoPaint)

        // Confidence bar
        val barTop  = pd + 96f
        val barBot  = barTop + 14f
        val barLeft = pd
        val barRight = cardW - pd
        rf.set(barLeft, barTop, barRight, barBot)
        c.drawRoundRect(rf, 7f, 7f, barBgPaint)
        val fillW = (barRight - barLeft) * confidence.coerceIn(0f, 1f)
        barFillPaint.color = verdictPaint.color
        rf.set(barLeft, barTop, barLeft + fillW, barBot)
        c.drawRoundRect(rf, 7f, 7f, barFillPaint)

        // Spot-blocking rework: for ghost verdicts, draw the blocked patch outline
        // (mini indicator: a red circle sized to the reported patch radius at the
        // nearest spot, clamped to fit the card).
        if (isGhost) {
            val nearest = GhostZoneBlocker.activeSpots()
                .minByOrNull { kotlin.math.hypot(it.first - posX, it.second - posY) }
            if (nearest != null) {
                val indR = nearest.third.coerceIn(12f, 34f)
                val cx = cardW - pd - indR - 8f
                val cy = barTop + 7f
                rf.set(cx - indR, cy - indR, cx + indR, cy + indR)
                c.drawOval(rf, patchPaint)
                c.drawText("patch r=${nearest.third.toInt()}px", cardW - pd - 96f,
                    cy + indR + 20f, dotLabelPaint)
            }
        }

        // Spot-blocking rework: compact recent-spots strip — up to 5 most recent
        // ghost spots from GhostZoneBlocker as small red dots with a label.
        val recent = GhostZoneBlocker.activeSpots().take(5)
        if (recent.isNotEmpty()) {
            val stripY = pd + 196f
            c.drawText("recent ghosts:", pd, stripY, dotLabelPaint)
            var dx = pd + dotLabelPaint.measureText("recent ghosts:") + 14f
            for (s in recent) {
                c.drawCircle(dx, stripY - 8f, 7f, dotPaint)
                dx += 26f
            }
        }

        // Divider line above buttons
        val divY = cardH - 60f
        val divPaint = Paint().apply { color = 0xFF2A3340.toInt() }
        c.drawLine(0f, divY, cardW, divY, divPaint)

        // "✓ Correct" (left half) and "✗ Wrong" (right half) buttons
        val btnY = cardH - 18f
        val correctLabel = "✓ Correct"
        val wrongLabel   = "✗ Wrong"
        // Centre each label within its half
        val halfW = cardW / 2f
        val correctX = halfW / 2f - correctBtnPaint.measureText(correctLabel) / 2f
        val wrongX   = halfW + halfW / 2f - wrongBtnPaint.measureText(wrongLabel) / 2f
        c.drawText(correctLabel, correctX, btnY, correctBtnPaint)
        c.drawText(wrongLabel,   wrongX,   btnY, wrongBtnPaint)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            if (e.x < cardW / 2f) {
                // Left half — "✓ Correct"
                onCorrect?.invoke()
            } else {
                // Right half — "✗ Wrong"
                onWrong?.invoke()
            }
            hide()
        }
        return true
    }

    /**
     * Show the overlay near the touch location for [durationMs] ms, then auto-hide.
     * Applies a +80 px Y offset so the card doesn't sit under the finger.
     *
     * Task 27.2: position with offset to avoid finger occlusion.
     */
    fun show(x: Float, y: Float, durationMs: Long = 2000L) {
        handler.removeCallbacksAndMessages(null)
        val offsetY = (y + 80f).coerceAtLeast(0f)
        try {
            try { wm.removeView(this) } catch (_: Exception) {}
            wm.addView(this, makeLp(x.toInt(), offsetY.toInt()))
        } catch (_: Exception) {}
        handler.postDelayed({ hide() }, durationMs)
        postInvalidate()
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        try { wm.removeView(this) } catch (_: Exception) {}
    }

    /**
     * Update displayed data and refresh. Called before [show] or while visible.
     *
     * Spot-blocking rework: [px]/[py] are the touch coordinates on screen and
     * [tMaj]/[tMin] the contact ellipse axes in px (0 = unknown → shown as n/a).
     * Defaults keep existing callers compiling.
     */
    fun update(
        ghost: Boolean, h: Int, g: Int, conf: Float, factorList: String,
        px: Float = 0f, py: Float = 0f,
        tMaj: Float = 0f, tMin: Float = 0f
    ) {
        isGhost = ghost
        humanVotes = h
        ghostVotes = g
        confidence = conf
        factors = factorList
        posX = px; posY = py
        touchMajorPx = tMaj; touchMinorPx = tMin
        postInvalidate()
    }

    private fun makeLp(x: Int, y: Int) = WindowManager.LayoutParams(
        500, 380,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") TYPE_PHONE,
        FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    ).also {
        it.gravity = Gravity.TOP or Gravity.START
        it.x = x
        it.y = y
    }
}
