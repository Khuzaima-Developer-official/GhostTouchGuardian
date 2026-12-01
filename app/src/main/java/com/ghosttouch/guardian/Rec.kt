package com.ghosttouch.guardian

import android.content.Context
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Logging imports
import com.ghosttouch.guardian.L
import com.ghosttouch.guardian.Tags

// Recorder: CSV test logger + adaptive thresholds + error correction
object Rec {

    // Last decision for "Wrong?" feedback
    @Volatile var lastV: Vrd? = null
    @Volatile var lastC: Ctx? = null

    // Adaptive thresholds (loaded from prefs, adjusted by feedback)
    @Volatile var aJG  = K.JG       // adaptive jitter ghost max
    @Volatile var aJH  = K.JH       // adaptive jitter human min
    @Volatile var aPVG = 0.00008f   // adaptive pressure variance ghost max
    @Volatile var aPVH = 0.0003f    // adaptive pressure variance human min
    @Volatile var aEG  = K.EG       // adaptive eccentricity ghost min

    private var w: FileWriter? = null
    private var cnt = 0

    // Load adaptive thresholds from prefs
    fun load(p: P) {
        aJG  = p.aJG
        aJH  = p.aJH
        aPVG = p.aPVG
        aPVH = p.aPVH
        aEG  = p.aEG
    }

    // Open CSV log file (app external dir, no permission needed)
    @Synchronized
    fun open(ctx: Context) {
        try {
            w?.let { try { it.flush(); it.close() } catch (e: Exception) {
                L.w(Tags.IO, "Failed to close existing FileWriter in open()", e)
            } }
            w = null
            val dir = ctx.getExternalFilesDir(null)
            dir?.mkdirs()
            val f = File(dir, "GTG_log.csv")
            val isNew = !f.exists()
            w = FileWriter(f, true)
            if (isNew) w?.write("time,vrd,h,g,jit,acc,dw,sz,prs,ecc,why\n")
        } catch(e: Exception) {
            L.w(Tags.IO, "Failed to open CSV log file", e)
        }
    }

    // Record a decision to CSV + store as last for error feedback
    @Synchronized
    fun rec(v: Vrd, c: Ctx?) {
        lastV = v
        lastC = c
        val jit = c?.let { sj(it.pts) } ?: -1f
        val dw = c?.dw ?: 0
        val sz = c?.sz ?: 0f
        val prs = c?.prs ?: 0f
        val ecc = c?.ecc ?: 0f
        val acc = c?.acc ?: 0f
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        try {
            w?.let { fw ->
                fw.write("$ts,${if(v.ghost) "BLK" else "ALW"},${v.h},${v.g},")
                fw.write("${"%.2f".format(jit)},${"%.3f".format(acc)},$dw,")
                fw.write("${"%.3f".format(sz)},${"%.3f".format(prs)},${"%.1f".format(ecc)},")
                fw.write("${v.why}\n")
                cnt++
                if (cnt >= 5) { fw.flush(); cnt = 0 }
            }
        } catch(e: Exception) {
            L.w(Tags.IO, "Failed to write CSV record", e)
        }
    }

    // User reports last decision was wrong — adjust thresholds + log error
    @Synchronized
    fun err(p: P): String {
        val v = lastV ?: return "No recent touch"
        try {
            w?.write("ERROR,${if(v.ghost) "FALSE_BLK" else "FALSE_ALW"},${v.h},${v.g},,${v.why}\n")
            w?.flush()
        } catch(e: Exception) {
            L.w(Tags.IO, "Failed to write error feedback to CSV", e)
        }

        return if (v.ghost) {
            Stats.recordFalsePositive()
            adjustForFalsePositive(p)
            "Marked as false block — thresholds relaxed"
        } else {
            Stats.recordFalseNegative()
            adjustForFalseNegative(p)
            "Marked as false allow — thresholds tightened"
        }
    }

    /**
     * False positive: blocked a human touch → relax ghost thresholds.
     * Requirements: 7.2
     */
    fun adjustForFalsePositive(p: P) {
        aJG  = (aJG  * 1.05f).coerceAtMost(K.JG * 1.30f)
        aJH  = (aJH  * 0.97f).coerceAtLeast(K.JH * 0.80f)
        aPVG = (aPVG * 1.08f).coerceAtMost(0.00012f)
        aEG  = (aEG  * 1.03f).coerceAtMost(3.0f)
        enforceSeparation()
        persist(p)
    }

    /**
     * False negative: allowed a ghost touch → tighten ghost thresholds.
     * Requirements: 7.3
     */
    fun adjustForFalseNegative(p: P) {
        aJG  = (aJG  * 0.95f).coerceAtLeast(K.JG * 0.70f)
        aJH  = (aJH  * 1.03f).coerceAtMost(K.JH * 1.20f)
        aPVG = (aPVG * 0.92f).coerceAtLeast(0.00005f)
        aEG  = (aEG  * 0.97f).coerceAtLeast(2.0f)
        enforceSeparation()
        persist(p)
    }

    /**
     * Enforce minimum 0.5 px gap between paired thresholds.
     * Requirements: 7.4
     */
    private fun enforceSeparation() {
        if (aJH - aJG < 0.5f) {
            val mid = (aJH + aJG) / 2f
            aJG = (mid - 0.25f).coerceAtLeast(0.5f)
            aJH = aJG + 0.5f
        }
    }

    /** Persist all five adaptive thresholds to SharedPreferences. */
    private fun persist(p: P) {
        p.aJG  = aJG
        p.aJH  = aJH
        p.aPVG = aPVG
        p.aPVH = aPVH
        p.aEG  = aEG
    }

    // Log a spam override event (activation / extension / deactivation) to CSV
    @Synchronized
    fun recSpam(reason: String, detail: String = "") {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        try {
            w?.let { fw ->
                fw.write("$ts,SPAM,$reason,$detail\n")
                cnt++
                if (cnt >= 5) { fw.flush(); cnt = 0 }
            }
        } catch(e: Exception) {
            L.w(Tags.IO, "Failed to write spam CSV record", e)
        }
    }

    /**
     * Full training-mode record: logs verdict, all Tier 3/4 factors, confidence.
     * Called when ProtectionMode.TRAINING is active.
     * Task 21.1.
     */
    @Synchronized
    fun recTraining(v: Vrd, c: Ctx?, factors: Map<String, Boolean>, confidence: Float) {
        lastV = v; lastC = c
        val jit = c?.let { sj(it.pts) } ?: -1f
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val verdict = if (v.ghost) "BLK" else "ALW"
        val factorStr = factors.entries.filter { it.value }.joinToString("|") { it.key }
        try {
            w?.let { fw ->
                fw.write("$ts,TRAIN,$verdict,${v.h},${v.g},")
                fw.write("${"%.2f".format(jit)},")
                fw.write("${"%.3f".format(c?.acc ?: 0f)},${c?.dw ?: 0},")
                fw.write("${"%.3f".format(c?.sz ?: 0f)},")
                fw.write("${"%.3f".format(c?.prs ?: 0f)},")
                fw.write("${"%.1f".format(c?.ecc ?: 0f)},")
                fw.write("${"%.2f".format(confidence)},")
                fw.write("$factorStr,")
                fw.write(",\n")  // ground_truth column empty until user feedback
                cnt++
                if (cnt >= 5) { fw.flush(); cnt = 0 }
            }
        } catch(e: Exception) {
            L.w(Tags.IO, "Failed to write training record", e)
        }
    }

    @Synchronized
    fun close() {
        try { w?.flush(); w?.close() } catch(e: Exception) {
            L.w(Tags.IO, "Failed to close CSV file", e)
        }
        w = null
    }
}