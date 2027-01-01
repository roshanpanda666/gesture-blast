package dev.gestureblast.core

import dev.gestureblast.core.BuiltInMotion.CHOP
import dev.gestureblast.core.BuiltInMotion.SHAKE
import dev.gestureblast.core.BuiltInMotion.TWIST
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Made-up movements, sampled every 20 ms like the real sensors. */
internal object Moves {
    private val zero = Vec(0f, 0f, 0f)
    val x = Vec(1f, 0f, 0f)
    val y = Vec(0f, 1f, 0f)
    val z = Vec(0f, 0f, 1f)

    /** [body] gives acceleration and turning speed at a time in ms; stillness of [rest] ms goes around it. */
    fun make(ms: Int, rest: Int = 400, noise: Float = 0.15f, seed: Int = 1, body: (Float) -> Pair<Vec, Vec>): List<MotionSample> {
        val r = Random(seed)
        fun n() = (r.nextFloat() - 0.5f) * 2 * noise
        return (0..(ms + 2 * rest) step 20).map { t ->
            val (a, g) = if (t in rest..rest + ms) body((t - rest).toFloat()) else zero to zero
            MotionSample(t.toLong(), a + Vec(n(), n(), n()), g + Vec(n(), n(), n()) * 0.3f)
        }
    }

    fun sine(t: Float, periodMs: Float) = sin(2 * PI.toFloat() * t / periodMs)

    fun shake(cycles: Int, periodMs: Int = 220, amp: Float = 22f, dir: Vec = x, turn: Float = 5f) =
        make(cycles * periodMs) { t -> dir * (amp * sine(t, periodMs.toFloat())) to z * (turn * sine(t + periodMs / 4f, periodMs.toFloat())) }

    /** Forearm or wrist turns there and back around [axis]; the phone also feels the swing. */
    fun turns(count: Int, axis: Vec, strokeMs: Int = 180, pauseMs: Int = 60, peak: Float = 10f, swing: Float = 20f): List<MotionSample> {
        val cycle = 2 * (strokeMs + pauseMs)
        return make(count * cycle) { t ->
            val inCycle = t % cycle
            val back = inCycle >= cycle / 2
            val p = inCycle % (cycle / 2)
            val w = if (p < strokeMs) sin(PI.toFloat() * p / strokeMs) * (if (back) -1 else 1) else 0f
            val push = if (p < strokeMs) sine(p, strokeMs.toFloat()) * (if (back) -1 else 1) else 0f
            x * (swing * push) to axis * (peak * w)
        }
    }

    /** A quick move in direction [dir]: speeding up, then stopping. */
    fun push(dir: Vec, ms: Int = 400, amp: Float = 12f, seed: Int = 1, turn: Vec = zero) =
        make(ms, noise = 0.4f, seed = seed) { t -> dir * (amp * sine(t, ms.toFloat())) to turn * sin(PI.toFloat() * t / ms) }

    /** One after the other, on one clock. */
    fun join(vararg parts: List<MotionSample>): List<MotionSample> {
        var at = 0L
        return parts.flatMap { p -> p.map { it.copy(tMs = it.tMs + at) }.also { at = it.last().tMs + 20 } }
    }
}

class MotionTest {
    private fun detect(s: List<MotionSample>, sens: Sensitivity = Sensitivity.NORMAL): List<BuiltInMotion> {
        val m = MotionMatcher(MotionClassifier(sens))
        return s.mapNotNull { m.onSample(it, emptyList())?.builtIn }
    }

    @Test fun `two shakes there and back are a shake, whatever the direction`() {
        for (dir in listOf(Moves.x, Moves.y, Moves.z, Vec(0.7f, 0.7f, 0f))) {
            assertEquals("$dir", listOf(SHAKE), detect(Moves.shake(3, dir = dir)))
        }
        assertEquals(listOf(SHAKE), detect(Moves.shake(2)))
    }

    @Test fun `one shake is not enough`() = assertEquals(emptyList<BuiltInMotion>(), detect(Moves.shake(1)))

    @Test fun `shake tempo`() {
        for (period in listOf(140, 180, 260, 320)) assertEquals("$period", listOf(SHAKE), detect(Moves.shake(3, period)))
        for (period in listOf(600, 900)) assertEquals("slow waving", emptyList<BuiltInMotion>(), detect(Moves.shake(5, period)))
    }

    @Test fun `a long shake counts once`() = assertEquals(listOf(SHAKE), detect(Moves.shake(5)))

    @Test fun `a fast shake that turns the phone is still a shake`() =
        assertEquals(listOf(SHAKE), detect(Moves.shake(4, periodMs = 210, turn = 16f)))

    /** The fault of version 1.2: every motion that jolts the phone was a shake. */
    @Test fun `hard jolts do not make a chop or a twist a shake`() {
        for (ms in listOf(110, 140, 180, 220)) for (jolt in listOf(5f, 15f, 25f, 35f)) {
            if (ms > 110) assertEquals("chop $ms $jolt", listOf(CHOP), detect(Moves.turns(2, Moves.z, ms, 40, 11f, jolt)))
            assertEquals("twist $ms $jolt", listOf(TWIST), detect(Moves.turns(2, Moves.y, ms, 30, 11f, jolt)))
        }
    }

    @Test fun `a single hard chop or twist is nothing`() {
        for (axis in listOf(Moves.z, Moves.y)) for (ms in listOf(110, 180)) {
            assertEquals(emptyList<BuiltInMotion>(), detect(Moves.turns(1, axis, ms, 30, 11f, 30f)))
        }
    }

    @Test fun `picking the phone up first does not hide the motion`() {
        val lift = Moves.make(500, rest = 0) { Moves.y * 3f to Moves.x * 1.5f }
        for ((motion, s) in listOf(SHAKE to Moves.shake(3), CHOP to Moves.turns(2, Moves.z), TWIST to Moves.turns(2, Moves.y))) {
            assertEquals(listOf(motion), detect(Moves.join(lift, s.drop(20))))
        }
    }

    /** As measured on a phone: 3.5 to 5 times a second, turning up to 130 degrees around a slanted axis. */
    @Test fun `a hard shake that turns the phone wide is a shake`() {
        for (period in listOf(205, 250, 285)) for (axis in listOf(Vec(-0.72f, 0.69f, -0.1f), Vec(-0.85f, 0.52f, 0f), Moves.z)) {
            assertEquals("$period $axis", listOf(SHAKE), detect(Moves.turns(4, axis, period / 2 - 10, 10, 26f, 60f)))
        }
    }

    @Test fun `a motion that goes on is found before it ends, and once`() {
        for ((motion, s) in listOf(SHAKE to Moves.shake(14, 250), TWIST to Moves.turns(8, Moves.y, 170, 15, 17f, 15f))) {
            val m = MotionMatcher()
            val seen = s.mapNotNull { x -> m.onSample(x, emptyList())?.let { x.tMs to it.builtIn } }
            assertEquals(listOf(motion), seen.map { it.second })
            assertTrue("$motion at ${seen[0].first}", seen[0].first < 400 + 1700)
        }
    }

    private fun features(s: List<MotionSample>) = MotionFeatures.of(segments(s).single())

    /** A hand whose chops are quick and narrow, and whose shakes are slow and wide. */
    private val hand = MotionProfile(mapOf(
        SHAKE to listOf(0, 10, 20).map { features(Moves.shake(3, 330 + it, amp = 18f, turn = 13f)) },
        CHOP to listOf(0, 8, 16).map { features(Moves.turns(2, Moves.z, 90 + it, 20, 8f, 30f)) },
        TWIST to listOf(0, 10, 20).map { features(Moves.turns(2, Moves.y, 150 + it, 20, 9f, 10f)) },
    ))

    @Test fun `a taught hand wins over the general rules`() {
        val shake = Moves.shake(3, 340, amp = 19f, turn = 13f)
        val chop = Moves.turns(2, Moves.z, 95, 20, 8.5f, 29f)
        val m = MotionMatcher(MotionClassifier(profile = hand))
        fun taught(s: List<MotionSample>) = s.mapNotNull { m.onSample(it, emptyList())?.builtIn }
        assertEquals("the general rules see", listOf(CHOP), detect(shake))
        assertEquals(listOf(SHAKE), taught(shake))
        m.reset()
        assertEquals(listOf(CHOP), taught(chop))
        m.reset()
        assertEquals(listOf(TWIST), taught(Moves.turns(2, Moves.y, 158, 20, 9.5f, 12f)))
        m.reset()
        assertEquals("gentle", emptyList<BuiltInMotion>(), taught(Moves.shake(3, 340, amp = 7f, turn = 4f)))
    }

    @Test fun `teaching notices two motions that are alike`() {
        assertNull(hand.confused())
        val same = listOf(0, 10, 20).map { features(Moves.shake(3, 230 + it)) }
        val mixed = MotionProfile(hand.examples + mapOf(SHAKE to same, CHOP to same.map { it.copy(cycleMs = it.cycleMs + 1) }))
        assertEquals(setOf(SHAKE, CHOP), mixed.confused()!!.toList().toSet())
    }

    @Test fun `a profile survives saving`() {
        assertEquals(hand, MotionProfile.decode(hand.encode()))
        for (bad in listOf("", "SHAKE:1,2", "WAVE:1,2,3,4,5,6,7", hand.encode().substringBefore(";"))) assertNull(bad, MotionProfile.decode(bad))
    }

    @Test fun `gentle movement is nothing`() {
        assertEquals(emptyList<BuiltInMotion>(), detect(Moves.shake(5, amp = 8f)))
        assertEquals(emptyList<BuiltInMotion>(), detect(Moves.turns(4, Moves.z, peak = 4f, swing = 4f)))
    }

    @Test fun `sensitivity changes the effort`() {
        val soft = Moves.shake(3, amp = 11.5f)
        assertEquals(emptyList<BuiltInMotion>(), detect(soft))
        assertEquals(listOf(SHAKE), detect(soft, Sensitivity.HIGH))
        val firm = Moves.shake(3, amp = 15.5f)
        assertEquals(listOf(SHAKE), detect(firm))
        assertEquals(emptyList<BuiltInMotion>(), detect(firm, Sensitivity.LOW))
    }

    @Test fun `two chops`() {
        for (axis in listOf(Moves.z, Moves.x, Moves.z * -1f)) assertEquals("$axis", listOf(CHOP), detect(Moves.turns(2, axis)))
        assertEquals("slower", listOf(CHOP), detect(Moves.turns(2, Moves.z, strokeMs = 260, pauseMs = 100, peak = 8f)))
    }

    @Test fun `one chop is not enough`() = assertEquals(emptyList<BuiltInMotion>(), detect(Moves.turns(1, Moves.z)))

    @Test fun `two twists`() {
        assertEquals(listOf(TWIST), detect(Moves.turns(2, Moves.y, swing = 5f)))
        assertEquals(listOf(TWIST), detect(Moves.turns(2, Moves.y * -1f, swing = 5f)))
    }

    @Test fun `two turns far apart are not a gesture`() =
        assertEquals(emptyList<BuiltInMotion>(), detect(Moves.join(Moves.turns(1, Moves.z), Moves.turns(1, Moves.z))
            .map { it.copy(tMs = it.tMs) }.let { s -> Moves.join(s.take(s.size / 2), Moves.make(1000) { Vec(0f, 0f, 0f) to Vec(0f, 0f, 0f) }, s.drop(s.size / 2)) }))

    @Test fun `walking is nothing`() {
        // Each step bumps the phone upwards, and the arm swings.
        val walk = Moves.make(20_000) { t ->
            Moves.y * (9f * exp(-(((t % 520f) - 60f) / 40f).let { it * it })) to Moves.x * (1.5f * Moves.sine(t, 1040f))
        }
        assertEquals(emptyList<BuiltInMotion>(), detect(walk))
    }

    @Test fun `a gap in the samples starts over`() {
        val s = Moves.push(Moves.x)
        assertEquals(0, segments(s.take(25) + s.drop(25).map { it.copy(tMs = it.tMs + 300) }.take(5)).size)
    }

    private fun segments(s: List<MotionSample>) = MotionSegmenter().let { g -> s.mapNotNull(g::onSample) }

    private fun take(s: List<MotionSample>) = MotionTake.of(segments(s).single())

    @Test fun `a movement is cut from rest to rest`() {
        val s = segments(Moves.push(Moves.x, 400)).single()
        assertTrue("${s.durationMs}", s.durationMs in 300..420)
        assertEquals(2, segments(Moves.join(Moves.push(Moves.x), Moves.push(Moves.y))).size)
    }

    @Test fun `weak, short and endless movements are not cut`() {
        assertEquals(0, segments(Moves.push(Moves.x, amp = 4f)).size)
        assertEquals(0, segments(Moves.push(Moves.x, ms = 80, amp = 15f)).size)
        val endless = segments(Moves.shake(20, periodMs = 200)).single()
        assertFalse(endless.whole)
    }

    @Test fun `after an endless movement the next one counts`() =
        assertEquals(listOf(false, true), segments(Moves.join(Moves.shake(20, periodMs = 200), Moves.push(Moves.x))).map { it.whole })

    @Test fun `the same movement is close, others are far`() {
        val right = take(Moves.push(Moves.x))
        assertEquals(0f, right.distance(right), 1e-6f)
        for (other in listOf(
            take(Moves.push(Moves.x, seed = 2)), take(Moves.push(Moves.x, ms = 300, amp = 14f, seed = 3)),
            take(Moves.push(Moves.x, ms = 560, amp = 10f, seed = 4)),
        )) assertTrue("${right.distance(other)}", right.distance(other) < MotionTemplate.SAME)
        for (other in listOf(Moves.x * -1f, Moves.y, Moves.y * -1f, Moves.z, Moves.z * -1f)) {
            val d = right.distance(take(Moves.push(other)))
            assertTrue("$other $d", d > 0.7f)
        }
    }

    private fun template(dir: Vec) = MotionTemplate((1..3).map { take(Moves.push(dir, ms = 360 + 40 * it, amp = 10f + it, seed = it)) })

    @Test fun `a recorded movement is found again, and only that`() {
        val right = template(Moves.x)
        for (seed in 10..30) assertTrue(right.matches(take(Moves.push(Moves.x, ms = 320 + seed * 6, amp = 9f + seed % 5, seed = seed))))
        for (dir in listOf(Moves.x * -1f, Moves.y, Moves.z)) assertFalse(right.matches(take(Moves.push(dir, seed = 9))))
    }

    @Test fun `recording takes three alike`() {
        val r = MotionRecorder()
        val events = Moves.join(Moves.push(Moves.x), Moves.push(Moves.x, seed = 2), Moves.push(Moves.y), Moves.push(Moves.x, 440, seed = 3))
            .mapNotNull(r::onSample)
        assertEquals(listOf(MotionRecorder.Event.Taken(1), MotionRecorder.Event.Taken(2), MotionRecorder.Event.Different), events.take(3))
        assertEquals(3, (events[3] as MotionRecorder.Event.Done).template.takes.size)
        assertEquals(4, events.size)
    }

    @Test fun `an odd first take is replaced`() {
        val r = MotionRecorder()
        val events = Moves.join(Moves.push(Moves.y), Moves.push(Moves.x), Moves.push(Moves.x, seed = 2), Moves.push(Moves.x, seed = 3)).mapNotNull(r::onSample)
        assertEquals(MotionRecorder.Event.Different, events[1])
        assertTrue(events[3] is MotionRecorder.Event.Done)
    }

    @Test fun `a built-in motion cannot be recorded`() {
        val r = MotionRecorder()
        assertEquals(listOf(MotionRecorder.Event.IsBuiltIn(SHAKE)), Moves.shake(3).mapNotNull(r::onSample))
    }

    private val shake = Preset("s", Trigger.Motion(SHAKE, true), Action.Flashlight)
    private val right = Preset("r", Trigger.Recorded(template(Moves.x), false), Action.NextTrack)
    private val up = Preset("u", Trigger.Recorded(template(Moves.y), false), Action.PlayPause)

    @Test fun `the matcher finds the preset`() {
        val all = listOf(shake, right, up, preset("UU"))
        fun run(s: List<MotionSample>, p: List<Preset> = all) = MotionMatcher().let { m -> s.mapNotNull { m.onSample(it, p)?.preset } }
        assertEquals(listOf(shake), run(Moves.shake(3)))
        assertEquals(listOf(right), run(Moves.push(Moves.x, seed = 7)))
        assertEquals(listOf(up), run(Moves.push(Moves.y, seed = 7)))
        assertEquals(emptyList<Preset>(), run(Moves.push(Moves.z, seed = 7)))
        assertEquals(emptyList<Preset>(), run(Moves.shake(3), listOf(right)))
        assertEquals(listOf(shake, right, up), run(Moves.join(Moves.shake(3), Moves.push(Moves.x), Moves.push(Moves.y))))
    }

    @Test fun `motion presets cannot clash`() {
        val all = listOf(shake, right)
        assertEquals(PresetRules.Problem.SameMotion(shake), PresetRules.check(Trigger.Motion(SHAKE, false), null, all))
        assertNull(PresetRules.check(Trigger.Motion(SHAKE, false), shake.id, all))
        assertNull(PresetRules.check(Trigger.Motion(CHOP, true), null, all))
        assertEquals(PresetRules.Problem.SameMotion(right), PresetRules.check(Trigger.Recorded(template(Moves.x), true), null, all))
        assertNull(PresetRules.check(up.trigger, null, all))
        assertNull("patterns are separate", PresetRules.check(Pattern.parse("UU")!!, null, all))
    }

    @Test fun `motions survive saving`() {
        val all = listOf(shake, right, up.copy(enabled = false), preset("UDU")) +
            BuiltInMotion.entries.map { Preset(it.name, Trigger.Motion(it, false), Action.CycleSound) }
        assertEquals(all, PresetCodec.decode(PresetCodec.encode(all)))
    }

    private fun open(e: BlastEngine) {
        for (t in listOf(0L, 200L)) {
            e.onKey(VolumeKey.UP, true, t); e.onKey(VolumeKey.DOWN, true, t + 10)
            e.onKey(VolumeKey.UP, false, t + 80); e.onKey(VolumeKey.DOWN, false, t + 80)
        }
    }

    @Test fun `a motion in the open widget ends it like a pattern`() {
        val e = BlastEngine { listOf(right) }
        open(e)
        assertEquals(listOf(BlastEngine.Effect.End(BlastEngine.Ending.MATCHED, right)), e.onMotion(right, 900))
        assertTrue(e.capturing)
        assertEquals(listOf(BlastEngine.Effect.Hide), e.tick(1250))
    }

    @Test fun `without the widget only any time motions run, and the volume keys stay free`() {
        val e = BlastEngine { listOf(shake, right) }
        assertEquals(emptyList<BlastEngine.Effect>(), e.onMotion(right, 100))
        assertEquals(listOf(BlastEngine.Effect.Tell(shake)), e.onMotion(shake, 200))
        assertTrue(e.visible)
        assertFalse(e.onKey(VolumeKey.UP, true, 300).consumed)
        assertFalse(e.onKey(VolumeKey.UP, false, 350).consumed)
        assertEquals(listOf(BlastEngine.Effect.Hide), e.tick(1100))
    }

    @Test fun `the widget can open while it tells of a motion`() {
        val e = BlastEngine { listOf(shake, preset("UU")) }
        e.onMotion(shake, 0)
        open(e)
        assertTrue(e.capturing)
        assertTrue(e.onKey(VolumeKey.UP, true, 500).consumed)
        assertEquals("not hidden by the message", 3500L, e.deadlineMs)
    }

    @Test fun `moving keeps the widget open`() {
        val e = BlastEngine { listOf(right) }
        open(e)
        e.onMoving(2000)
        assertEquals(5000L, e.deadlineMs)
    }
}
