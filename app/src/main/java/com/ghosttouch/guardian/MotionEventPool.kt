package com.ghosttouch.guardian

import android.view.MotionEvent
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * Object pool for MotionEvent.PointerProperties and PointerCoords to avoid
 * per-event allocations in the hot path of event reconstruction.
 *
 * Task 3.3 — object pooling
 */
object MotionEventPool {

    private const val MAX_POINTERS = 10
    private const val POOL_SIZE    = 16

    // Pools: each slot holds an array of MAX_POINTERS pre-allocated objects
    private val propsPool  = ArrayBlockingQueue<Array<MotionEvent.PointerProperties>>(POOL_SIZE)
    private val coordsPool = ArrayBlockingQueue<Array<MotionEvent.PointerCoords>>(POOL_SIZE)

    // Statistics
    val propsHits   = AtomicInteger(0)
    val propsMisses = AtomicInteger(0)
    val coordsHits  = AtomicInteger(0)
    val coordsMisses= AtomicInteger(0)

    init {
        // Pre-populate half the pool slots at startup
        repeat(POOL_SIZE / 2) {
            propsPool.offer(Array(MAX_POINTERS) { MotionEvent.PointerProperties() })
            coordsPool.offer(Array(MAX_POINTERS) { MotionEvent.PointerCoords() })
        }
    }

    /**
     * Obtain an array of [PointerProperties] of size [count].
     * Returns a pooled array if available, else allocates fresh.
     * Caller must call [recycleProps] when done.
     */
    fun obtainProps(count: Int): Array<MotionEvent.PointerProperties> {
        require(count <= MAX_POINTERS) { "count $count > MAX_POINTERS $MAX_POINTERS" }
        val pooled = propsPool.poll()
        return if (pooled != null) {
            propsHits.incrementAndGet()
            // Reset only the slots we'll use
            for (i in 0 until count) pooled[i].clear()
            pooled
        } else {
            propsMisses.incrementAndGet()
            Array(MAX_POINTERS) { MotionEvent.PointerProperties() }
        }
    }

    /**
     * Return a [PointerProperties] array to the pool.
     */
    fun recycleProps(arr: Array<MotionEvent.PointerProperties>) {
        propsPool.offer(arr) // silently drops if pool is full
    }

    /**
     * Obtain an array of [PointerCoords] of size [count].
     */
    fun obtainCoords(count: Int): Array<MotionEvent.PointerCoords> {
        require(count <= MAX_POINTERS) { "count $count > MAX_POINTERS $MAX_POINTERS" }
        val pooled = coordsPool.poll()
        return if (pooled != null) {
            coordsHits.incrementAndGet()
            for (i in 0 until count) pooled[i].clear()
            pooled
        } else {
            coordsMisses.incrementAndGet()
            Array(MAX_POINTERS) { MotionEvent.PointerCoords() }
        }
    }

    /**
     * Return a [PointerCoords] array to the pool.
     */
    fun recycleCoords(arr: Array<MotionEvent.PointerCoords>) {
        coordsPool.offer(arr)
    }

    /** Returns pool stats as a loggable string. */
    fun stats(): String =
        "props: hits=${propsHits.get()} miss=${propsMisses.get()} " +
        "coords: hits=${coordsHits.get()} miss=${coordsMisses.get()} " +
        "poolSize: props=${propsPool.size} coords=${coordsPool.size}"
}
