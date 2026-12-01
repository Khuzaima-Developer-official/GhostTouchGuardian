package com.ghosttouch.guardian

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.ghosttouch.guardian.databinding.ActivityMainBinding

class UI : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var p: P

    /** True while refresh() is programmatically checking a RadioButton, so the listener skips. */
    private var settingMode = false

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        p = P(this)
        setupModeSelector()
        ensureOverlay()
        startSvc(K.A_START)

        // Show first-run tutorial once — Task 30.3
        if (!p.tutorialShown) {
            p.tutorialShown = true
            showTutorial()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun setupModeSelector() {
        b.rgMode.setOnCheckedChangeListener { _: RadioGroup, checkedId: Int ->
            if (settingMode) return@setOnCheckedChangeListener
            val selectedMode = when (checkedId) {
                R.id.rbBalanced -> ProtectionMode.BALANCED
                R.id.rbStrict   -> ProtectionMode.STRICT
                R.id.rbLenient  -> ProtectionMode.LENIENT
                R.id.rbTraining -> ProtectionMode.TRAINING
                else            -> return@setOnCheckedChangeListener
            }
            // Persist via service prefs if live, else direct prefs
            val liveP = Svc.inst?.p ?: p
            liveP.mode = selectedMode
            // Also update local copy so it's consistent without a service round-trip
            p.mode = selectedMode
            startSvc(K.A_MODE)
            Toast.makeText(this,
                "Protection mode changed to ${selectedMode.displayName}",
                Toast.LENGTH_SHORT).show()
        }
    }

    private fun refresh() {
        val svc = Svc.inst
        val blk          = svc?.p?.blk          ?: p.blk
        val en           = svc?.p?.en           ?: p.en
        val pen          = svc?.p?.pen          ?: p.pen
        val stats        = svc?.p?.stats        ?: p.stats
        val ghostIdentify = svc?.p?.ghostIdentify ?: p.ghostIdentify
        val mode          = svc?.p?.mode          ?: p.mode

        b.tvStatus.text = when {
            pen -> "🖊 S-Pen exclusive — finger touch muted  (${blk} blocked)"
            en  -> "✅ Active — ${blk} ghosts blocked"
            else -> "⏸ Paused"
        }

        b.btnToggle.text  = if (en)            "Pause Guardian"           else "Resume Guardian"
        b.btnPen.text     = if (pen)           "S-Pen Mode: ON"           else "S-Pen Mode: OFF"
        b.btnStats.text   = if (stats)         "Stats Overlay: ON"        else "Stats Overlay: OFF"
        b.btnGhostIdentify.text = if (ghostIdentify) "Ghost Identify Mode: ON" else "Ghost Identify Mode: OFF"
        b.btnOverlay.text = if (Settings.canDrawOverlays(this))
            "✅ Overlay permission granted" else "⚠ Grant 'Appear on top'"
        b.btnBattery.text = if (battOk())
            "⚡ Battery unrestricted: ON" else "⚡ Allow 24/7 unrestricted"

        // Reflect persisted mode without triggering the change listener
        settingMode = true
        val modeRadioId = when (mode) {
            ProtectionMode.BALANCED -> R.id.rbBalanced
            ProtectionMode.STRICT   -> R.id.rbStrict
            ProtectionMode.LENIENT  -> R.id.rbLenient
            ProtectionMode.TRAINING -> R.id.rbTraining
        }
        b.rgMode.check(modeRadioId)
        settingMode = false

        b.btnToggle.setOnClickListener  { startSvc(K.A_TOGGLE);    refresh() }
        b.btnPen.setOnClickListener     { startSvc(K.A_PEN);       refresh() }
        b.btnStats.setOnClickListener   { startSvc(K.A_STATS);     refresh() }
        b.btnGhostIdentify.setOnClickListener { startSvc(K.A_GHOST_ID); refresh() }
        b.btnOverlay.setOnClickListener { ensureOverlay() }
        b.btnBattery.setOnClickListener { requestBatt() }

        b.btnSafeZones.setOnClickListener {
            startActivity(Intent(this, SafeZoneEditorActivity::class.java))
        }
        b.btnStatsDashboard.setOnClickListener {
            startActivity(Intent(this, StatsActivity::class.java))
        }
    }

    private fun startSvc(action: String) =
        ContextCompat.startForegroundService(this,
            Intent(this, Svc::class.java).apply { this.action = action })

    private fun ensureOverlay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !Settings.canDrawOverlays(this)) {
            Toast.makeText(this,
                "Grant 'Appear on top' for ghost blocking", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")))
        }
    }

    private fun battOk(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        return getSystemService(android.os.PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(packageName) == true
    }

    private fun requestBatt() {
        if (!battOk())
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:$packageName")))
        else Toast.makeText(this, "✅ Already unrestricted", Toast.LENGTH_SHORT).show()
    }

    /**
     * First-run tutorial dialog — shown once on fresh install. Task 30.3.
     *
     * Walks the user through 4 steps:
     *   1. Overlay permission
     *   2. Activating the guardian
     *   3. Ghost Identify Mode
     *   4. Stats Dashboard
     */
    private fun showTutorial() {
        val steps = listOf(
            "1 of 4 — Overlay Permission\n\nGrant 'Appear on top' permission when prompted — this enables the protection overlay that intercepts ghost touches before they reach your apps.",
            "2 of 4 — Enabling the Guardian\n\nTap 'Resume Guardian' to activate protection. The status bar will confirm it's running. You can pause at any time without losing your settings.",
            "3 of 4 — Ghost Identify Mode\n\nUse Ghost Identify Mode to see live verdicts displayed at each touch location. Tap 'Wrong?' to give feedback and help the adaptive engine improve.",
            "4 of 4 — Stats Dashboard\n\nOpen the Statistics Dashboard to monitor your block rate, false-positive rate, and accuracy over time. Training mode logs every touch for deeper analysis."
        )

        fun showStep(index: Int) {
            val isLast = index == steps.lastIndex
            AlertDialog.Builder(this)
                .setTitle("Welcome to Ghost Touch Guardian v5")
                .setMessage(steps[index])
                .setCancelable(false)
                .apply {
                    if (isLast) {
                        setPositiveButton("Get Started") { dialog, _ -> dialog.dismiss() }
                    } else {
                        setPositiveButton("Next") { dialog, _ ->
                            dialog.dismiss()
                            showStep(index + 1)
                        }
                        setNegativeButton("Skip") { dialog, _ -> dialog.dismiss() }
                    }
                }
                .show()
        }

        showStep(0)
    }
}
