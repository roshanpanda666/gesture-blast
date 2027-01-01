package dev.gestureblast.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * What tells one whole movement from another, whichever way the phone is held.
 *
 * @property peakAcc strongest acceleration, m/s²
 * @property peakGyro fastest turning, rad/s
 * @property alongY how much of the turning is around the long side of the phone, 0 to 1
 * @property angle how wide the phone turns in one stroke, in radians
 * @property cycleMs time for there and back
 * @property turns how many times the phone turns, there and back counted separately
 * @property swings how many times the acceleration changes to the opposite direction, plus one
 */
data class MotionFeatures(
    val peakAcc: Float,
    val peakGyro: Float,
    val alongY: Float,
    val angle: Float,
    val cycleMs: Float,
    val turns: Int,
    val swings: Int,
) {
    /** On scales where a difference of 1 is a clearly different movement. */
    private fun scaled() = floatArrayOf(
        0.6f * ln(peakAcc + 1), 0.6f * ln(peakGyro + 1), 2f * alongY, 1.1f * ln(angle + 0.15f), 1.5f * ln(cycleMs / 300f + 0.1f),
        0.5f * ln(turns + 1f), 0.4f * ln(swings + 1f),
    )

    fun distance(o: MotionFeatures): Float {
        val a = scaled()
        val b = o.scaled()
        return sqrt(a.indices.sumOf { ((a[it] - b[it]) * (a[it] - b[it])).toDouble() }).toFloat()
    }

    companion object {
        fun of(segment: MotionSegment): MotionFeatures {
            val s = core(segment.samples)
            val peakAcc = s.maxOf { it.acc.length }
            val peakGyro = s.maxOf { it.gyro.length }
            val turning = s.sumOf { (it.gyro dot it.gyro).toDouble() }
            val alongY = if (turning < 1e-3) 0f else (s.sumOf { (it.gyro.y * it.gyro.y).toDouble() } / turning).toFloat()
            val turns = turns(s)
            val angle = if (turns.isEmpty()) 0f else turns.map { it.angle }.average().toFloat()
            val swings = swings(s, peakAcc)
            // The turns give the tempo if there are any worth it; a swing in a curve can jolt twice per turn.
            val beats = if (angle > 0.3f && turns.size > 1) turns.map { it.middle } else swings
            // The middle one of the gaps, because a weak stroke that was left out makes a double gap.
            val cycle = if (beats.size > 1) 2f * beats.zipWithNext { a, b -> b - a }.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2f }
                else (s.last().tMs - s.first().tMs).toFloat()
            return MotionFeatures(peakAcc, peakGyro, alongY, angle, cycle, turns.size, swings.size)
        }

        /** Without lifting the phone before the movement and settling after it. */
        private fun core(s: List<MotionSample>): List<MotionSample> {
            val acc = 0.3f * s.maxOf { it.acc.length }
            val gyro = 0.3f * s.maxOf { it.gyro.length }
            fun lively(m: MotionSample) = m.acc.length > acc && m.acc.length > 4f || m.gyro.length > gyro && m.gyro.length > 2f
            val from = s.indexOfFirst(::lively)
            return if (from < 0) s else s.subList(from, s.indexOfLast(::lively) + 1)
        }

        private class Turn(val angle: Float, val middle: Long)

        /** The strokes around the axis that the phone turns around most. */
        private fun turns(s: List<MotionSample>): List<Turn> {
            val axis = mainAxis(s.map { it.gyro }) ?: return emptyList()
            val speed = s.map { it.gyro dot axis }
            val edge = maxOf(1f, 0.2f * speed.maxOf { abs(it) })
            val out = mutableListOf<Turn>()
            var i = 0
            while (i < s.size) {
                if (abs(speed[i]) < edge) { i++; continue }
                val from = i
                var angle = 0f
                while (i < s.size && speed[i] * speed[from] > 0 && abs(speed[i]) >= edge) {
                    val dt = if (i > 0) s[i].tMs - s[i - 1].tMs else 20L
                    angle += abs(speed[i]) * dt / 1000f
                    i++
                }
                out += Turn(angle, (s[from].tMs + s[i - 1].tMs) / 2)
            }
            val widest = out.maxOfOrNull { it.angle } ?: return emptyList()
            return out.filter { it.angle >= 0.4f * widest }
        }

        /** When each push in a new, opposite direction began. */
        private fun swings(s: List<MotionSample>, peak: Float): List<Long> {
            val edge = 0.4f * peak
            var dir: Vec? = null
            return s.filter { it.acc.length >= edge }.mapNotNull { m ->
                val last = dir
                if (last == null || m.acc.cosTo(last) < -0.3f) {
                    dir = m.acc
                    m.tMs
                } else null
            }
        }

        private fun mainAxis(v: List<Vec>): Vec? {
            // Repeatedly applying the sum of v·vᵀ turns any start towards the main axis.
            var axis = v.maxByOrNull { it.length }?.takeIf { it.length > 0.5f } ?: return null
            repeat(12) {
                val next = v.fold(Vec(0f, 0f, 0f)) { sum, w -> sum + w * (w dot axis) }
                axis = next * (1 / next.length.coerceAtLeast(1e-6f))
            }
            return axis
        }
    }
}

/** The user's own examples of the built-in motions. */
data class MotionProfile(val examples: Map<BuiltInMotion, List<MotionFeatures>>) {
    private fun nearest(f: MotionFeatures, among: List<MotionFeatures>) = among.minOfOrNull { f.distance(it) } ?: Float.MAX_VALUE

    private val limit: Float by lazy {
        val spread = examples.values.flatMap { list -> list.map { f -> nearest(f, list.filter { it !== f }) } }.filter { it < Float.MAX_VALUE }.maxOrNull() ?: 0f
        (1.8f * spread).coerceIn(0.7f, 1.2f)
    }

    fun classify(f: MotionFeatures, sensitivity: Sensitivity): BuiltInMotion? {
        val (motion, list) = examples.minByOrNull { nearest(f, it.value) } ?: return null
        val effort = 0.6f * sensitivity.scale
        return motion.takeIf {
            nearest(f, list) <= limit && f.peakAcc >= effort * list.minOf { it.peakAcc } && f.peakGyro >= effort * list.minOf { it.peakGyro }
        }
    }

    /** Two motions with an example that is more like the other motion than like its own, or null. */
    fun confused(): Pair<BuiltInMotion, BuiltInMotion>? {
        for ((motion, list) in examples) for (f in list) {
            val own = nearest(f, list.filter { it !== f })
            val (other, theirs) = examples.filterKeys { it != motion }.minByOrNull { nearest(f, it.value) } ?: continue
            if (nearest(f, theirs) <= own) return motion to other
        }
        return null
    }

    fun encode(): String = examples.entries.joinToString(";") { (m, list) ->
        m.name + ":" + list.joinToString("|") { f ->
            listOf(f.peakAcc, f.peakGyro, f.alongY, f.angle, f.cycleMs, f.turns, f.swings).joinToString(",")
        }
    }

    companion object {
        const val TAKES = 3

        /** Null unless every motion has examples that can be read. */
        fun decode(text: String): MotionProfile? = runCatching {
            val map = text.split(";").associate { part ->
                val (name, list) = part.split(":")
                BuiltInMotion.valueOf(name) to list.split("|").map { e ->
                    val v = e.split(",")
                    MotionFeatures(v[0].toFloat(), v[1].toFloat(), v[2].toFloat(), v[3].toFloat(), v[4].toFloat(), v[5].toInt(), v[6].toInt())
                }
            }
            MotionProfile(map).takeIf { map.keys.containsAll(BuiltInMotion.entries) }
        }.getOrNull()
    }
}

/**
 * Tells which [BuiltInMotion] a whole movement is. It never decides in the middle of one: a chop and
 * a twist jolt the phone as hard as a shake does, and only the whole movement shows the difference.
 *
 * Without a [profile] it goes by what the motions are like for most people. A twist turns around the
 * long side of the phone. A shake and a chop both turn it around another axis, and a hard shake
 * turns it as wide as a chop; but a shake goes there and back three to five times a second, and
 * nobody chops that fast.
 */
class MotionClassifier(private val sensitivity: Sensitivity = Sensitivity.NORMAL, private val profile: MotionProfile? = null) {
    fun classify(f: MotionFeatures): BuiltInMotion? {
        if (profile != null) return profile.classify(f, sensitivity)
        val twice = f.turns >= 3
        val turnsHard = f.peakGyro >= 5.5f * sensitivity.scale
        val twisting = f.alongY >= 0.8f && f.angle >= 0.4f
        val chopping = f.angle >= 0.6f && f.cycleMs in SLOWEST_SHAKE_MS..1300f
        return when {
            twisting -> BuiltInMotion.TWIST.takeIf { twice && turnsHard && f.cycleMs <= 1300 }
            chopping -> BuiltInMotion.CHOP.takeIf { twice && turnsHard }
            // Taps on the phone jolt it too, but hardly turn it. A hand that shakes always does.
            (f.turns >= 4 || f.swings >= 4) && f.peakGyro >= 3f && f.peakAcc >= 13f * sensitivity.scale && f.cycleMs <= 480 -> BuiltInMotion.SHAKE
            else -> null
        }
    }

    private companion object {
        const val SLOWEST_SHAKE_MS = 330f
    }
}
