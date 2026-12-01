package com.ghosttouch.guardian

import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * Advanced settings screen for tunable thresholds and experimental feature toggles.
 *
 * Tasks 30.1 (SeekBar tuning) and 30.2 (experimental toggles).
 *
 * SeekBar mappings (all 0–100 progress):
 *   aJG  → 1.0–4.0 px     (JG baseline 2.80 px ≈ progress 60/100)
 *   aJH  → 2.0–5.0 px     (JH baseline 3.50 px ≈ progress 50/100)
 *   aEG  → 1.5–3.5        (EG baseline 2.40    ≈ progress 45/100)
 *   aPVG → 0.00002–0.0002  (baseline 0.00008  ≈ progress 33/100, log-scale)
 */
class ThresholdTunerActivity : AppCompatActivity() {

    private lateinit var p: P

    // SeekBars
    private lateinit var sbAJG: SeekBar
    private lateinit var sbAJH: SeekBar
    private lateinit var sbAEG: SeekBar
    private lateinit var sbAPVG: SeekBar

    // Slider labels
    private lateinit var tvAJGLabel: TextView
    private lateinit var tvAJHLabel: TextView
    private lateinit var tvAEGLabel: TextView
    private lateinit var tvAPVGLabel: TextView

    // Experimental toggles
    private lateinit var cbSpamEnabled: CheckBox
    private lateinit var cbPhase2Enabled: CheckBox

    // ── SeekBar range helpers ──────────────────────────────────────────────────

    /** aJG: linear 1.0–4.0 px over 0–100 steps */
    private fun progressToAJG(p: Int) = 1.0f + p * (4.0f - 1.0f) / 100f
    private fun aJGToProgress(v: Float) = ((v - 1.0f) / (4.0f - 1.0f) * 100f).toInt().coerceIn(0, 100)

    /** aJH: linear 2.0–5.0 px over 0–100 steps */
    private fun progressToAJH(p: Int) = 2.0f + p * (5.0f - 2.0f) / 100f
    private fun aJHToProgress(v: Float) = ((v - 2.0f) / (5.0f - 2.0f) * 100f).toInt().coerceIn(0, 100)

    /** aEG: linear 1.5–3.5 over 0–100 steps */
    private fun progressToAEG(p: Int) = 1.5f + p * (3.5f - 1.5f) / 100f
    private fun aEGToProgress(v: Float) = ((v - 1.5f) / (3.5f - 1.5f) * 100f).toInt().coerceIn(0, 100)

    /**
     * aPVG: linear 0.00002–0.0002 over 0–100 steps.
     * (Range is small enough that linear is readable here.)
     */
    private fun progressToAPVG(p: Int) = 0.00002f + p * (0.0002f - 0.00002f) / 100f
    private fun aPVGToProgress(v: Float) = ((v - 0.00002f) / (0.0002f - 0.00002f) * 100f).toInt().coerceIn(0, 100)

    // ─────────────────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_threshold_tuner)

        p = P(this)

        sbAJG  = findViewById(R.id.sbAJG)
        sbAJH  = findViewById(R.id.sbAJH)
        sbAEG  = findViewById(R.id.sbAEG)
        sbAPVG = findViewById(R.id.sbAPVG)

        tvAJGLabel  = findViewById(R.id.tvAJGLabel)
        tvAJHLabel  = findViewById(R.id.tvAJHLabel)
        tvAEGLabel  = findViewById(R.id.tvAEGLabel)
        tvAPVGLabel = findViewById(R.id.tvAPVGLabel)

        cbSpamEnabled  = findViewById(R.id.cbSpamEnabled)
        cbPhase2Enabled = findViewById(R.id.cbPhase2Enabled)

        initSliders()
        initToggles()
        updateDisplay()

        // ── Reset to Defaults ────────────────────────────────────────────────
        findViewById<Button>(R.id.btnResetThresholds).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset Thresholds?")
                .setMessage("Reset all adaptive thresholds to factory defaults?")
                .setPositiveButton("Reset") { _, _ ->
                    // Update in-memory adaptive thresholds
                    Rec.aJG  = K.JG
                    Rec.aJH  = K.JH
                    Rec.aEG  = K.EG
                    Rec.aPVG = 0.00008f
                    // Persist
                    p.aJG  = K.JG
                    p.aJH  = K.JH
                    p.aEG  = K.EG
                    p.aPVG = 0.00008f
                    // Sync sliders
                    setSliderValues(K.JG, K.JH, K.EG, 0.00008f)
                    updateDisplay()
                    Toast.makeText(this, "Thresholds reset to defaults", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        findViewById<Button>(R.id.btnClose).setOnClickListener { finish() }
    }

    // ── Slider initialisation ─────────────────────────────────────────────────

    private fun initSliders() {
        // Load current adaptive values from Rec (already loaded from prefs by Svc, or fall back to prefs)
        val curAJG  = Rec.aJG
        val curAJH  = Rec.aJH
        val curAEG  = Rec.aEG
        val curAPVG = Rec.aPVG

        setSliderValues(curAJG, curAJH, curAEG, curAPVG)

        sbAJG.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val value = progressToAJG(progress)
                Rec.aJG = value
                p.aJG   = value
                tvAJGLabel.text = "aJG (Jitter Ghost Max): ${"%.2f".format(value)}px  [baseline: ${"%.2f".format(K.JG)}px]"
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {
                updateDisplay()
            }
        })

        sbAJH.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val value = progressToAJH(progress)
                Rec.aJH = value
                p.aJH   = value
                tvAJHLabel.text = "aJH (Jitter Human Min): ${"%.2f".format(value)}px  [baseline: ${"%.2f".format(K.JH)}px]"
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {
                updateDisplay()
            }
        })

        sbAEG.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val value = progressToAEG(progress)
                Rec.aEG = value
                p.aEG   = value
                tvAEGLabel.text = "aEG (Eccentricity Ghost Min): ${"%.2f".format(value)}  [baseline: ${"%.2f".format(K.EG)}]"
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {
                updateDisplay()
            }
        })

        sbAPVG.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val value = progressToAPVG(progress)
                Rec.aPVG = value
                p.aPVG   = value
                tvAPVGLabel.text = "aPVG (Pressure Var Ghost Max): ${"%.6f".format(value)}  [baseline: 0.000080]"
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {
                updateDisplay()
            }
        })
    }

    private fun setSliderValues(ajg: Float, ajh: Float, aeg: Float, apvg: Float) {
        sbAJG.progress  = aJGToProgress(ajg)
        sbAJH.progress  = aJHToProgress(ajh)
        sbAEG.progress  = aEGToProgress(aeg)
        sbAPVG.progress = aPVGToProgress(apvg)

        tvAJGLabel.text  = "aJG (Jitter Ghost Max): ${"%.2f".format(ajg)}px  [baseline: ${"%.2f".format(K.JG)}px]"
        tvAJHLabel.text  = "aJH (Jitter Human Min): ${"%.2f".format(ajh)}px  [baseline: ${"%.2f".format(K.JH)}px]"
        tvAEGLabel.text  = "aEG (Eccentricity Ghost Min): ${"%.2f".format(aeg)}  [baseline: ${"%.2f".format(K.EG)}]"
        tvAPVGLabel.text = "aPVG (Pressure Var Ghost Max): ${"%.6f".format(apvg)}  [baseline: 0.000080]"
    }

    // ── Toggle initialisation ─────────────────────────────────────────────────

    private fun initToggles() {
        // Load persisted state (defaults: both true)
        cbSpamEnabled.isChecked  = p.spamEnabled
        cbPhase2Enabled.isChecked = p.phase2Enabled

        cbSpamEnabled.setOnCheckedChangeListener { _, isChecked ->
            p.spamEnabled = isChecked
            Toast.makeText(
                this,
                if (isChecked) "Spam Override enabled" else "Spam Override disabled",
                Toast.LENGTH_SHORT
            ).show()
        }

        cbPhase2Enabled.setOnCheckedChangeListener { _, isChecked ->
            p.phase2Enabled = isChecked
            Toast.makeText(
                this,
                if (isChecked) "Phase 2 Validation enabled" else "Phase 2 Validation disabled",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // ── Reference display (read-only K.* values + adaptive summary) ───────────

    private fun updateDisplay() {
        // Jitter thresholds — read-only reference
        findViewById<TextView>(R.id.tvJG).text =
            "JG (Ghost Max): ${"%.2f".format(K.JG)}px (default: ${"%.2f".format(K.JG)}px)"
        findViewById<TextView>(R.id.tvJH).text =
            "JH (Human Min): ${"%.2f".format(K.JH)}px (default: ${"%.2f".format(K.JH)}px)"
        findViewById<TextView>(R.id.tvAdaptiveJG).text =
            "Adaptive JG: ${"%.2f".format(Rec.aJG)}px"
        findViewById<TextView>(R.id.tvAdaptiveJH).text =
            "Adaptive JH: ${"%.2f".format(Rec.aJH)}px"

        // Echo window
        findViewById<TextView>(R.id.tvE0).text = "E0 (Echo Start): ${K.E0}ms"
        findViewById<TextView>(R.id.tvE1).text = "E1 (Echo End): ${K.E1}ms"

        // Accelerometer
        findViewById<TextView>(R.id.tvAT).text = "AT (Accel Threshold): ${"%.3f".format(K.AT)} m/s²"

        // Geometry
        findViewById<TextView>(R.id.tvEG).text = "EG (Eccentricity Ghost): ${"%.2f".format(K.EG)}"
        findViewById<TextView>(R.id.tvSH).text = "SH (Size Human): ${"%.3f".format(K.SH)}"
        findViewById<TextView>(R.id.tvPH).text = "PH (Pressure Human): ${"%.3f".format(K.PH)}"

        // Burst
        findViewById<TextView>(R.id.tvBI).text = "BI (Burst Interval): ${K.BI}ms"
        findViewById<TextView>(R.id.tvBD).text = "BD (Burst Distance): ${"%.1f".format(K.BD)}px"
    }
}
