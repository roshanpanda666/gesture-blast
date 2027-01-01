package dev.gestureblast.core

import dev.gestureblast.core.BlastEngine.Effect
import dev.gestureblast.core.HistoryEntry.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private val send = Action.Rose("send_location", "Send location: Mum", asks = true, args = mapOf("who" to "1"))

class PocketGuardTest {
    private val g = PocketGuard()

    @Test fun `nothing is blocked without a sensor or in the open`() {
        assertFalse(g.blocks(0))
        g.onReading(false, 10)
        assertFalse(g.blocks(10))
        assertFalse(g.blocks(5000))
    }

    @Test fun `a phone that is already in the pocket is blocked at once`() {
        g.onReading(true, 1000)
        assertTrue(g.blocks(1000))
    }

    @Test fun `a finger over the sensor is not a pocket`() {
        g.onReading(false, 0)
        g.onReading(true, 1000)
        assertFalse(g.blocks(1399))
        g.onReading(false, 1399)
        assertFalse(g.blocks(1399))
        assertFalse(g.blocks(1500))
    }

    @Test fun `being covered blocks after a moment, and taking it out a moment longer`() {
        g.onReading(false, 0)
        g.onReading(true, 1000)
        assertTrue(g.blocks(1400))
        assertTrue(g.blocks(60_000))
        g.onReading(false, 61_000)
        assertTrue(g.blocks(61_699))
        assertFalse(g.blocks(61_700))
    }

    @Test fun `the same reading again changes nothing`() {
        g.onReading(false, 0)
        g.onReading(true, 1000)
        g.onReading(true, 1300)
        assertTrue(g.blocks(1400))
    }

    @Test fun `switching the sensor off forgets the pocket`() {
        g.onReading(true, 0)
        g.reset()
        assertFalse(g.blocks(5000))
    }

    @Test fun `distances`() {
        assertTrue(PocketGuard.near(0f, 5f))
        assertFalse(PocketGuard.near(5f, 5f))
        assertTrue(PocketGuard.near(0f, 1f))
        assertFalse(PocketGuard.near(1f, 1f))
        assertFalse(PocketGuard.near(8f, 10f))
    }
}

class LockedTest {
    private val light = Preset("a", Pattern.parse("UU")!!, Action.Flashlight)
    private val mum = Preset("b", Pattern.parse("DD")!!, send)

    @Test fun `only what cannot be undone starts without the lock screen`() {
        assertTrue(light.whenLocked)
        assertFalse(mum.whenLocked)
        assertTrue(Preset("c", Pattern.parse("DD")!!, send.copy(asks = false)).whenLocked)
    }

    @Test fun `the lock screen leaves only what is allowed there`() {
        val off = light.copy(id = "d", enabled = false)
        val all = listOf(light, mum, off)
        assertEquals(listOf(light, mum), all.usable(locked = false))
        assertEquals(listOf(light), all.usable(locked = true))
        assertEquals(listOf(mum.copy(whenLocked = true)), listOf(light.copy(whenLocked = false), mum.copy(whenLocked = true)).usable(locked = true))
    }

    @Test fun `the choice is saved`() {
        for (p in listOf(light, mum)) for (enabled in listOf(true, false)) for (locked in listOf(true, false)) {
            val q = p.copy(enabled = enabled, whenLocked = locked)
            assertEquals(listOf(q), PresetCodec.decode(PresetCodec.encode(listOf(q))))
        }
    }

    @Test fun `presets from before the choice get the safe one`() {
        assertEquals(listOf(light), PresetCodec.decode("a\t1\tUU\tflashlight"))
        assertEquals(listOf(mum.copy(enabled = false)), PresetCodec.decode("b\t0\tDD\trose\tsend_location\tSend location: Mum\t1\twho\t1"))
    }

    @Test fun `a locked phone does not open the way to a macro`() {
        var locked = true
        val e = BlastEngine { listOf(light, mum).usable(locked) }
        fun enter(t: Long): List<Effect> {
            for (i in 0..1) {
                e.onKey(VolumeKey.UP, true, t + i * 200); e.onKey(VolumeKey.DOWN, true, t + i * 200 + 10)
                e.onKey(VolumeKey.UP, false, t + i * 200 + 60); e.onKey(VolumeKey.DOWN, false, t + i * 200 + 70)
            }
            val out = mutableListOf<Effect>()
            for (i in 0..1) {
                out += e.onKey(VolumeKey.DOWN, true, t + 500 + i * 100).effects
                out += e.onKey(VolumeKey.DOWN, false, t + 540 + i * 100).effects
            }
            return out
        }
        assertFalse(enter(0).any { it is Effect.Ask })
        e.tick(5000)
        locked = false
        assertTrue(enter(10_000).any { it is Effect.Ask })
    }
}

class HistoryTest {
    private val tab = Preset("a", Trigger.Taps(TapPattern(listOf(2, 3)), true), Action.OpenApp("x.y", "A\tb\nc"))
    private val mum = Preset("b", Trigger.Motion(BuiltInMotion.TWIST, true), send)

    @Test fun `entries come back, newest first`() {
        val one = HistoryEntry(5, Outcome.RAN, tab)
        val two = HistoryEntry(9, Outcome.STOPPED, mum)
        assertEquals(listOf(two, one), HistoryCodec.decode(HistoryCodec.add(HistoryCodec.add("", one), two)))
    }

    @Test fun `only the last ones are kept`() {
        var s = ""
        for (i in 1L..60) s = HistoryCodec.add(s, HistoryEntry(i, Outcome.RAN, tab))
        assertEquals((60L downTo 11).toList(), HistoryCodec.decode(s).map { it.timeMs })
    }

    @Test fun `damaged lines are skipped`() {
        val good = HistoryCodec.add("", HistoryEntry(5, Outcome.FAILED, mum))
        assertEquals(1, HistoryCodec.decode("\nx\n1\tRAN\n1\tODD\ta\t1\tUU\tlock\nz\tRAN\ta\t1\tUU\tlock\n$good").size)
        assertEquals(emptyList<HistoryEntry>(), HistoryCodec.decode(""))
    }
}
