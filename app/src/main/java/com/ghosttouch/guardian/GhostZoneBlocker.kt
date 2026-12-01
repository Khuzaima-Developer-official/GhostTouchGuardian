package com.ghosttouch.guardian

import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
import android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
import android.view.WindowManager.LayoutParams.TYPE_PHONE
import android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
import kotlin.math.hypot

/**
 * Dynamic spot-blocking: small overlay patches placed ONLY where ghost touches occur.
 * The rest of the screen has no overlay at all → fully smooth.
 *
 * ARCHITECTURE (v5 rework):
 * - Detection: GTGAccessibilityService (A.kt) passively observes all touches via
 *   onMotionEvent and classifies at UP via V5Classifier.fullDecide. onMotionEvent
 *   cannot consume events (known platform limitation).
 * - Blocking: THIS component. Once a ghost is located, a small touch-consuming
 *   patch covers that area, so subsequent touches there never reach the app.
 * - First-touch-in-new-area: exactly ONE ghost may leak (observed, then patched)
 *   before a patch exists. This is the accepted trade for a fully smooth screen
 *   everywhere outside ghost areas.
 * - The full-screen Ovr overlay disarms (detach) as soon as the first ghost is
 *   located OR after a calm period, whichever comes first.
 *
 * - reportGhost(x, y, radiusPx): create/extend a patch at that location.
 * - Patches consume all touches (ghost and human alike) inside them; they are
 *   sized around observed ghost contacts plus padding, and expire after
 *   [EXPIRE_MS] without a new ghost report.
 * - Overlapping reports merge into one patch (extends radius / refreshes expiry).
 * - Max [MAX_PATCHES]; LRU eviction.
 */
object GhostZoneBlocker {

    const val EXPIRE_MS = 8000L          // patch removed after 8s without a new ghost
    const val MAX_PATCHES = 8            // patches are tiny now, allow a few more
    const val MERGE_DIST = 60f           // keep patches separate unless truly adjacent
    const val BASE_RADIUS = 15f          // tiny floor for near-zero contacts
    const val PAD = 8f                   // user wants only 5–10px padding beyond contact
    const val SWEEP_INTERVAL_MS = 1500L   // expiry sweep period

    data class Spot(
        var cx: Float, var cy: Float,
        var radius: Float,
        var lastSeen: Long,
        val view: View,
        val lp: WindowManager.LayoutParams
    )

    private val handler = Handler(Looper.getMainLooper())
    private val spots = mutableListOf<Spot>()
    private var ctx: Context? = null
    private var wm: WindowManager? = null
    private var sweepRunning = false

    /** ElapsedRealtime when the last patch disappeared (−1 = never had patches). */
    @Volatile private var emptySince: Long = -1L
    @Volatile private var lastGhostAt: Long = -1L

    /** When true, patches draw a faint debug tint (Ghost Identify Mode). */
    @Volatile var showDebugTint: Boolean = false

    fun init(context: Context) {
        val appCtx = context.applicationContext
        ctx = appCtx
        wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (!sweepRunning) {
            sweepRunning = true
            handler.post(periodicExpiry)
        }
    }

    /** True if overlay windows can be added (permission granted + initialized). */
    fun canBlock(): Boolean {
        val c = ctx ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            android.provider.Settings.canDrawOverlays(c) else true
    }

    private val periodicExpiry: Runnable = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val it = spots.iterator()
            while (it.hasNext()) {
                val s = it.next()
                if (now - s.lastSeen > EXPIRE_MS) {
                    try { wm?.removeView(s.view) } catch (_: Exception) {}
                    it.remove()
                }
            }
            if (spots.isEmpty() && emptySince < 0L) emptySince = now
            handler.postDelayed(this, SWEEP_INTERVAL_MS)
        }
    }

    /**
     * Milliseconds the blocker has been completely empty (no patches).
     * Returns 0 while patches exist, or Long.MAX_VALUE if there never was a patch.
     */
    fun emptyForMs(): Long {
        if (spots.isNotEmpty()) return 0L
        if (emptySince < 0L) return Long.MAX_VALUE
        return SystemClock.elapsedRealtime() - emptySince
    }

    /** ElapsedRealtime of the last successful ghost report, or -1. */
    fun lastGhostAt(): Long = lastGhostAt

    /**
     * Report a ghost touch. Creates or extends a patch covering the contact.
     * Must not be called before [init] (silently ignored otherwise).
     *
     * @param x contact center X
     * @param y contact center Y
     * @param contactRadius approximate contact radius in px (touchMajor/2 is fine)
     */
    fun reportGhost(x: Float, y: Float, contactRadius: Float) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { reportGhost(x, y, contactRadius) }
            return
        }
        val window = wm ?: return
        val context = ctx ?: return
        val now = SystemClock.elapsedRealtime()
        val neededRadius = (contactRadius + PAD).coerceAtLeast(BASE_RADIUS)

        // Merge into nearby existing patch
        for (s in spots) {
            val d = hypot(s.cx - x, s.cy - y)
            if (d < MERGE_DIST + s.radius) {
                s.lastSeen = now
                emptySince = -1L
                lastGhostAt = now
                if (neededRadius > s.radius) {
                    s.radius = neededRadius
                    relayout(s)
                }
                return
            }
        }

        // LRU eviction
        while (spots.size >= MAX_PATCHES) {
            val oldest = spots.minByOrNull { it.lastSeen } ?: break
            try { window.removeView(oldest.view) } catch (_: Exception) {}
            spots.remove(oldest)
        }

        // New patch — a transparent touch-consuming view.
        val view = object : View(context) {
            override fun onTouchEvent(e: MotionEvent): Boolean = true  // consume everything
            override fun onDraw(c: Canvas) {
                if (showDebugTint) {
                    c.drawColor(0x22FF4B4B)  // faint red tint in Ghost Identify mode
                }
            }
        }
        val side = (neededRadius * 2).toInt()
        val lp = WindowManager.LayoutParams(
            side, side,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") TYPE_PHONE,
            FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).also {
            it.gravity = Gravity.TOP or Gravity.START
            it.x = (x - neededRadius).toInt().coerceAtLeast(0)
            it.y = (y - neededRadius).toInt().coerceAtLeast(0)
        }
        try {
            window.addView(view, lp)
            spots.add(Spot(x, y, neededRadius, now, view, lp))
            emptySince = -1L
            lastGhostAt = now
            L.i(Tags.OVERLAY,
                "GhostZoneBlocker: patch at ($x, $y) r=${neededRadius}px (${spots.size} active)")
        } catch (e: Exception) {
            L.w(Tags.OVERLAY, "GhostZoneBlocker: failed to add patch", e)
        }
    }

    private fun relayout(s: Spot) {
        val side = (s.radius * 2).toInt()
        s.lp.width = side; s.lp.height = side
        s.lp.x = (s.cx - s.radius).toInt().coerceAtLeast(0)
        s.lp.y = (s.cy - s.radius).toInt().coerceAtLeast(0)
        try { wm?.updateViewLayout(s.view, s.lp) } catch (_: Exception) {}
    }

    /** Recent ghost spots for display: (centerX, centerY, radius). */
    fun activeSpots(): List<Triple<Float, Float, Float>> =
        spots.map { Triple(it.cx, it.cy, it.radius) }

    fun clearAll() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { clearAll() }
            return
        }
        for (s in spots) { try { wm?.removeView(s.view) } catch (_: Exception) {} }
        spots.clear()
        emptySince = SystemClock.elapsedRealtime()
    }

    fun hasPatches(): Boolean = spots.isNotEmpty()
}
