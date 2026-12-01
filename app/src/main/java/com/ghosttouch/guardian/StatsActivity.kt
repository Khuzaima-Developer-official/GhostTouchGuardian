package com.ghosttouch.guardian

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Calendar

class StatsActivity : AppCompatActivity() {

    private lateinit var prefs: P

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_stats)

        prefs = P(this)

        refreshStats()

        findViewById<Button>(R.id.btnRefresh).setOnClickListener {
            refreshStats()
        }

        // Reset all detection statistics (confirmed via dialog)
        findViewById<Button>(R.id.btnResetStats).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset Statistics?")
                .setMessage("Clear all detection statistics? This cannot be undone.")
                .setPositiveButton("Reset") { _, _ ->
                    Stats.reset()
                    ModeMetrics.reset()
                    refreshStats()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        // Task 29.4: Reset adaptive thresholds to baseline constants
        findViewById<Button>(R.id.btnResetThresholds).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset Thresholds?")
                .setMessage("Reset all adaptive thresholds to factory baseline? Learned adjustments will be lost.")
                .setPositiveButton("Reset") { _, _ ->
                    Rec.aJG  = K.JG
                    Rec.aJH  = K.JH
                    Rec.aPVG = 0.00008f
                    Rec.aPVH = 0.0003f
                    Rec.aEG  = K.EG
                    // Persist through prefs so the service picks them up on next load
                    prefs.aJG  = K.JG
                    prefs.aJH  = K.JH
                    prefs.aPVG = 0.00008f
                    prefs.aPVH = 0.0003f
                    prefs.aEG  = K.EG
                    Toast.makeText(this, "Thresholds reset to baseline", Toast.LENGTH_SHORT).show()
                    refreshStats()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        findViewById<Button>(R.id.btnClose).setOnClickListener {
            finish()
        }
    }

    private fun refreshStats() {
        // ── 29.1 Cumulative metrics ──────────────────────────────────────────
        val total = Stats.totalBlocks.get() + Stats.totalAllows.get()
        findViewById<TextView>(R.id.tvTotalBlocks).text =
            "Total Blocks: ${Stats.totalBlocks.get()}"
        findViewById<TextView>(R.id.tvTotalAllows).text =
            "Total Allows: ${Stats.totalAllows.get()}  (total: $total)"
        findViewById<TextView>(R.id.tvFalsePositives).text =
            "False Positives (blocked humans): ${Stats.falsePositives.get()}"
        findViewById<TextView>(R.id.tvFalseNegatives).text =
            "False Negatives (allowed ghosts): ${Stats.falseNegatives.get()}"
        val leakPct = Stats.getLeakRate() * 100f
        val fpPct   = Stats.getFpRate()   * 100f
        findViewById<TextView>(R.id.tvRates).text =
            "Leak: ${"%.2f".format(leakPct)}% | FP: ${"%.2f".format(fpPct)}%"
        findViewById<TextView>(R.id.tvAccuracy).text =
            "Overall Accuracy: ${"%.1f".format(Stats.getAccuracyRate() * 100)}%"

        // ── 29.2 Per-mode breakdown ──────────────────────────────────────────
        val modeLines = ProtectionMode.entries.joinToString("\n") { mode ->
            ModeMetrics.stats(mode)
        }
        findViewById<TextView>(R.id.tvModeStats).text =
            modeLines.ifEmpty { "No data recorded yet." }

        // ── 29.3 Hourly leak chart (last 24 h) ───────────────────────────────
        val leaks  = Stats.getHourlyLeaks()
        val maxVal = leaks.maxOrNull()?.takeIf { it > 0 } ?: 1
        val barWidth = 8   // max bar characters
        val sb = StringBuilder()
        for (h in 0..23) {
            val count  = leaks[h]
            val filled = (count.toFloat() / maxVal * barWidth).toInt().coerceAtLeast(0)
            val bar    = "█".repeat(filled) + "░".repeat(barWidth - filled)
            sb.append("%02d:00  %s  %d\n".format(h, bar, count))
        }
        // Highlight the current hour
        val currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val chartText   = sb.toString().trimEnd()
        findViewById<TextView>(R.id.tvHourlyChart).text =
            "$chartText\n(current hour: $currentHour:00)"

        // ── 29.4 Adaptive thresholds ─────────────────────────────────────────
        val threshText = buildString {
            appendLine("aJG:  ${"%.3f".format(Rec.aJG)}  (baseline: ${K.JG})")
            appendLine("aJH:  ${"%.3f".format(Rec.aJH)}  (baseline: ${K.JH})")
            appendLine("aPVG: ${"%.6f".format(Rec.aPVG)}  (baseline: 0.000080)")
            appendLine("aPVH: ${"%.6f".format(Rec.aPVH)}  (baseline: 0.000300)")
            append("aEG:  ${"%.3f".format(Rec.aEG)}  (baseline: ${K.EG})")
        }
        findViewById<TextView>(R.id.tvThresholds).text = threshText

        // ── Top block reasons (existing) ─────────────────────────────────────
        val reasons = Stats.getTopReasons(10)
        val adapter = ReasonAdapter(reasons)
        findViewById<RecyclerView>(R.id.reasonList).apply {
            layoutManager = LinearLayoutManager(this@StatsActivity)
            this.adapter = adapter
        }
    }
}

class ReasonAdapter(private val reasons: List<Pair<String, Int>>) :
    RecyclerView.Adapter<ReasonAdapter.ViewHolder>() {

    class ViewHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ViewHolder {
        val tv = TextView(parent.context).apply {
            textSize = 14f
            setTextColor(0xFFF1F5F9.toInt())
            setPadding(32, 24, 32, 24)
        }
        return ViewHolder(tv)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val (reason, count) = reasons[position]
        holder.textView.text = String.format("#%d. %s: %d times", position + 1, reason, count)
    }

    override fun getItemCount() = reasons.size
}
