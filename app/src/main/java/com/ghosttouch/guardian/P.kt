package com.ghosttouch.guardian

import android.content.Context
import android.content.SharedPreferences

/** Thin SharedPreferences wrapper. Handles migration from v3.x. */
class P(ctx: Context) {

    private val sp: SharedPreferences =
        ctx.applicationContext.getSharedPreferences("gtg_p", Context.MODE_PRIVATE)

    init { migrate(ctx) }

    var en: Boolean
        get() = sp.getBoolean(K.PK_EN, true)
        set(v) { sp.edit().putBoolean(K.PK_EN, v).apply() }

    var pen: Boolean
        get() = sp.getBoolean(K.PK_PEN, false)
        set(v) { sp.edit().putBoolean(K.PK_PEN, v).apply() }

    var blk: Long
        get() = sp.getLong(K.PK_BLK, 0L)
        set(v) { sp.edit().putLong(K.PK_BLK, v).apply() }

    var zns: String
        get() = sp.getString(K.PK_ZNS, "[]") ?: "[]"
        set(v) { sp.edit().putString(K.PK_ZNS, v).apply() }

    var stats: Boolean
        get() = sp.getBoolean(K.PK_STS, false)
        set(v) { sp.edit().putBoolean(K.PK_STS, v).apply() }

    // Adaptive thresholds (persisted, loaded by Rec)
    var aJG: Float
        get() = sp.getFloat(K.PK_AJG, K.JG)
        set(v) { sp.edit().putFloat(K.PK_AJG, v).apply() }

    var aJH: Float
        get() = sp.getFloat(K.PK_AJH, K.JH)
        set(v) { sp.edit().putFloat(K.PK_AJH, v).apply() }

    var aPVG: Float
        get() = sp.getFloat(K.PK_APVG, 0.00008f)
        set(v) { sp.edit().putFloat(K.PK_APVG, v).apply() }

    var aPVH: Float
        get() = sp.getFloat(K.PK_APVH, 0.0003f)
        set(v) { sp.edit().putFloat(K.PK_APVH, v).apply() }

    var aEG: Float
        get() = sp.getFloat(K.PK_AEG, K.EG)
        set(v) { sp.edit().putFloat(K.PK_AEG, v).apply() }

    var mode: ProtectionMode
        get() = ProtectionMode.fromString(sp.getString(K.PK_MODE, ProtectionMode.BALANCED.name) ?: ProtectionMode.BALANCED.name)
        set(v) { sp.edit().putString(K.PK_MODE, v.name).apply() }

    /** Ghost Identify Mode — shows verdict overlay at touch location for feedback. Task 24.1. */
    var ghostIdentify: Boolean
        get() = sp.getBoolean(K.PK_GHOST_ID, false)
        set(v) { sp.edit().putBoolean(K.PK_GHOST_ID, v).apply() }

    /** Spam Override enabled — burst/echo defence. Task 30.2. */
    var spamEnabled: Boolean
        get() = sp.getBoolean(K.PK_SPAM_ENABLED, true)
        set(v) { sp.edit().putBoolean(K.PK_SPAM_ENABLED, v).apply() }

    /** Phase 2 Validation enabled — secondary pressure/geometry check. Task 30.2. */
    var phase2Enabled: Boolean
        get() = sp.getBoolean(K.PK_PHASE2_ENABLED, true)
        set(v) { sp.edit().putBoolean(K.PK_PHASE2_ENABLED, v).apply() }

    /** First-run tutorial shown flag. Task 30.3. */
    var tutorialShown: Boolean
        get() = sp.getBoolean(K.PK_TUTORIAL, false)
        set(v) { sp.edit().putBoolean(K.PK_TUTORIAL, v).apply() }

    private fun migrate(ctx: Context) {
        if (sp.contains(K.PK_MIG)) return
        try {
            val old = ctx.getSharedPreferences("ghost_touch_guardian_prefs", Context.MODE_PRIVATE)
            val oldBlk = old.getLong("pref_blocked_ghosts", 0L)
            if (oldBlk > 0L) blk = oldBlk
            val oldPen = old.getBoolean("pref_spen_mode_active", false)
            if (oldPen) pen = true
        } catch (e: Exception) { L.w(Tags.PREFS, "Migration from v3 failed (OK if fresh install)", e) }
        sp.edit().putBoolean(K.PK_MIG, true).apply()
    }
}
