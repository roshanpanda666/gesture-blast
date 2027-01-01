package dev.gestureblast.core

import dev.gestureblast.core.BlastEngine.Effect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class TapTest {
    private val gravity = Vec(0f, 5f, 8.44f)

    /** The raw accelerometer, every 5 ms: knocks at [taps], each ringing out, in a hand that is never quite still. */
    private fun raw(taps: List<Int>, ms: Int = (taps.maxOrNull() ?: 0) + 1500, amp: Float = 7f, seed: Int = 1, dir: Vec = Moves.z, more: (Float) -> Vec = { Vec(0f, 0f, 0f) }): List<Pair<Long, Vec>> {
        val r = Random(seed)
        fun n() = (r.nextFloat() - 0.5f) * 0.5f
        return (0..ms step 5).map { t ->
            var k = 0f
            for (at in taps) if (t >= at) (t - at).toFloat().let { k += amp * exp(-it / 14f) * sin(2 * PI.toFloat() * (it + 5) / 24f) }
            val hand = 0.5f * sin(2 * PI.toFloat() * t / 900f)
            t.toLong() to gravity + dir * k + Vec(n(), n() + hand, n()) + more(t.toFloat())
        }
    }

    /** Times for a rhythm such as "-- --- --", with a hand's unevenness. */
    private fun times(marks: String, tap: Int = 180, pause: Int = 480, seed: Int = 1, uneven: Float = 0.15f): List<Int> {
        val r = Random(seed)
        var t = 500
        val out = mutableListOf<Int>()
        for ((i, c) in marks.withIndex()) {
            if (c == '-') out += t
            val gap = if (marks.getOrNull(i + 1) == ' ') pause else if (c == ' ') 0 else tap
            t += (gap * (1 + uneven * (2 * r.nextFloat() - 1))).toInt()
        }
        return out
    }

    private fun taps(marks: String, anyTime: Boolean = true) =
        Preset(marks, Trigger.Taps(TapPattern(marks.split(" ").map { it.length }), anyTime), Action.Flashlight)

    private fun run(s: List<Pair<Long, Vec>>, vararg presets: Preset, scale: Float = 1f) =
        TapMatcher(scale).let { m -> s.mapNotNull { (t, a) -> m.onSample(t, a, presets.toList())?.let { t to it } } }

    private fun ends(s: List<Pair<Long, Vec>>, vararg presets: Preset) =
        run(s, *presets).mapNotNull { (it.second as? TapMatcher.Event.End)?.pattern?.marks }

    @Test fun `rhythms are read at any tempo`() {
        for (marks in listOf("-- --- --", "--- -- --- -", "---", "- --", "-----", "- - --", "---- ----"))
            for ((tap, pause) in listOf(130 to 300, 180 to 480, 260 to 700)) for (seed in 1..8)
                assertEquals("$tap $pause $seed", listOf(marks), ends(raw(times(marks, tap, pause, seed), seed = seed)))
    }

    @Test fun `soft and hard taps count once each`() {
        for (amp in listOf(5f, 12f, 30f)) assertEquals("$amp", listOf("-- --- --"), ends(raw(times("-- --- --"), amp = amp)))
    }

    @Test fun `sensitivity decides how soft a tap may be`() {
        val s = raw(times("---"), amp = 2.5f)
        assertEquals(1, run(s, scale = 0.75f).count { it.second is TapMatcher.Event.End })
        assertEquals(0, run(s, scale = 1.35f).size)
    }

    @Test fun `a still hand, a vibration and knocks from the side are no taps`() {
        assertEquals(emptyList<String>(), ends(raw(emptyList(), 3000)))
        val buzz = raw(emptyList(), 3000) { t -> Moves.z * (if (t in 500f..1500f) 3f * sin(t * 1.1f) else 0f) }
        assertTrue(run(buzz).count { it.second is TapMatcher.Event.Tap } <= 1)
        assertEquals(emptyList<String>(), ends(raw(times("---"), dir = Moves.x)))
    }

    @Test fun `shaking is no tapping`() {
        for (period in listOf(200f, 280f, 420f)) {
            val s = raw(emptyList(), 4000) { t -> Vec(0.5f, 0.5f, 0.7f) * (if (t in 500f..2500f) 50f * sin(2 * PI.toFloat() * (t - 500) / period) else 0f) }
            assertEquals("$period", emptyList<String>(), ends(s))
        }
    }

    @Test fun `tapping is no shaking`() {
        // What the other sensors make of it: short jolts, and hardly any turning.
        val s = Moves.make(1600) { t -> Moves.z * (if (t % 200 < 40) 25f * (if (t % 200 < 20) 1 else -1) else 0f) to Moves.x * (if (t % 200 < 40) 1.5f else 0f) }
        assertEquals(emptyList<BuiltInMotion>(), MotionMatcher().let { m -> s.mapNotNull { m.onSample(it, emptyList())?.builtIn } })
    }

    @Test fun `the preset with the rhythm runs`() {
        val a = taps("-- --- --")
        val b = taps("--- -- --")
        fun found(marks: String) = run(raw(times(marks)), a, b).mapNotNull { (it.second as? TapMatcher.Event.End)?.preset }
        assertEquals(listOf(a), found("-- --- --"))
        assertEquals(listOf(b), found("--- -- --"))
        assertEquals(emptyList<Preset>(), found("-------"))
        assertEquals(emptyList<Preset>(), found("-- --- -"))
    }

    @Test fun `a rhythm that no other continues runs sooner`() {
        val at = times("---", uneven = 0f)
        fun end(vararg p: Preset) = run(raw(at), *p).single { it.second is TapMatcher.Event.End }.first - at.last()
        assertTrue(end(taps("---")) in 400L..420L)
        assertTrue(end(taps("---"), taps("--- --")) in 1000L..1020L)
    }

    @Test fun `tapping on after the preset ran does nothing`() {
        val all = run(raw(times("--- --", pause = 600, uneven = 0f)), taps("---")).filter { it.second !is TapMatcher.Event.Tap }
        assertEquals(1, all.size)
    }

    @Test fun `a touch of the screen drops the rhythm`() {
        val m = TapMatcher()
        val out = raw(times("---")).mapNotNull { (t, a) ->
            if (t == 800L) m.cancel()
            m.onSample(t, a, emptyList())
        }
        assertTrue(TapMatcher.Event.Dropped in out)
        assertFalse(out.any { it is TapMatcher.Event.End && it.pattern.count >= 3 })
    }

    @Test fun `too many taps are nothing`() {
        assertEquals(emptyList<String>(), ends(raw(times("-".repeat(20)))))
    }

    private fun record(vararg marks: String): List<TapRecorder.Event> {
        val r = TapRecorder()
        var at = 0L
        return marks.flatMapIndexed { i, m ->
            raw(times(m, seed = i + 1), seed = i + 1).map { it.first + at to it.second }.also { at = it.last().first + 5 }
        }.mapNotNull { (t, a) -> r.onSample(t, a) }.filter { it !is TapRecorder.Event.Tap }
    }

    @Test fun `recording takes the same rhythm twice`() {
        val a = TapPattern(listOf(2, 3, 2))
        val b = TapPattern(listOf(3, 2, 3, 1))
        assertEquals(listOf(TapRecorder.Event.Again(a), TapRecorder.Event.Done(a)), record("-- --- --", "-- --- --"))
        assertEquals(listOf(TapRecorder.Event.Again(a), TapRecorder.Event.Different(b), TapRecorder.Event.Done(b)),
            record("-- --- --", "--- -- --- -", "--- -- --- -"))
        assertEquals(listOf(TapRecorder.Event.TooShort), record("--"))
    }

    @Test fun `rhythms are saved and cannot clash`() {
        val a = taps("-- --- --")
        val all = listOf(a, taps("--- -- --- -", false))
        assertEquals(all, PresetCodec.decode(PresetCodec.encode(all)))
        assertEquals(PresetRules.Problem.SameMotion(a), PresetRules.check(a.trigger, null, all))
        assertNull(PresetRules.check(a.trigger, a.id, all))
        assertNull(PresetRules.check(taps("---").trigger, null, all))
        for (bad in listOf("", "2", "1-1", "0-3", "2--3", "9-9", "x")) assertNull(bad, TapPattern.parse(bad))
        assertEquals("single taps are one even group", TapPattern(listOf(3)), TapPattern.parse("1-1-1"))
    }

    @Test fun `the widget shows a gesture while it is made`() {
        val p = taps("---")
        val e = BlastEngine { listOf(p) }
        assertEquals(listOf(Effect.Watch), e.onGesture(0))
        assertEquals(emptyList<Effect>(), e.onGesture(500))
        assertFalse("the volume keys stay free", e.onKey(VolumeKey.UP, true, 600).consumed)
        assertEquals(listOf(Effect.Tell(p)), e.onMotion(p, 900))
        assertEquals("the answer is not replaced", emptyList<Effect>(), e.onGesture(950))
        assertEquals(listOf(Effect.Hide), e.tick(1800))
        assertEquals(listOf(Effect.Watch), e.onGesture(3000))
        assertEquals("nothing came of it", listOf(Effect.Hide), e.tick(4300))
    }

    @Test fun `a motion is likely before it is done, handling the phone is not`() {
        fun likely(s: List<MotionSample>) = MotionMatcher().let { m -> s.count { m.onSample(it, emptyList()); m.likely } }
        assertTrue(likely(Moves.shake(3)) > 5)
        assertTrue(likely(Moves.turns(2, Moves.y)) > 5)
        assertEquals(0, likely(Moves.push(Moves.x, turn = Moves.z * 3f)))
    }
}

class AskTest {
    private val send = Action.Rose("send_location", "Send location: A\tB", true, mapOf("who" to "+123", "text" to "x=1\ny"))
    private val tap = Preset("t", Trigger.Taps(TapPattern(listOf(3)), true), send)

    @Test fun `what cannot be undone waits, and then runs once`() {
        val e = BlastEngine { listOf(tap) }
        e.onGesture(0)
        assertEquals(listOf(Effect.Ask(tap, 3000)), e.onMotion(tap, 500))
        assertEquals("a second gesture does not count", emptyList<Effect>(), e.onMotion(tap, 1000) + e.onGesture(1100))
        assertEquals(emptyList<Effect>(), e.tick(3499))
        assertEquals(listOf(Effect.Tell(tap)), e.tick(3500))
        assertEquals(listOf(Effect.Hide), e.tick(4400))
    }

    @Test fun `a touch stops it`() {
        val e = BlastEngine { listOf(tap) }
        e.onMotion(tap, 0)
        assertEquals(listOf(Effect.Stopped(tap), Effect.Hide), e.dismiss(2000))
        assertEquals(emptyList<Effect>(), e.tick(9000))
    }

    @Test fun `opening the widget stops it too`() {
        val e = BlastEngine { listOf(tap) }
        e.onMotion(tap, 0)
        val out = listOf(100L, 300L).flatMap { t ->
            e.onKey(VolumeKey.UP, true, t).effects + e.onKey(VolumeKey.DOWN, true, t + 10).effects +
                e.onKey(VolumeKey.UP, false, t + 80).effects + e.onKey(VolumeKey.DOWN, false, t + 80).effects
        } + e.tick(3200) + e.tick(9000)
        assertFalse(out.any { it is Effect.Tell })
    }

    @Test fun `a pattern asks as well`() {
        val p = Preset("p", Pattern.parse("UU")!!, send)
        val e = BlastEngine { listOf(p) }
        for (t in listOf(0L, 200L)) {
            e.onKey(VolumeKey.UP, true, t); e.onKey(VolumeKey.DOWN, true, t + 10)
            e.onKey(VolumeKey.UP, false, t + 80); e.onKey(VolumeKey.DOWN, false, t + 80)
        }
        e.onKey(VolumeKey.UP, true, 600); e.onKey(VolumeKey.UP, false, 650)
        assertTrue(Effect.Ask(p, 3000) in e.onKey(VolumeKey.UP, true, 800).effects)
        assertFalse("the volume keys work again", e.onKey(VolumeKey.DOWN, true, 900).consumed)
    }

    @Test fun `a macro survives saving`() {
        val all = listOf(tap, tap.copy(id = "n", trigger = Trigger.Taps(TapPattern(listOf(4)), true), action = Action.Rose("home", "Home", false, emptyMap())))
        assertEquals(all, PresetCodec.decode(PresetCodec.encode(all)))
    }
}
