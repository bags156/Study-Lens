package io.github.bags156.studylens.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneWatchTest {
    /** A page of "text": alternating light and dark cells, shifted by [phase]. */
    private fun page(phase: Int): FloatArray = FloatArray(32 * 24) { i -> if ((i / 3 + phase) % 2 == 0) 0.9f else 0.2f }

    private fun blank(): FloatArray = FloatArray(32 * 24) { 0.6f }

    @Test
    fun handsOverOnlyAfterHoldingSteady() {
        val w = SceneWatch()
        assertFalse(w.offer(page(0), 0))
        assertFalse(w.offer(page(0), 300))
        assertEquals(SceneWatch.State.Settling, w.state)
        assertTrue(w.offer(page(0), 700))
    }

    @Test
    fun samePageIsOnlyRecheckedNowAndThen() {
        val w = SceneWatch()
        w.offer(page(0), 0)
        assertTrue(w.offer(page(0), 700))
        w.markHanded(page(0), 700)
        assertFalse(w.offer(page(0), 900))
        assertFalse(w.offer(page(0), 3000))
        assertEquals(SceneWatch.State.SamePage, w.state)
        // A laptop's next question looks the same at thumbnail size: recheck it by text every 2.5 s.
        assertTrue(w.offer(page(0), 3300))
    }

    @Test
    fun aNewPageGoesOnceSteady() {
        val w = SceneWatch()
        w.offer(page(0), 0)
        w.offer(page(0), 700)
        w.markHanded(page(0), 700)
        assertFalse(w.offer(page(1), 1000))
        assertEquals(SceneWatch.State.Moving, w.state)
        assertFalse(w.offer(page(1), 1300))
        assertTrue(w.offer(page(1), 1700))
    }

    @Test
    fun blankViewsNeverGo() {
        val w = SceneWatch()
        w.offer(blank(), 0)
        assertFalse(w.offer(blank(), 5000))
        assertEquals(SceneWatch.State.Blank, w.state)
    }

    @Test
    fun resetSendsTheSamePageAgain() {
        val w = SceneWatch()
        w.offer(page(0), 0)
        w.offer(page(0), 700)
        w.markHanded(page(0), 700)
        w.reset()
        w.offer(page(0), 1000)
        assertTrue(w.offer(page(0), 1700))
    }
}
