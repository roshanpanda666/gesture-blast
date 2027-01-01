package dev.gestureblast.core

import dev.gestureblast.core.BlastEngine.Effect
import dev.gestureblast.core.BlastEngine.Ending
import dev.gestureblast.core.VolumeKey.DOWN
import dev.gestureblast.core.VolumeKey.UP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BlastEngineTest {
    private val flash = preset("UU")
    private val sound = preset("UDD", Action.CycleSound)
    private var presets = listOf(flash, sound)
    private val e = BlastEngine { presets }
    private val seen = mutableListOf<Effect>()

    private fun key(k: VolumeKey, pressed: Boolean, t: Long): Boolean {
        val r = e.onKey(k, pressed, t)
        seen += r.effects
        return r.consumed
    }

    private fun chord(t: Long, hold: Long = 80): List<Boolean> = listOf(
        key(UP, true, t), key(DOWN, true, t + 15), key(UP, false, t + hold), key(DOWN, false, t + hold + 5))

    /** Opens the widget. It is open from 285 on. */
    private fun open() {
        chord(0)
        chord(200)
        assertTrue(e.visible)
        seen.clear()
    }

    private fun tap(k: VolumeKey, t: Long) = listOf(key(k, true, t), key(k, false, t + 40))

    private val endings get() = seen.filterIsInstance<Effect.End>()

    @Test fun `ordinary presses pass while closed`() {
        for (i in 0 until 10) {
            assertEquals(listOf(false, false), tap(if (i % 2 == 0) UP else DOWN, i * 100L))
        }
        assertFalse(e.visible)
        assertNull(e.deadlineMs)
    }

    @Test fun `even the chords that open the widget pass`() {
        assertFalse(chord(0).any { it })
        assertFalse(chord(200).any { it })
        assertTrue(e.visible)
    }

    @Test fun `opening reports the longest enabled pattern`() {
        presets = listOf(flash, sound, preset("DDDDD", enabled = false))
        chord(0); chord(200)
        assertEquals(Effect.Open(3, 3000), seen.last())
    }

    @Test fun `opening without presets`() {
        presets = emptyList()
        chord(0); chord(200)
        assertEquals(Effect.Open(0, 3000), seen.last())
        key(UP, true, 400)
        assertEquals(listOf(Effect.End(Ending.NO_MATCH)), endings)
    }

    @Test fun `holding both keys passes and never opens`() {
        assertFalse(chord(0, hold = 3000).any { it })
        assertFalse(chord(3200, hold = 1000).any { it })
        assertFalse(e.visible)
    }

    @Test fun `presses are consumed while open and a match ends it`() {
        open()
        assertEquals(listOf(true, true), tap(UP, 500))
        assertEquals(listOf(true, true), tap(UP, 700))
        assertEquals(listOf(
            Effect.Step(Pattern.parse("U")!!),
            Effect.Step(Pattern.parse("UU")!!),
            Effect.End(Ending.MATCHED, flash),
        ), seen)
    }

    @Test fun `a wrong pattern ends without an action`() {
        open()
        tap(DOWN, 500)
        assertEquals(listOf(Effect.End(Ending.NO_MATCH)), endings)
    }

    @Test fun `a match stays visible, then hides`() {
        open()
        tap(UP, 500); tap(UP, 700)
        assertEquals(1050L, e.deadlineMs)
        assertEquals(emptyList<Effect>(), e.tick(1049))
        assertEquals(listOf(Effect.Hide), e.tick(1050))
        assertFalse(e.visible)
        assertNull(e.deadlineMs)
    }

    @Test fun `extra presses while the result shows neither change the volume nor run anything`() {
        open()
        tap(UP, 500); tap(UP, 600)
        seen.clear()
        assertEquals(listOf(true, true), tap(UP, 700))
        assertEquals(emptyList<Effect>(), endings)
    }

    @Test fun `the timeout closes it and the next press is an ordinary one`() {
        open()
        assertEquals(3285L, e.deadlineMs)
        assertEquals(listOf(Effect.End(Ending.TIMED_OUT), Effect.Hide), e.tick(3285))
        assertEquals(listOf(false, false), tap(UP, 3300))
    }

    @Test fun `a press that overtakes the timer still finds it timed out`() {
        open()
        assertFalse(key(UP, true, 3285))
        assertEquals(listOf(Effect.End(Ending.TIMED_OUT), Effect.Hide, Effect.RememberVolume), seen)
    }

    @Test fun `a press just before the timeout counts`() {
        open()
        assertTrue(key(UP, true, 3284))
        assertTrue(e.visible)
    }

    @Test fun `a release after closing goes the way of its press`() {
        open()
        assertTrue(key(UP, true, 400))
        e.dismiss(450)
        assertFalse(e.visible)
        assertTrue("its press was consumed", key(UP, false, 500))
        assertEquals(listOf(false, false), tap(UP, 600))
    }

    @Test fun `tapping outside closes at once`() {
        open()
        assertEquals(listOf(Effect.End(Ending.DISMISSED), Effect.Hide), e.dismiss(400))
        assertEquals(emptyList<Effect>(), e.dismiss(401))
    }

    @Test fun `tapping outside while the result shows hides it`() {
        open()
        tap(DOWN, 400)
        assertEquals(listOf(Effect.Hide), e.dismiss(450))
        assertEquals(listOf(false, false), tap(UP, 500))
    }

    @Test fun `holding both keys while open makes way for the shortcut`() {
        open()
        key(UP, true, 400)
        key(DOWN, true, 450)
        assertEquals(1050L, e.deadlineMs)
        assertEquals(listOf(Effect.End(Ending.HELD_BOTH), Effect.Hide), e.tick(1050))
        assertTrue(key(UP, false, 3000))
        assertTrue(key(DOWN, false, 3000))
    }

    @Test fun `it can be opened again right after a wrong pattern`() {
        open()
        tap(DOWN, 500)
        chord(600); chord(800)
        assertEquals(Effect.Open(3, 3000), seen.last())
        assertEquals("the old result no longer hides it", 3885L, e.deadlineMs)
    }

    @Test fun `volume is remembered once, before the first chord`() {
        chord(0); chord(200)
        assertEquals(1, seen.count { it == Effect.RememberVolume })
        assertEquals(Effect.RememberVolume, seen.first())
    }

    @Test fun `volume is remembered anew after an ordinary press`() {
        tap(UP, 0)
        seen.clear()
        chord(150); chord(350)
        assertEquals(Effect.RememberVolume, seen.first())
        assertEquals(1, seen.count { it == Effect.RememberVolume })
    }

    @Test fun `presets are read when the widget opens`() {
        val lock = preset("DU", Action.LockScreen)
        presets = listOf(lock)
        open()
        tap(DOWN, 400); tap(UP, 500)
        assertEquals(listOf(Effect.End(Ending.MATCHED, lock)), endings)
    }

    /** Whatever the keys do: closed never consumes a press, open always does, releases follow. */
    @Test fun `consumption rules hold for random input`() {
        val rnd = Random(7)
        var opened = 0
        repeat(300) {
            val engine = BlastEngine { presets }
            val down = mutableMapOf<VolumeKey, Boolean>()
            var t = 0L
            repeat(200) {
                t += rnd.nextLong(0, if (rnd.nextInt(10) == 0) 4000 else 120)
                val k = if (rnd.nextBoolean()) UP else DOWN
                engine.tick(t)
                val visible = engine.visible
                if (k in down) {
                    assertEquals(down.remove(k), engine.onKey(k, false, t).consumed)
                } else {
                    val c = engine.onKey(k, true, t).consumed
                    assertEquals(visible, c)
                    down[k] = c
                }
                if (!visible && engine.visible) opened++
                engine.deadlineMs?.let { assertTrue(it > t) }
            }
        }
        assertTrue("the input must also open the widget", opened > 20)
    }
}
