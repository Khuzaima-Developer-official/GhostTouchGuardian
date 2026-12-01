package com.ghosttouch.guardian

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.PixelFormat
import android.os.*
import android.util.Log
import android.view.*
import android.view.WindowManager.LayoutParams.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.ghosttouch.guardian.L
import com.ghosttouch.guardian.Tags
import kotlin.math.sqrt

// Boot receiver
class Boot : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val p = P(ctx); if (!p.en && !p.pen) return
        ContextCompat.startForegroundService(ctx,
            Intent(ctx, Svc::class.java).apply { action = K.A_START })
    }
}

// Screen on/off receiver
class Scr(val onOn: ()->Unit, val onOff: ()->Unit) : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) = when(i.action) {
        Intent.ACTION_SCREEN_ON  -> onOn()
        Intent.ACTION_SCREEN_OFF -> onOff()
        else -> Unit
    }
}

// Stats overlay: draggable floating widget
class StatsOvr(ctx: Context) : View(ctx) {

    @Volatile var vrd: Vrd? = null
    @Volatile var ttl: Long = 0L
    @Volatile var confidence: Float = 0f
    // Task 28.1: current protection mode label
    @Volatile var mode: String = "BAL"
    // Task 28.2: classification latency, pointer count, spam indicator
    @Volatile var latencyUs: Long = 0L
    @Volatile var spamActive: Boolean = false
    @Volatile var pointerCount: Int = 0
    private var dox = 0f; private var doy = 0f

    private val bgP  = Paint().apply { color = 0xDD0A0F1A.toInt() }
    private val okP  = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=0xFF00E676.toInt(); textSize=38f; typeface=Typeface.MONOSPACE }
    private val blkP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=0xFFFF4B4B.toInt(); textSize=38f; typeface=Typeface.MONOSPACE }
    private val dimP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=0xFF8E9BAE.toInt(); textSize=30f; typeface=Typeface.MONOSPACE }
    private val wrnP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=0xFFFFD600.toInt(); textSize=30f; typeface=Typeface.MONOSPACE }
    private val rf   = RectF()

    override fun onDraw(c: Canvas) {
        val v = vrd
        // Task 28.1: 4-line display — verdict + H/G votes + mode, jitter + conf + why,
        //            total blocked + latency + spam, pointer count + mode detail
        val line1: String; val line2: String; val line3: String; val line4: String
        if (v == null) {
            line1 = "GTG  waiting…  [$mode]"; line2 = ""; line3 = ""; line4 = ""
        } else {
            // Line 1: verdict, votes, mode
            line1 = if (v.ghost)
                "▣ BLOCK  h=${v.h} g=${v.g}  [$mode]"
            else
                "▢ ALLOW  h=${v.h} g=${v.g}  [$mode]"
            // Line 2: jitter, confidence, why
            line2 = "jit=${if(v.j<0)"n/a" else "%.1f".format(v.j)}px  " +
                    "conf=${"%.0f".format(confidence * 100)}%  ${v.why}"
            // Line 3 (task 28.2): total blocked + latency + spam indicator
            val latMs = latencyUs / 1000f
            val spamTag = if (spamActive) "  ⚠SPAM" else ""
            line3 = "blk=$ttl  lat=${"%.1f".format(latMs)}ms$spamTag"
            // Line 4 (task 28.2): pointer count
            line4 = "ptrs=$pointerCount"
        }
        val lh=44f; val pd=18f; val rows=if(v==null) 1 else 4
        val w=560f; val h=pd*2+rows*lh
        rf.set(0f,0f,w,h)
        c.drawRoundRect(rf, 16f, 16f, bgP)
        val p1 = if (v!=null && v.ghost) blkP else okP
        c.drawText(line1, pd, pd+lh-6f, p1)
        if (v != null) {
            c.drawText(line2, pd, pd+lh*2-6f, dimP)
            // Use warning colour for line3 when spam is active
            val p3 = if (spamActive) wrnP else dimP
            c.drawText(line3, pd, pd+lh*3-6f, p3)
            c.drawText(line4, pd, pd+lh*4-6f, dimP)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val loc = IntArray(2); getLocationOnScreen(loc)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dox=e.rawX-loc[0]; doy=e.rawY-loc[1] }
            MotionEvent.ACTION_MOVE -> {
                val nx=(e.rawX-dox).toInt(); val ny=(e.rawY-doy).toInt()
                try {
                    (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                        .updateViewLayout(this, mkLp(nx, ny))
                } catch(e: Exception) {
                    L.w(Tags.OVERLAY, "Failed to update stats overlay layout", e)
                }
            }
        }
        return true
    }

    companion object {
        fun mkLp(x:Int=0, y:Int=100): WindowManager.LayoutParams =
            WindowManager.LayoutParams(
                580, WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    TYPE_APPLICATION_OVERLAY
                else @Suppress("DEPRECATION") TYPE_PHONE,
                FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN or FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
            ).also { it.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; it.x=x; it.y=y }
    }
}

// Interception overlay: the ONLY real blocking path in v5.
// The accessibility service (A.kt) is a passive observer; it cannot consume events,
// so all actual touch blocking happens here via onTouchEvent returning true.
class Ovr(ctx: Context, private val sv: Svc) : View(ctx) {

    private val bld = CtxBuilder()
    private val hnd = Handler(Looper.getMainLooper())
    private var passThrough = false

    // v5: track allowed touches too, so the full pipeline can run at UP (leak detection).
    // True between an allowed DOWN and its UP while events still reach this overlay.
    private var trackingAllowed = false

    private val reArm = Runnable {
        if (passThrough) {
            passThrough = false
            if (!sv.spotModeActive()) sv.updateOvrFlags(false)
        }
    }

    private fun openPassThrough() {
        passThrough = true
        if (!sv.spotModeActive()) sv.updateOvrFlags(true)
        hnd.removeCallbacks(reArm)
        hnd.postDelayed(reArm, K.PT)
    }

    override fun onHoverEvent(e: MotionEvent): Boolean {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS &&
            e.actionMasked == MotionEvent.ACTION_HOVER_EXIT) {
            St.lSty = e.eventTime
            StylusMonitor.recordStylusTouch(e.eventTime)  // v4.2.0
        }
        return false
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val tool = e.getToolType(0)

        if (tool == MotionEvent.TOOL_TYPE_STYLUS) {
            if (e.actionMasked == MotionEvent.ACTION_UP ||
                e.actionMasked == MotionEvent.ACTION_CANCEL) {
                St.lSty = e.eventTime
                StylusMonitor.recordStylusTouch(e.eventTime)  // v4.2.0
            }
            return false
        }

        if (sv.p.pen) {
            sv.blocked(Vrd(true,0,9,-1f,"PenMode"), null)
            return true
        }

        when (e.actionMasked) {

            MotionEvent.ACTION_DOWN -> {
                // v5 blocking path: quick gate with instant signals only.
                val v = V5Classifier.quickDecide(
                    e, sv.sen, sv.cachedZones, sv.p.pen, sv.p.mode
                )

                if (v.ghost) {
                    // Blocked at DOWN — the overlay consumes the gesture from here on.
                    bld.down(e)
                    trackingAllowed = false
                    // Spot-blocking rework: feed the ghost location to GhostZoneBlocker
                    // so a dynamic patch is created/extended over this area.
                    GhostZoneBlocker.reportGhost(
                        e.x, e.y,
                        (e.touchMajor / 2f).coerceAtLeast(8f)
                    )
                    sv.blocked(v, null)
                    // First ghost located → full-screen Ovr disarms permanently
                    // (detection continues via the accessibility service).
                    sv.requestSpotMode()
                    // St is updated at UP (after bld.up) so the full pipeline's iv
                    // reflects the true consecutive-gesture interval.
                    return true
                }

                // Allowed at DOWN — pass the gesture through, but start a builder so
                // the full pipeline can run at UP if events still arrive here (leak
                // detection). Normally the gesture goes below and no UP reaches us.
                bld.down(e)
                trackingAllowed = true
                St.lt = e.eventTime; St.lx = e.x; St.ly = e.y; St.lUp = e.eventTime
                ModeMetrics.recordTouch(sv.p.mode)
                openPassThrough()
                sv.allowed(v, e.x, e.y)
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                bld.move(e)
                // For gestures allowed at DOWN, forward events below when they still arrive.
                return !trackingAllowed
            }

            MotionEvent.ACTION_UP -> {
                val startNs = SystemClock.elapsedRealtimeNanos()
                val c = bld.up(e, sv.sen)
                // v5 blocking path: full Tier 1→4 + fusion re-evaluation.
                val v = V5Classifier.fullDecide(
                    c, e, 0, sv.sen, sv.cachedZones, sv.p.pen, sv.p.mode,
                    spamActive = false
                )
                val elapsedUs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000L
                sv.updateOvrMetrics(elapsedUs, e.pointerCount, false)

                // Refresh burst state AFTER the Ctx is built (iv was read from the
                // previous gesture), so the next DOWN sees a real consecutive interval.
                St.lt = e.eventTime; St.lx = e.x; St.ly = e.y; St.lUp = e.eventTime

                if (trackingAllowed) {
                    // Gesture was allowed at DOWN (already passed through).
                    if (v.ghost) {
                        // Leak — a ghost slipped past the quick gate. This is the
                        // expected "first touch in a new area" leak of the
                        // spot-blocking rework: the touch is observed here, and a
                        // patch is created so subsequent touches in this area are
                        // consumed by GhostZoneBlocker.
                        ModeMetrics.recordLeak(sv.p.mode)
                        Stats.recordHourlyLeak(
                            java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))
                        GhostZoneBlocker.reportGhost(
                            e.x, e.y,
                            (e.touchMajor / 2f).coerceAtLeast(8f)
                        )
                        L.w(Tags.DETECTION,
                            "LEAK: allowed at DOWN but full pipeline says ghost (${v.why}) — patched at (${e.x}, ${e.y})")
                    }
                    trackingAllowed = false
                    return false
                }

                // Gesture was blocked at DOWN — post-hoc re-evaluation for learning.
                if (!v.ghost) {
                    // False block: the DOWN gate blocked a human touch.
                    L.w(Tags.DETECTION, "FALSE BLOCK? ${v.why} h=${v.h} g=${v.g} j=${v.j}")
                    Stats.recordFalsePositive()
                    Rec.adjustForFalsePositive(sv.p)
                    ModeMetrics.recordFalseBlock(sv.p.mode)
                } else {
                    // Confirmed ghost block — correctly handled.
                    ModeMetrics.recordTouch(sv.p.mode)
                }

                // Learning-only update: the block was already accounted at DOWN.
                sv.postHoc(v, c)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (!trackingAllowed) {
                    St.lt = e.eventTime; St.lx = e.x; St.ly = e.y; St.lUp = e.eventTime
                }
                trackingAllowed = false
                return true
            }
        }
        return true
    }
}

// Foreground service
class Svc : Service() {

    lateinit var p:  P
    lateinit var sen:Sen
    lateinit var wm: WindowManager
    private var ovr: Ovr?      = null
    private var ovrLp: WindowManager.LayoutParams? = null
    internal var sov: StatsOvr? = null
    private var gioOvr: GhostIdentifyOverlay? = null   // Ghost Identify overlay — Task 24.2
    private var scr: Scr?      = null
    @Volatile internal var cachedZones: List<Z> = emptyList()

    // --- Spot-blocking rework (dynamic patches) ------------------------------

    /** True once the full-screen Ovr has been permanently disarmed in favour of
     *  dynamic GhostZoneBlocker patches. Once set, [attachOvr] refuses to re-arm
     *  the full-screen overlay; only the [spotManager] may clear it (after the
     *  blocker has been empty for > SPOT_REARM_MS). */
    @Volatile private var spotMode = false

    /** Arm-to-calm window: if the full-screen Ovr sees no ghost within this
     *  period it disarms (spot mode), relying on accessibility observation. */
    private val calmMs = 10_000L

    /** If the blocker has zero patches for this long, return to detection mode
     *  (re-attach the full-screen Ovr). */
    private val spotRearmMs = 30_000L

    private val spotHnd = Handler(Looper.getMainLooper())
    private val spotManager = object : Runnable {
        override fun run() {
            // Detection-mode fallback: if the blocker has been empty long enough,
            // re-attach the full-screen overlay so DOWN-level blocking resumes.
            if (spotMode && (p.en || p.pen) &&
                GhostZoneBlocker.emptyForMs() > spotRearmMs) {
                L.i(Tags.OVERLAY,
                    "Spot blocker empty for >${spotRearmMs / 1000}s — returning to full-screen detection mode")
                spotMode = false
                attachOvr()
            }
            spotHnd.postDelayed(this, 5_000L)
        }
    }
    private val calmTimer = Runnable {
        if (!spotMode && ovr != null && !GhostZoneBlocker.hasPatches()) {
            L.i(Tags.OVERLAY, "Calm period elapsed with no ghost — disarming full-screen overlay")
            enterSpotMode()
        }
    }

    companion object { @Volatile var inst: Svc? = null }

    override fun onCreate() {
        super.onCreate(); inst = this
        L.i(Tags.SERVICE, "Service creating")
        p   = P(this)
        sen = Sen(this).also { it.start() }
        wm  = getSystemService(WINDOW_SERVICE) as WindowManager
        GhostZoneBlocker.init(this)   // spot-blocking rework
        GhostZoneBlocker.showDebugTint = p.ghostIdentify
        Rec.load(p)
        Stats.init(this)      // load adaptive thresholds
        Rec.open(this)   // open CSV log file
        reloadZones()   // cache safe zones
        mkCh(); startFg()
        if (p.en || p.pen) attachOvr()
        if (p.stats)        attachSov()
        regScr()
        spotHnd.post(spotManager)   // re-arm / expiry watchdog
        L.i(Tags.SERVICE, "Service created successfully")
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        L.i(Tags.SERVICE, "onStartCommand action=${i?.action}")
        mkCh(); startFg()
        when (i?.action) {
            K.A_TOGGLE -> {
                p.en = !p.en
                if (p.en) attachOvr() else { detachOvr(); GhostZoneBlocker.clearAll() }
                updN()
            }
            K.A_PEN    -> {
                p.pen= !p.pen
                if (p.pen) attachOvr() else if (!p.en) { detachOvr(); GhostZoneBlocker.clearAll() }
                updN()
            }
            K.A_STATS  -> { p.stats= !p.stats; if(p.stats) attachSov() else detachSov(); updN() }
            K.A_WRONG  -> {
                val msg = Rec.err(p)
                android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
                updN()
            }
            K.A_STOP   -> { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
            K.A_MODE   -> {
                // Task 19.2 — forward mode reload to the accessibility service if running
                GTGAccessibilityService.inst?.reloadMode()
            }
            K.A_GHOST_ID -> {
                // Task 24.1 — toggle Ghost Identify Mode
                p.ghostIdentify = !p.ghostIdentify
                // Spot-blocking rework: patches show a faint tint in identify mode
                GhostZoneBlocker.showDebugTint = p.ghostIdentify
                updN()
            }
        }
        return START_STICKY
    }

    fun reloadZones() {
        cachedZones = ZStore.fromJson(p.zns)
        GTGAccessibilityService.inst?.reloadZones()
        L.i(Tags.SERVICE, "Reloaded ${cachedZones.size} safe zones")
    }

    /** True when the blocking overlay is attached — used by GTGAccessibilityService
     *  to decide whether it is the recording path (v5: overlay owns recording). */
    fun overlayActive(): Boolean = ovr != null

    fun blocked(v: Vrd, c: Ctx?) {
        // v5: the overlay is the ONLY blocking path, and GTGAccessibilityService is a
        // passive observer that records nothing while the overlay is attached — so
        // the overlay path always owns the accounting here.
        p.blk = p.blk + 1
        Stats.recordBlock(v.why)
        Rec.rec(v, c)   // record to CSV + store as last for error feedback
        L.d(Tags.DETECTION, "BLOCK h=${v.h} g=${v.g} j=${v.j} ${v.why}")
        // Spot-blocking rework: feed the fallback/pen-less path's ghost location
        // to the blocker so dynamic patches form (pen-mode blocks are NOT ghost
        // locations — they are ordinary fingers; no patch is created for them).
        if (!p.pen) {
            val bx = c?.px ?: St.lx
            val by = c?.py ?: St.ly
            if (bx > 0f || by > 0f) {
                // No touch geometry on this path — pass a small assumed contact
                // radius; GhostZoneBlocker's 15px floor keeps the patch minimal.
                GhostZoneBlocker.reportGhost(bx, by, 15f)
                requestSpotMode()
            }
        }
        // Tasks 28.1/28.2: update stats overlay with mode, latency, spam, pointers
        sov?.let {
            it.vrd=v; it.confidence=0.5f; it.ttl=p.blk
            it.mode = p.mode.name.take(3)
            it.postInvalidate()
        }
        showGhostIdentify(v, c?.pts?.lastOrNull()?.first  ?: St.lx,
                             c?.pts?.lastOrNull()?.second ?: St.ly)
        updN()
    }

    /** Post-hoc re-evaluation at ACTION_UP of a DOWN-blocked gesture.
     *  Learning only — the block itself was already accounted at DOWN. */
    fun postHoc(v: Vrd, c: Ctx?) {
        Rec.rec(v, c)   // full Ctx available — best CSV record for adaptive learning
        L.d(Tags.DETECTION, "POST-HOC h=${v.h} g=${v.g} j=${v.j} ${v.why}")
        sov?.let {
            it.vrd=v; it.confidence=0.5f; it.ttl=p.blk
            it.mode = p.mode.name.take(3)
            it.postInvalidate()
        }
        showGhostIdentify(v, c?.pts?.lastOrNull()?.first  ?: St.lx,
                             c?.pts?.lastOrNull()?.second ?: St.ly)
    }

    fun allowed(v: Vrd, x: Float, y: Float) {
        // v5: overlay owns accounting (see blocked()).
        Stats.recordAllow(v.why)
        Rec.rec(v, null)    // record to CSV (no full Ctx for passed touches)
        L.d(Tags.DETECTION, "ALLOW h=${v.h} g=${v.g} ${v.why}")
        // Tasks 28.1/28.2: update stats overlay
        sov?.let {
            it.vrd=v; it.confidence=0.5f; it.ttl=p.blk
            it.mode = p.mode.name.take(3)
            it.postInvalidate()
        }
        // Ghost Identify shows HUMAN verdicts too (Task 24.2 extension).
        showGhostIdentify(v, x, y)
    }

    /** Tasks 28.2: update performance metrics on the stats overlay. Can be called from any thread. */
    fun updateOvrMetrics(latencyUs: Long, pointerCount: Int, spamActive: Boolean) {
        sov?.let {
            it.latencyUs = latencyUs
            it.pointerCount = pointerCount
            it.spamActive = spamActive
            it.postInvalidate()
        }
    }

    // Ghost Identify Mode overlay — Tasks 24.2–24.3 (Requirements: 11.4, 15.3)
    private fun showGhostIdentify(v: Vrd, x: Float, y: Float) {
        if (!p.ghostIdentify || !canOvr()) return
        val overlay = gioOvr ?: GhostIdentifyOverlay(this).also { ovl ->
            ovl.onWrong = {
                // Adjust thresholds based on what was wrong (Task 24.3)
                if (v.ghost) {
                    Stats.recordFalsePositive()
                    Rec.adjustForFalsePositive(p)
                } else {
                    Stats.recordFalseNegative()
                    Rec.adjustForFalseNegative(p)
                }
                android.widget.Toast.makeText(
                    this, "Feedback recorded, thresholds adjusted", android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            ovl.onCorrect = {
                // Log training confirmation (Task 27.3)
                Rec.recTraining(v, Rec.lastC, emptyMap(), 0.5f)
                android.widget.Toast.makeText(
                    this, "Confirmed — logged for training", android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            gioOvr = ovl
        }
        // Spot-blocking rework: pass touch location for display. Ctx carries no
        // touchMajor/Minor, so contact geometry is reported as n/a (0) here;
        // the accessibility path (A.kt) supplies real values.
        overlay.update(v.ghost, v.h, v.g, 0.5f, v.why, x, y, 0f, 0f)
        overlay.show(x, y)
    }

    // Overlay management
    private fun mkLp(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            MATCH_PARENT, MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") TYPE_PHONE,
            FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

    private fun attachOvr() {
        if (spotMode) return   // permanent spot mode — never re-arm the full-screen overlay
        if (ovr != null || !canOvr()) return
        L.i(Tags.OVERLAY, "Attaching main overlay")
        ovrLp = mkLp()
        ovr = Ovr(this, this).also { wm.addView(it, ovrLp!!) }
        // Spot-blocking rework: if no ghost is observed within the calm window,
        // disarm the full-screen overlay (detection continues via the
        // accessibility service; blocking via dynamic patches).
        spotHnd.removeCallbacks(calmTimer)
        spotHnd.postDelayed(calmTimer, calmMs)
    }
    private fun detachOvr() {
        L.i(Tags.OVERLAY, "Detaching main overlay")
        spotHnd.removeCallbacks(calmTimer)
        ovr?.let{try{wm.removeView(it)}catch(e: Exception){
            L.w(Tags.OVERLAY, "Failed to detach overlay", e)
        }}; ovr=null; ovrLp=null
    }

    // --- Spot-blocking rework: full-screen ↔ patch handoff --------------------

    /**
     * Request permanent pass-through of the full-screen overlay in favour of
     * GhostZoneBlocker patches. Called when the first ghost is located
     * (i.e. `GhostZoneBlocker.hasPatches()`). Posted — may be invoked from
     * inside Ovr.onTouchEvent, so the detach must happen outside dispatch.
     */
    fun requestSpotMode() {
        if (spotMode || !GhostZoneBlocker.hasPatches()) return
        spotHnd.post { enterSpotMode() }
    }

    /** Permanently disarm the full-screen Ovr: FLAG_NOT_TOUCHABLE + detach. */
    private fun enterSpotMode() {
        if (spotMode) return
        if (!GhostZoneBlocker.hasPatches() && ovr == null) return
        spotMode = true
        spotHnd.removeCallbacks(calmTimer)
        updateOvrFlags(true)   // permanent pass-through while still attached…
        detachOvr()           // …then detach entirely (cleaner: zero interference)
        L.i(Tags.OVERLAY,
            "Spot mode active — full-screen overlay disarmed, blocking via GhostZoneBlocker patches")
    }

    /** True once the full-screen overlay has permanently handed off to
     *  GhostZoneBlocker spot patches. */
    fun spotModeActive(): Boolean = spotMode

    fun updateOvrFlags(passThrough: Boolean) {
        val lp = ovrLp ?: return
        val o = ovr ?: return
        if (passThrough) lp.flags = lp.flags or FLAG_NOT_TOUCHABLE
        else lp.flags = lp.flags and FLAG_NOT_TOUCHABLE.inv()
        try { wm.updateViewLayout(o, lp) } catch(e: Exception) {
            L.w(Tags.OVERLAY, "Failed to update overlay flags", e)
        }
    }

    private fun attachSov() {
        if (sov != null || !canOvr()) return
        L.i(Tags.OVERLAY, "Attaching stats overlay")
        sov = StatsOvr(this).also { wm.addView(it, StatsOvr.mkLp()) }
    }
    private fun detachSov() {
        L.i(Tags.OVERLAY, "Detaching stats overlay")
        sov?.let{try{wm.removeView(it)}catch(e: Exception){
            L.w(Tags.OVERLAY, "Failed to detach stats overlay", e)
        }}; sov=null
    }

    private fun canOvr() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
        android.provider.Settings.canDrawOverlays(this) else true

    private fun regScr() {
        scr = Scr(
            onOn  = { sen.start(); if (p.en||p.pen) attachOvr(); TierTwoValidators.onScreenOn() },
            onOff = { sen.stop(); TierTwoValidators.onScreenOff() }
        )
        ContextCompat.registerReceiver(this, scr,
            IntentFilter().also {
                it.addAction(Intent.ACTION_SCREEN_ON)
                it.addAction(Intent.ACTION_SCREEN_OFF)
            }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onTaskRemoved(r: Intent?) {
        if (p.en || p.pen) ContextCompat.startForegroundService(this,
            Intent(this, Svc::class.java).apply { action = K.A_START })
    }

    override fun onDestroy() {
        L.i(Tags.SERVICE, "Service destroying")
        super.onDestroy()
        spotHnd.removeCallbacksAndMessages(null)   // stop spot-mode manager + calm timer
        detachOvr(); detachSov()
        gioOvr?.hide(); gioOvr = null
        sen.stop()
        Rec.close()
        scr?.let { try { unregisterReceiver(it) } catch(e: Exception){
            L.w(Tags.SERVICE, "Failed to unregister screen receiver", e)
        } }
        // Clear dynamic patches unless the accessibility service is still running
        // and may keep feeding them (it reports ghosts independently).
        if (GTGAccessibilityService.inst == null) GhostZoneBlocker.clearAll()
        inst = null
        L.i(Tags.SERVICE, "Service destroyed")
    }

    override fun onBind(i: Intent?): IBinder? = null

    // Notification
    private fun mkCh() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(K.CH_ID) != null) return
        nm.createNotificationChannel(NotificationChannel(
            K.CH_ID, "Ghost Touch Guardian", NotificationManager.IMPORTANCE_MIN
        ).apply { setShowBadge(false); lockscreenVisibility=Notification.VISIBILITY_SECRET })
    }

    private fun startFg() = try {
        val n = buildN()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            startForeground(K.N_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(K.N_ID, n)
    } catch(e: Exception) {
        L.e(Tags.SERVICE, "Failed to start foreground service", e)
    }

    fun updN() = (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
        .notify(K.N_ID, buildN())

    private fun spi(code:Int, act:String) = PendingIntent.getService(this, code,
        Intent(this, Svc::class.java).apply { action=act },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun buildN(): Notification {
        val txt = when { p.pen->"🖊 S-Pen exclusive · ${p.blk} blocked"
                         p.en ->"✅ Active · ${p.blk} blocked"
                         else ->"⏸ Paused" }
        return NotificationCompat.Builder(this, K.CH_ID)
            .setContentTitle("Ghost Touch Guardian").setContentText(txt)
            .setSmallIcon(R.drawable.ic_shield).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0,
                Intent(this, UI::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .addAction(R.drawable.ic_shield, if(p.en) "Pause" else "Resume", spi(1,K.A_TOGGLE))
            .addAction(R.drawable.ic_shield, if(p.pen) "🖊 ON"  else "🖊 OFF", spi(2,K.A_PEN))
            .addAction(R.drawable.ic_shield, if(p.stats)"Stats▲"else "Stats▽", spi(3,K.A_STATS))
            .addAction(R.drawable.ic_shield, "Wrong?", spi(4,K.A_WRONG))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build()
    }
}

