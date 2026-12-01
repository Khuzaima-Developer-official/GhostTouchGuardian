package com.ghosttouch.guardian

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.MotionEvent
import android.view.WindowManager
import android.view.WindowManager.LayoutParams.*
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat

/**
 * GTGAccessibilityService — v5 passive signal/metrics source.
 *
 * Primary blocking path : the Ovr overlay (Svc.kt) consumes ghost touches directly;
 *                        its onTouchEvent returning true is the only real blocking
 *                        mechanism (onMotionEvent cannot consume events).
 * This service          : observes MotionEvents and records metrics (Rec/Stats/
 *                        ModeMetrics/SpamOverride) ONLY while the overlay is not
 *                        the active blocking path, so nothing is double-counted.
 *
 * Task 1.1 – service infrastructure + AccessibilityServiceInfo config
 * Task 1.2 – onMotionEvent() hook with timing instrumentation
 * Task 1.3 – overlay fallback flag + initOverlayFallback()
 */
class GTGAccessibilityService : AccessibilityService() {

    // --- companion -----------------------------------------------------------

    companion object {
        @Volatile var inst: GTGAccessibilityService? = null
        private const val TAG_SVC = "A"
    }

    // --- state ---------------------------------------------------------------

    /** True when running in overlay-fallback mode (AccessibilityService not usable). */
    @Volatile var overlayMode: Boolean = false
        private set

    /**
     * Task 19.2 — current ProtectionMode, applied immediately without service restart.
     * Written only via reloadMode(); reads are lock-free via @Volatile.
     */
    @Volatile var currentMode: ProtectionMode = ProtectionMode.BALANCED
        private set

    lateinit var p: P
    lateinit var sen: Sen

    private var wm: WindowManager? = null
    private var fallbackOvr: android.view.View? = null
    private var fallbackOvrLp: WindowManager.LayoutParams? = null

    // Task 2.2 — per-pointer CtxBuilder tracking for multi-touch
    private val pointerTracker = PerPointerTracker()

    // Spam override state tracker (Task 12.1–12.4)
    private val spamOverride = SpamOverride()

    // Notification debounce: only call updN() every 5 ghost blocks
    private var pendingNotifUpdate = 0

    // Cached safe zones — reloaded on service connect and preference change (avoid per-event JSON parse)
    @Volatile private var cachedZones: List<Z> = emptyList()

    // Fix G: screen on/off receiver to keep TierTwoValidators.isScreenOn in sync
    private var screenReceiver: android.content.BroadcastReceiver? = null

    // --- lifecycle -----------------------------------------------------------

    override fun onServiceConnected() {
        inst = this
        L.i(Tags.SERVICE, "GTGAccessibilityService connected")

        p   = P(this)
        sen = Sen(this).also { it.start() }
        currentMode = p.mode  // Task 19.2 — load persisted mode on connect
        reloadZones()          // Prime zone cache before first touch arrives

        // Task 1.1 — configure AccessibilityServiceInfo programmatically.
        // The XML config already declares the flags; we reinforce them here so
        // the service works even on devices that partially ignore the XML.
        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_TOUCH_INTERACTION_START or
                         AccessibilityEvent.TYPE_TOUCH_INTERACTION_END
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE or
                    AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
            notificationTimeout = 0
        }
        serviceInfo = info
        L.i(Tags.SERVICE, "AccessibilityServiceInfo configured: " +
            "eventTypes=0x${info.eventTypes.toString(16)}, flags=0x${info.flags.toString(16)}")

        // Task 1.3 — decide operating mode
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        checkOperatingMode()

        // Initialize global components (mirrors Svc.onCreate pattern)
        Rec.load(p)
        Stats.init(this)
        Rec.open(this)

        // Spot-blocking rework: dynamic patch blocker + identify-mode tint
        GhostZoneBlocker.init(this)
        GhostZoneBlocker.showDebugTint = p.ghostIdentify

        startFg()
        L.i(Tags.SERVICE, "GTGAccessibilityService fully initialized, overlayMode=$overlayMode")

        // Fix G: register screen on/off so TierTwoValidators.isScreenOn stays in sync
        // even when Svc is not running.
        val screenFilter = android.content.IntentFilter().also {
            it.addAction(android.content.Intent.ACTION_SCREEN_ON)
            it.addAction(android.content.Intent.ACTION_SCREEN_OFF)
        }
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context, intent: android.content.Intent) {
                when (intent.action) {
                    android.content.Intent.ACTION_SCREEN_ON  -> TierTwoValidators.onScreenOn()
                    android.content.Intent.ACTION_SCREEN_OFF -> TierTwoValidators.onScreenOff()
                }
            }
        }
        androidx.core.content.ContextCompat.registerReceiver(
            this, receiver, screenFilter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        screenReceiver = receiver
    }

    /** Task 1.3 — check overlay permission and choose operating mode. */
    private fun checkOperatingMode() {
        val canOverlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            Settings.canDrawOverlays(this) else true

        if (canOverlay) {
            // AccessibilityService is the primary mechanism; overlay is available as fallback.
            overlayMode = false
            L.i(Tags.SERVICE, "Operating in AccessibilityService mode (overlay available as fallback)")
        } else {
            // No overlay permission — stay in AccessibilityService mode but flag that overlay
            // fallback cannot be initialized. If the service were ever unavailable, there
            // would be no fallback; warn the user via log.
            overlayMode = false
            L.w(Tags.OVERLAY, "SYSTEM_ALERT_WINDOW not granted — overlay fallback unavailable")
        }

        // If, for any reason, we need to fall back to the overlay (e.g. the accessibility
        // permission is revoked at runtime), initOverlayFallback() can be called.
        if (overlayMode) initOverlayFallback()
    }

    /**
     * Task 1.3 — initialize the existing v4.2.0 Ovr overlay system as a fallback.
     *
     * Full Ovr integration requires a Svc reference (Ovr's constructor takes `sv: Svc`).
     * That coupling is resolved when Svc.kt is updated in a later task. For now we log
     * a warning and set the flag so the notification text reflects the correct mode.
     */
    private fun initOverlayFallback() {
        overlayMode = true
        L.w(Tags.OVERLAY, "Overlay fallback requested — full Ovr integration deferred to Svc.kt update")
        // Future: wm?.addView(Ovr(this, svcRef), mkOvrLp())
        updN()
    }

    // --- Task 19.2: mode reload without service restart ----------------------

    /**
     * Re-reads PK_MODE preference and applies the new ProtectionMode immediately.
     * Safe to call from any thread; currentMode is @Volatile.
     */
    fun reloadMode() {
        val newMode = p.mode
        if (newMode != currentMode) {
            L.i(Tags.SERVICE, "ProtectionMode changed: $currentMode → $newMode")
            currentMode = newMode
            ModeMetrics.reset() // reset counters on mode change
        }
    }

    /**
     * Handles intent actions sent to the accessibility service.
     * Currently supports K.A_MODE to trigger a mode reload.
     */
    override fun onStartCommand(intent: android.content.Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == K.A_MODE) {
            reloadMode()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    // --- Task 1.2: touch interception ----------------------------------------

    /**
     * onMotionEvent() — v5 passive observation path.
     *
     * onMotionEvent() is a VOID observation callback: it CANNOT consume or block
     * touch events. The real blocking happens in the Ovr overlay (Svc.kt), which
     * consumes touches via onTouchEvent returning true. This service only records
     * metrics (Rec / Stats / ModeMetrics / SpamOverride) when the overlay is NOT
     * the active blocking path, so nothing is double-counted.
     */
    override fun onMotionEvent(event: MotionEvent) {
        val svc = Svc.inst
        if (svc != null && svc.overlayActive()) {
            // The overlay is attached and owns both blocking and recording.
            return
        }

        val action = event.actionMasked

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                pointerTracker.onDown(event, 0)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                pointerTracker.onDown(event, event.actionIndex)
            }
            MotionEvent.ACTION_MOVE -> {
                pointerTracker.onMove(event)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val idx = if (action == MotionEvent.ACTION_UP) 0 else event.actionIndex
                val ctx = pointerTracker.onUp(event, idx, sen)

                if (ctx != null) {
                    val pointerId = event.getPointerId(idx)
                    val v = classifyVrd(ctx, event, idx)
                    val classification =
                        if (v.ghost) PointerClassification.GHOST
                        else PointerClassification.HUMAN

                    // Per-pointer classification map. Pointers other than the one
                    // finishing now have no completed Ctx — mark them UNKNOWN (not
                    // HUMAN) so SpamOverride counts only explicit verdicts (L6 fix).
                    val classMap = mutableMapOf<Int, PointerClassification>()
                    for (i in 0 until event.pointerCount) {
                        val pid = event.getPointerId(i)
                        classMap[pid] = if (pid == pointerId) classification
                                        else PointerClassification.UNKNOWN
                    }

                    // Burst state: update on EVERY classified UP (ghost or human) so
                    // the consecutive-gesture interval stays meaningful (L1 fix).
                    St.lt  = event.eventTime
                    St.lx  = event.getX(idx)
                    St.ly  = event.getY(idx)
                    St.lUp = event.eventTime

                    spamOverride.update(classMap, event.eventTime)

                    // Spot-blocking rework: observed ghost → create/extend a dynamic
                    // patch at the contact location. This service cannot consume
                    // events, so the PATCH is what blocks subsequent touches there.
                    // Known trade: the FIRST ghost in a new area leaks (one touch),
                    // then the area is patched.
                    val tMaj = event.getTouchMajor(idx).coerceAtLeast(1f)
                    val tMin = event.getTouchMinor(idx).coerceAtLeast(1f)
                    if (v.ghost && GhostZoneBlocker.canBlock()) {
                        GhostZoneBlocker.reportGhost(
                            ctx.px, ctx.py,
                            (tMaj / 2f).coerceAtLeast(8f)
                        )
                    }

                    // Ghost Identify Mode (spot rework): show WHERE it happened and
                    // HOW BIG the contact was, for both human and ghost verdicts.
                    if (p.ghostIdentify && canOvr()) {
                        showIdentify(v, ctx.px, ctx.py, tMaj, tMin)
                    }

                    L.d(Tags.DETECTION, "observe pid=$pointerId verdict=$classification")
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                pointerTracker.onCancel()
            }
        }
    }

    /**
     * Reload the cached safe-zone list from preferences.
     * Call on service connect and whenever the user edits zones.
     */
    fun reloadZones() {
        cachedZones = ZStore.fromJson(p.zns)
    }

    /**
     * Run the full Tier 1–4 classification pipeline for a single finished pointer gesture,
     * via the shared V5Classifier (same code the blocking overlay uses).
     *
     * @param ctx          Gesture context built by CtxBuilder.upForPointer()
     * @param event        The UP event (still valid)
     * @param pointerIndex Pointer index within the event
     * @return The full verdict (ghost flag, votes, reason)
     */
    private fun classifyVrd(ctx: Ctx, event: MotionEvent, pointerIndex: Int): Vrd {
        // If protection is not active (neither normal nor pen mode), pass everything through.
        if (!p.en && !p.pen) {
            return Vrd(false, 0, 0, -1f, "protection-off")
        }

        val spamActive = if (p.spamEnabled)
            spamOverride.isActiveAt(event.eventTime) else false

        val v = V5Classifier.fullDecide(
            ctx, event, pointerIndex, sen, cachedZones,
            p.pen, currentMode, spamActive
        )

        logResult(v, ctx, currentMode)
        return v
    }

    // --- Ghost Identify Mode (spot-blocking rework) ---------------------------

    /** Identify overlay owned by this service (shown when Svc's overlay is inactive). */
    private var identifyOvr: GhostIdentifyOverlay? = null

    /** Last verdict shown on the identify overlay (used by feedback buttons). */
    @Volatile private var lastVrd: Vrd? = null

    /** True if overlay windows may be added (SYSTEM_ALERT_WINDOW granted). */
    private fun canOvr(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
        Settings.canDrawOverlays(this) else true

    /**
     * Show the Ghost Identify overlay at the touch location with contact geometry.
     * Verdict feedback wiring mirrors Svc: "✗ Wrong" adjusts thresholds,
     * "✓ Correct" logs a training confirmation.
     */
    private fun showIdentify(v: Vrd, x: Float, y: Float, tMaj: Float, tMin: Float) {
        lastVrd = v
        val overlay = identifyOvr ?: GhostIdentifyOverlay(this).also { ovl ->
            ovl.onWrong = {
                val lv = lastVrd
                if (lv != null) {
                    if (lv.ghost) {
                        Stats.recordFalsePositive()
                        Rec.adjustForFalsePositive(p)
                    } else {
                        Stats.recordFalseNegative()
                        Rec.adjustForFalseNegative(p)
                    }
                }
                android.widget.Toast.makeText(
                    this, "Feedback recorded, thresholds adjusted",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            ovl.onCorrect = {
                val lv = lastVrd
                if (lv != null) Rec.recTraining(lv, Rec.lastC, emptyMap(), 0.5f)
                android.widget.Toast.makeText(
                    this, "Confirmed — logged for training",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
            identifyOvr = ovl
        }
        overlay.update(v.ghost, v.h, v.g, 0.5f, v.why, x, y, tMaj, tMin)
        overlay.show(x, y)
    }

    /**
     * Records the classification result to CSV, stats, and metrics with the actual
     * vote counts and reason string rather than stubs.
     */
    private fun logResult(
        vrd: Vrd,
        ctx: Ctx,
        mode: ProtectionMode
    ) {
        val isGhost = vrd.ghost
        if (isGhost) {
            p.blk = p.blk + 1
            Stats.recordBlock(vrd.why)
            pendingNotifUpdate++
            if (pendingNotifUpdate >= 5) {
                pendingNotifUpdate = 0
                updN()
            }
        } else {
            Stats.recordAllow(vrd.why)
        }
        Rec.rec(vrd, ctx)
        ModeMetrics.recordTouch(mode)
        L.d(Tags.DETECTION, "${if (isGhost) "BLOCK" else "ALLOW"} h=${vrd.h} g=${vrd.g} why=${vrd.why}")
    }

    // --- AccessibilityService required overrides -----------------------------

    /** We rely on onMotionEvent for touch handling; accessibility events are not needed. */
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // no-op: touch interception via onMotionEvent only
    }

    override fun onInterrupt() {
        L.w(Tags.SERVICE, "GTGAccessibilityService interrupted")
    }

    override fun onDestroy() {
        L.i(Tags.SERVICE, "GTGAccessibilityService destroying")
        super.onDestroy()
        sen.stop()
        detachFallbackOvr()
        identifyOvr?.hide(); identifyOvr = null
        Rec.close()
        screenReceiver?.let {
            try { unregisterReceiver(it) } catch (e: Exception) {
                L.w(Tags.SERVICE, "Failed to unregister screen receiver", e)
            }
        }
        // Clear dynamic patches unless Svc is still running (it owns them then).
        if (Svc.inst == null) GhostZoneBlocker.clearAll()
        inst = null
        L.i(Tags.SERVICE, "GTGAccessibilityService destroyed")
    }

    // --- overlay helpers (fallback) ------------------------------------------

    private fun detachFallbackOvr() {
        fallbackOvr?.let {
            try { wm?.removeView(it) } catch (e: Exception) {
                L.w(Tags.OVERLAY, "Failed to detach fallback overlay", e)
            }
        }
        fallbackOvr = null
        fallbackOvrLp = null
    }

    private fun mkOvrLp(): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            MATCH_PARENT, MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") TYPE_PHONE,
            FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

    // --- notification --------------------------------------------------------

    private fun mkCh() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(K.CH_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(K.CH_ID, "Ghost Touch Guardian",
                NotificationManager.IMPORTANCE_MIN).apply {
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_SECRET
            }
        )
    }

    private fun startFg() {
        mkCh()
        try {
            val n = buildN()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                startForeground(K.N_ID, n,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else
                startForeground(K.N_ID, n)
        } catch (e: Exception) {
            L.e(Tags.SERVICE, "Failed to start foreground notification", e)
        }
    }

    fun updN() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(K.N_ID, buildN())
    }

    private fun buildN(): Notification {
        val modeLabel = if (overlayMode) "Overlay" else "AccessibilityService"
        val txt = when {
            p.pen -> "🖊 S-Pen exclusive · ${p.blk} blocked [$modeLabel]"
            p.en  -> "✅ Active · ${p.blk} blocked [$modeLabel]"
            else  -> "⏸ Paused [$modeLabel]"
        }
        return NotificationCompat.Builder(this, K.CH_ID)
            .setContentTitle("Ghost Touch Guardian")
            .setContentText(txt)
            .setSmallIcon(R.drawable.ic_shield)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(this, 0,
                    Intent(this, UI::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build()
    }

    // --- utility -------------------------------------------------------------
}
