package io.github.bags156.studylens.camera

import kotlin.math.abs

/**
 * Decides when the camera is resting on a new page, so the app can answer without a tap.
 *
 * Each frame is reduced to a small grayscale signature (values 0..1). The view counts as steady once
 * consecutive signatures barely change for [steadyMs]; it counts as new when the steady view differs
 * enough from the last one that was answered. Blank views (a desk, a wall) have too little contrast to
 * be a page of text and never trigger.
 */
class SceneWatch(
    private val steadyMs: Long = 700,
    private val motionLimit: Float = 0.025f,
    private val changeLimit: Float = 0.07f,
    private val minContrast: Float = 0.035f,
) {
    enum class State { Moving, Settling, Blank, SamePage, Ready }

    private var last: FloatArray? = null
    private var steadySince = 0L
    private var answered: FloatArray? = null

    var state: State = State.Moving
        private set

    /** Feed one frame. Returns true exactly when this frame should be answered. */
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
        val done = answered
        if (done != null && done.size == sig.size && diff(done, sig) < changeLimit) {
            state = State.SamePage
            return false
        }
        state = State.Ready
        return true
    }

    /** Call when an answer for [sig] starts, so the same page isn't answered again. */
    fun markAnswered(sig: FloatArray) {
        answered = sig.copyOf()
        state = State.SamePage
    }

    /** Forget the last page, so the current one is answered again (Solve now, or a setting changed). */
    fun reset() {
        answered = null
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
