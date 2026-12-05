package io.github.bags156.studylens.camera

import kotlin.math.abs

/**
 * Decides when to hand a camera frame to the solver, so the app can answer without a tap.
 *
 * Each frame is reduced to a small grayscale signature (values 0..1). The view counts as steady once
 * consecutive signatures barely change for [steadyMs]. A steady view that looks different from the last one
 * handed over goes straight away. One that looks the same is still handed over every [recheckMs]: on a
 * laptop quiz the next question has the same layout and is nearly identical at thumbnail size, so only
 * reading the text (which the solver does, cheaply, before running Gemma) can tell it's new.
 * Blank views (a desk, a wall) have too little contrast to be a page of text and never go.
 */
class SceneWatch(
    private val steadyMs: Long = 600,
    private val motionLimit: Float = 0.035f,
    private val changeLimit: Float = 0.06f,
    private val minContrast: Float = 0.03f,
    private val recheckMs: Long = 2500,
) {
    enum class State { Moving, Settling, Blank, SamePage, Ready }

    private var last: FloatArray? = null
    private var steadySince = 0L
    private var handed: FloatArray? = null
    private var handedAt = 0L

    var state: State = State.Moving
        private set

    /** Feed one frame. Returns true when this frame should go to the solver. */
    fun offer(sig: FloatArray, nowMs: Long): Boolean {
        val prev = last
        last = sig
        if (prev == null || prev.size != sig.size || diff(prev, sig) > motionLimit) {
            steadySince = nowMs
            state = State.Moving
            return false
        }
        if (nowMs - steadySince < steadyMs) {
            state = State.Settling
            return false
        }
        if (contrast(sig) < minContrast) {
            state = State.Blank
            return false
        }
        val done = handed
        if (done != null && done.size == sig.size && diff(done, sig) < changeLimit) {
            if (nowMs - handedAt < recheckMs) {
                state = State.SamePage
                return false
            }
        }
        state = State.Ready
        return true
    }

    /** Call when [sig] goes to the solver. */
    fun markHanded(sig: FloatArray, nowMs: Long) {
        handed = sig.copyOf()
        handedAt = nowMs
        state = State.SamePage
    }

    /** Forget the last page, so the current one goes again right away. */
    fun reset() {
        handed = null
        steadySince = 0L
        last = null
        state = State.Moving
    }

    companion object {
        fun diff(a: FloatArray, b: FloatArray): Float {
            var s = 0f
            for (i in a.indices) s += abs(a[i] - b[i])
            return s / a.size
        }

        /** Mean absolute deviation from the mean: text on paper is well above a plain surface. */
        fun contrast(a: FloatArray): Float {
            val mean = a.average().toFloat()
            var s = 0f
            for (v in a) s += abs(v - mean)
            return s / a.size
        }
    }
}
