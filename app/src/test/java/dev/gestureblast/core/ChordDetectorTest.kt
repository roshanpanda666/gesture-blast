package dev.gestureblast.core

import dev.gestureblast.core.ChordDetector.Signal
import dev.gestureblast.core.VolumeKey.DOWN
import dev.gestureblast.core.VolumeKey.UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordDetectorTest {
    private val d = ChordDetector(joinMs = 150, maxHoldMs = 450, gapMs = 500)

    private fun press(k: VolumeKey, t: Long) = d.onKey(k, true, t)
    private fun release(k: VolumeKey, t: Long, cancelled: Boolean = false) = d.onKey(k, false, t, cancelled)

    /** Both keys from [t], the second [offset] later, both up at [t] + [hold]. */
    private fun chord(t: Long, offset: Long = 20, hold: Long = 100, a: VolumeKey = UP, b: VolumeKey = DOWN): Signal {
        press(a, t)
        press(b, t + offset)
        release(a, t + hold)
        return release(b, t + hold)
    }

    @Test fun `two quick chords are a double chord`() {
        assertEquals(Signal.CHORD, chord(0))
        assertEquals(Signal.DOUBLE_CHORD, chord(300))
    }

    @Test fun `the order of the keys does not matter`() {
        assertEquals(Signal.CHORD, chord(0, a = DOWN, b = UP))
        assertEquals(Signal.DOUBLE_CHORD, chord(300, a = UP, b = DOWN))
    }

    @Test fun `nothing is reported before both keys are up`() {
        chord(0)
        assertEquals(Signal.NONE, press(UP, 300))
        assertEquals(Signal.NONE, press(DOWN, 310))
        assertEquals(Signal.NONE, release(DOWN, 380))
        assertEquals(Signal.DOUBLE_CHORD, release(UP, 400))
    }

    @Test fun `both keys in the same millisecond`() {
        assertEquals(Signal.CHORD, chord(0, offset = 0, hold = 0))
        assertEquals(Signal.DOUBLE_CHORD, chord(0, offset = 0, hold = 0))
    }

    @Test fun `the second key may come exactly at the limit`() {
        assertEquals(Signal.CHORD, chord(0, offset = 150, hold = 200))
    }

    @Test fun `the second key one millisecond late is not a chord`() {
        press(UP, 0)
        assertEquals(Signal.NOT_TOGETHER, press(DOWN, 151))
        assertEquals(Signal.NONE, release(UP, 200))
        assertEquals(Signal.NONE, release(DOWN, 200))
    }

    @Test fun `a chord may be held exactly to the limit`() {
        assertEquals(Signal.CHORD, chord(0, hold = 450))
        assertEquals(Signal.DOUBLE_CHORD, chord(600, hold = 450))
    }

    @Test fun `a chord held one millisecond too long does not count`() {
        assertEquals(Signal.HELD_TOO_LONG, chord(0, hold = 451))
        assertEquals(Signal.CHORD, chord(600))
    }

    @Test fun `hold time runs to the last key up`() {
        press(UP, 0)
        press(DOWN, 10)
        release(UP, 100)
        assertEquals(Signal.HELD_TOO_LONG, release(DOWN, 451))
    }

    @Test fun `holding both keys for the accessibility shortcut never opens the widget`() {
        assertEquals(Signal.HELD_TOO_LONG, chord(0, hold = 3000))
        assertEquals(Signal.HELD_TOO_LONG, chord(3100, hold = 1000))
    }

    @Test fun `a chord and then a hold is not a double chord`() {
        assertEquals(Signal.CHORD, chord(0))
        assertEquals(Signal.HELD_TOO_LONG, chord(300, hold = 3000))
        assertEquals("the hold also ended the first chord", Signal.CHORD, chord(3400))
    }

    @Test fun `the second chord may start exactly at the limit`() {
        chord(0, hold = 100)
        assertEquals(Signal.DOUBLE_CHORD, chord(600))
    }

    @Test fun `a second chord one millisecond late is a new first one`() {
        chord(0, hold = 100)
        assertEquals(Signal.CHORD, chord(601))
        assertEquals(Signal.DOUBLE_CHORD, chord(900))
    }

    @Test fun `the gap is measured to the first key, not the second`() {
        chord(0, hold = 100)
        assertEquals(Signal.DOUBLE_CHORD, chord(600, offset = 150, hold = 200))
    }

    @Test fun `three chords are one double chord and a new start`() {
        assertEquals(Signal.CHORD, chord(0))
        assertEquals(Signal.DOUBLE_CHORD, chord(200))
        assertEquals(Signal.CHORD, chord(400))
        assertEquals(Signal.DOUBLE_CHORD, chord(600))
    }

    @Test fun `ordinary presses are never chords`() {
        for (i in 0 until 20) {
            val k = if (i % 3 == 0) UP else DOWN
            assertEquals(Signal.NONE, press(k, i * 100L))
            assertEquals(Signal.NONE, release(k, i * 100L + 60))
        }
    }

    @Test fun `quick taps without overlap are not a chord`() {
        press(UP, 0)
        release(UP, 20)
        assertEquals(Signal.NONE, press(DOWN, 21))
        assertEquals(Signal.NONE, release(DOWN, 60))
    }

    @Test fun `a single press between two chords breaks them up`() {
        chord(0)
        press(UP, 150)
        release(UP, 200)
        assertEquals(Signal.CHORD, chord(300))
    }

    @Test fun `tapping one key while holding the other is not a chord`() {
        press(UP, 0)
        assertEquals(Signal.NOT_TOGETHER, press(DOWN, 1000))
        assertEquals(Signal.NONE, release(DOWN, 1050))
        assertEquals(Signal.NONE, press(DOWN, 1100))
        assertEquals(Signal.NONE, release(DOWN, 1150))
        assertEquals(Signal.NONE, release(UP, 1200))
    }

    @Test fun `pressing a key again before the chord ended spoils it`() {
        press(UP, 0)
        press(DOWN, 10)
        release(UP, 50)
        press(UP, 60)
        assertEquals(Signal.NONE, release(DOWN, 100))
        assertEquals(Signal.NONE, release(UP, 110))
        assertEquals(Signal.CHORD, chord(300))
    }

    @Test fun `a cancelled release does not count`() {
        press(UP, 0)
        press(DOWN, 10)
        release(UP, 50, cancelled = true)
        assertEquals(Signal.NONE, release(DOWN, 60))
        assertEquals(Signal.CHORD, chord(200))
    }

    @Test fun `a cancelled second chord does not open`() {
        chord(0)
        press(UP, 200)
        press(DOWN, 210)
        release(UP, 250)
        assertEquals(Signal.NONE, release(DOWN, 260, cancelled = true))
    }

    @Test fun `a repeated release of the same key does not finish a chord`() {
        press(UP, 0)
        press(DOWN, 10)
        release(UP, 50)
        assertEquals(Signal.NONE, release(UP, 55))
        assertEquals(Signal.CHORD, release(DOWN, 60))
    }

    @Test fun `a lost release does not block the next chords`() {
        press(UP, 0) // The screen went off; the release never came.
        assertEquals(Signal.CHORD, chord(60_000, a = DOWN, b = UP))
        assertEquals(Signal.DOUBLE_CHORD, chord(60_300))
    }

    @Test fun `a lost release of a chord does not block the next chords`() {
        press(UP, 0)
        press(DOWN, 10)
        assertEquals(Signal.CHORD, chord(60_000))
        assertEquals(Signal.DOUBLE_CHORD, chord(60_300))
    }

    @Test fun `a release without a press is ignored`() {
        assertEquals(Signal.NONE, release(UP, 0))
        assertEquals(Signal.CHORD, chord(10))
    }

    @Test fun `only the first press of a sequence begins it`() {
        press(UP, 0)
        assertTrue(d.beginsSequence)
        press(DOWN, 10)
        assertFalse(d.beginsSequence)
        release(UP, 50)
        release(DOWN, 50)
        press(UP, 200)
        assertFalse("second chord", d.beginsSequence)
    }

    @Test fun `a press after the gap begins a new sequence`() {
        chord(0, hold = 100)
        press(UP, 601)
        assertTrue(d.beginsSequence)
    }

    @Test fun `a press after a lost release begins a new sequence`() {
        press(UP, 0)
        press(DOWN, 60_000)
        assertTrue(d.beginsSequence)
    }

    @Test fun `reset forgets the first chord`() {
        chord(0)
        d.reset()
        assertEquals(Signal.CHORD, chord(200))
    }
}
