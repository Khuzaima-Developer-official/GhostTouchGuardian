package com.ghosttouch.guardian

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.ConcurrentHashMap

/**
 * Detection statistics tracker.
 * Records blocks by reason, false detection rates, and aggregates.
 * Task 29.3: also tracks hourly leak counts for the last 24 hours.
 *
 * All counters are thread-safe atomics; reasonCounts uses ConcurrentHashMap.
 * hourlyLeaks (IntArray) is guarded by @Synchronized on record/read methods.
 */
object Stats {

    private val reasonCounts = ConcurrentHashMap<String, Int>()

    val totalBlocks    = AtomicLong(0)
    val totalAllows    = AtomicLong(0)
    val falsePositives = AtomicInteger(0)
    val falseNegatives = AtomicInteger(0)

    // Task 29.3: 24-slot ring buffer for per-hour leak counts (index = hour of day, 0–23)
    private val hourlyLeaks = IntArray(24) { 0 }

    private val saveCounter = AtomicInteger(0)
    private const val SAVE_BATCH_SIZE = 20

    private var prefs: SharedPreferences? = null

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("gtg_stats", Context.MODE_PRIVATE)
        load()
    }

    fun recordBlock(reason: String) {
        totalBlocks.incrementAndGet()
        reasonCounts[reason] = (reasonCounts[reason] ?: 0) + 1
        saveBatched()
    }

    fun recordAllow(reason: String) {
        totalAllows.incrementAndGet()
        saveBatched()
    }

    fun recordFalsePositive() {
        falsePositives.incrementAndGet()
        save()
    }

    fun recordFalseNegative() {
        falseNegatives.incrementAndGet()
        save()
    }

    /**
     * Task 29.3: Record a leaked ghost touch for the given hour of day (0–23).
     * Hour is clamped to valid range before storing.
     */
    @Synchronized
    fun recordHourlyLeak(hour: Int) {
        hourlyLeaks[hour.coerceIn(0, 23)]++
        save()
    }

    /**
     * Task 29.3: Returns a copy of the 24-slot hourly leak array (index = hour 0–23).
     */
    @Synchronized
    fun getHourlyLeaks(): IntArray = hourlyLeaks.copyOf()

    fun getTopReasons(limit: Int = 10): List<Pair<String, Int>> =
        reasonCounts.entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value }

    fun getFalseDetectionRate(): Float {
        val total = falsePositives.get() + falseNegatives.get()
        val totalDecisions = totalBlocks.get() + totalAllows.get()
        return if (totalDecisions > 0) total / totalDecisions.toFloat() else 0f
    }

    fun getAccuracyRate(): Float = 1.0f - getFalseDetectionRate()

    /** Task 29.1: Leak rate = falseNegatives / totalAllows (ghosts allowed through). */
    fun getLeakRate(): Float {
        val t = totalAllows.get()
        return if (t > 0) falseNegatives.get().toFloat() / t.toFloat() else 0f
    }

    /** Task 29.1: FP rate = falsePositives / totalBlocks (humans incorrectly blocked). */
    fun getFpRate(): Float {
        val t = totalBlocks.get()
        return if (t > 0) falsePositives.get().toFloat() / t.toFloat() else 0f
    }

    fun reset() {
        totalBlocks.set(0)
        totalAllows.set(0)
        falsePositives.set(0)
        falseNegatives.set(0)
        reasonCounts.clear()
        synchronized(this) { hourlyLeaks.fill(0) }
        save()
    }

    private fun saveBatched() {
        if (saveCounter.incrementAndGet() >= SAVE_BATCH_SIZE) {
            saveCounter.set(0)
            save()
        }
    }

    private fun save() {
        prefs?.edit()?.apply {
            putLong("totalBlocks", totalBlocks.get())
            putLong("totalAllows", totalAllows.get())
            putInt("falsePositives", falsePositives.get())
            putInt("falseNegatives", falseNegatives.get())

            // Save reason counts as JSON
            val json = JSONObject()
            reasonCounts.forEach { (reason, count) -> json.put(reason, count) }
            putString("reasonCounts", json.toString())

            // Task 29.3: persist hourly leak ring buffer
            val arr = JSONArray()
            synchronized(this@Stats) { hourlyLeaks.forEach { arr.put(it) } }
            putString("hourlyLeaks", arr.toString())

            apply()
        }
    }

    private fun load() {
        prefs?.let { p ->
            totalBlocks.set(p.getLong("totalBlocks", 0L))
            totalAllows.set(p.getLong("totalAllows", 0L))
            falsePositives.set(p.getInt("falsePositives", 0))
            falseNegatives.set(p.getInt("falseNegatives", 0))

            // Load reason counts from JSON
            val json = p.getString("reasonCounts", "{}")
            try {
                val obj = JSONObject(json ?: "{}")
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    reasonCounts[key] = obj.getInt(key)
                }
            } catch (e: Exception) {
                L.w(Tags.IO, "Failed to load reason counts", e)
            }

            // Task 29.3: load hourly leaks
            val arrStr = p.getString("hourlyLeaks", null)
            if (arrStr != null) {
                try {
                    val arr = JSONArray(arrStr)
                    synchronized(this@Stats) {
                        for (i in 0 until minOf(arr.length(), 24)) {
                            hourlyLeaks[i] = arr.getInt(i)
                        }
                    }
                } catch (e: Exception) {
                    L.w(Tags.IO, "Failed to load hourly leaks", e)
                }
            }
        }
    }
}

