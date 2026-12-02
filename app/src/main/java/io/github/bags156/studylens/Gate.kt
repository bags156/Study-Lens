package io.github.bags156.studylens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.bags156.studylens.camera.SceneWatch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * What the camera thread needs to know (live or paused, busy, a Solve now tap waiting) and what it
 * reports back (whether the view is moving, steady, or still on the answered page).
 */
object Gate {
    /** Live mode: answer automatically when you hold steady on a new question. Paused while you read a History item. */
    @Volatile var live: Boolean = true
        set(v) { field = v; liveState = v }

    var liveState by mutableStateOf(true)
        private set

    /** An answer is being worked out; the camera doesn't hand over frames meanwhile. */
    @Volatile var busy: Boolean = false

    private val capture = AtomicBoolean(false)

    fun requestCapture() = capture.set(true)

    fun takeCapture(): Boolean = capture.getAndSet(false)

    /** Set from the camera thread (posted to the main thread when it changes). */
    var scene by mutableStateOf(SceneWatch.State.Moving)

    @Volatile var torch: Boolean = false
}
