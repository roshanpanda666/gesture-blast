package dev.gestureblast.core

import kotlin.math.sqrt

data class Vec(val x: Float, val y: Float, val z: Float) {
    val length get() = sqrt(x * x + y * y + z * z)
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y, z + o.z)
    operator fun times(k: Float) = Vec(x * k, y * k, z * k)
    infix fun dot(o: Vec) = x * o.x + y * o.y + z * o.z

    /** 1 for the same direction, -1 for the opposite one. */
    fun cosTo(o: Vec): Float = (length * o.length).let { if (it < 1e-6f) 0f else (this dot o) / it }
}

/**
 * One reading, in the axes of the phone: x to the right, y to the top, z out of the screen.
 *
 * @property acc acceleration without gravity, m/s²
 * @property gyro turning speed, rad/s
 */
data class MotionSample(val tMs: Long, val acc: Vec, val gyro: Vec)

/** The motions that need no recording. Each has to be made twice, so that handling the phone is not one. */
enum class BuiltInMotion(val label: String, val how: String) {
    SHAKE("Shake twice", "Shake the phone fast, there and back."),
    CHOP("Chop twice", "Two separate chops with your forearm, slower than a shake."),
    TWIST("Twist twice", "Turn your wrist and back, like a key in a lock."),
}

/** @property scale how much effort a built-in motion takes */
enum class Sensitivity(val label: String, val scale: Float) { LOW("Low", 1.35f), NORMAL("Normal", 1f), HIGH("High", 0.75f) }

/** One movement from rest to rest. */
data class MotionSegment(val samples: List<MotionSample>, /** False for the start of one that went on and on. */ val whole: Boolean = true) {
    val durationMs get() = samples.last().tMs - samples.first().tMs
    /** Whether it is more than picking the phone up. */
    val strong get() = samples.any { it.acc.length > 6f } || samples.any { it.gyro.length > 4f }
}

/** Cuts a stream of samples into [MotionSegment]s. */
class MotionSegmenter {
    private val samples = mutableListOf<MotionSample>()
    private var lastActive = 0L
    private var overflow = false

    /** Whether a movement is going on. */
    val active get() = samples.isNotEmpty() || overflow

    /** The movement so far, or null. */
    val current get() = if (samples.isEmpty()) null else MotionSegment(samples.toList(), whole = false)

    fun reset() {
        samples.clear()
        overflow = false
    }

    /** Drops the current movement, and everything until the phone is still again. */
    fun skip() {
        overflow = active
        samples.clear()
    }

    fun onSample(s: MotionSample): MotionSegment? {
        val moving = s.acc.length > 2f || s.gyro.length > 1.2f
        if (samples.isNotEmpty() && s.tMs - samples.last().tMs !in 0..MAX_GAP_MS) reset()
        if (moving) lastActive = s.tMs
        val rested = s.tMs - lastActive >= REST_MS
        if (overflow) {
            if (rested) overflow = false
            return null
        }
        if (samples.isEmpty() && !moving) return null
        samples += s
        if (s.tMs - samples.first().tMs > MAX_MS + REST_MS) {
            // Too long for a recorded movement, but a long shake is still a shake.
            val start = MotionSegment(samples.toList(), whole = false)
            samples.clear()
            overflow = true
            return start
        }
        if (!rested) return null
        val segment = MotionSegment(samples.filter { it.tMs <= lastActive })
        samples.clear()
        return segment.takeIf { it.durationMs in MIN_MS..MAX_MS && it.strong }
    }

    companion object {
        /** Longer than the pause between two chops. */
        const val REST_MS = 350L
        const val MIN_MS = 150L
        const val MAX_MS = 2500L
        private const val MAX_GAP_MS = 200L
    }
}

/**
 * One take of a recorded movement, in a fixed number of points so that takes of different length can
 * be compared. Whole numbers, so that saving loses nothing.
 */
data class MotionTake(val durationMs: Int, val values: List<Int>) {
    private val points: List<FloatArray> by lazy {
        values.chunked(CHANNELS) { c -> FloatArray(CHANNELS) { c[it] / QUANT } }
    }

    /**
     * How different two takes are: 0 for the same, around 1 and more for unrelated movements. Time
     * may stretch a little in between (dynamic time warping).
     */
    fun distance(o: MotionTake): Float {
        val ratio = durationMs.toFloat() / o.durationMs
        if (ratio !in 0.45f..2.2f) return UNRELATED
        val a = points
        val b = o.points
        val energy = (a.sumOf { norm(it) } + b.sumOf { norm(it) }) / (2 * POINTS)
        if (energy < 1e-3) return UNRELATED
        var prev = FloatArray(POINTS + 1) { Float.POSITIVE_INFINITY }.also { it[0] = 0f }
        for (i in 1..POINTS) {
            val row = FloatArray(POINTS + 1) { Float.POSITIVE_INFINITY }
            for (j in maxOf(1, i - BAND)..minOf(POINTS, i + BAND)) {
                row[j] = gap(a[i - 1], b[j - 1]) + minOf(prev[j], row[j - 1], prev[j - 1])
            }
            prev = row
        }
        return prev[POINTS] / POINTS / energy.toFloat()
    }

    private fun norm(p: FloatArray): Double = sqrt(p.sumOf { (it * it).toDouble() })

    private fun gap(p: FloatArray, q: FloatArray): Float {
        var sum = 0f
        for (i in p.indices) sum += (p[i] - q[i]) * (p[i] - q[i])
        return sqrt(sum)
    }

    companion object {
        const val POINTS = 32
        const val CHANNELS = 6
        const val UNRELATED = 9f
        private const val BAND = 7
        private const val QUANT = 100f

        fun of(segment: MotionSegment): MotionTake {
            val s = segment.samples
            val t0 = s.first().tMs
            val step = segment.durationMs.toFloat() / (POINTS - 1)
            val out = ArrayList<Int>(POINTS * CHANNELS)
            var j = 0
            for (i in 0 until POINTS) {
                val t = t0 + i * step
                while (j < s.size - 2 && s[j + 1].tMs < t) j++
                val a = s[j]
                val b = s[minOf(j + 1, s.size - 1)]
                val k = if (b.tMs == a.tMs) 0f else ((t - a.tMs) / (b.tMs - a.tMs)).coerceIn(0f, 1f)
                // Scaled so that a brisk movement gives about 1 for both sensors.
                val acc = (a.acc * (1 - k) + b.acc * k) * (1 / 10f)
                val gyro = (a.gyro * (1 - k) + b.gyro * k) * (1 / 5f)
                for (v in listOf(acc.x, acc.y, acc.z, gyro.x, gyro.y, gyro.z)) out += Math.round(v * QUANT)
            }
            return MotionTake(segment.durationMs.toInt(), out)
        }
    }
}

/** A movement the user recorded, as a few takes of it. */
data class MotionTemplate(val takes: List<MotionTake>) {
    /** Wider if the user's own takes differ more. */
    val limit: Float by lazy {
        val spread = takes.indices.flatMap { i -> (i + 1 until takes.size).map { takes[i].distance(takes[it]) } }.maxOrNull() ?: 0f
        (spread * 1.4f).coerceIn(0.38f, 0.6f)
    }

    fun distance(take: MotionTake): Float = takes.minOf { it.distance(take) }

    fun matches(take: MotionTake) = distance(take) <= limit

    /** Whether one movement could run either of them. */
    fun clashesWith(o: MotionTemplate) = o.takes.any(::matches) || takes.any(o::matches)

    companion object {
        const val TAKES = 3
        /** Two takes of one movement should be closer than this. */
        const val SAME = 0.5f
    }
}

/** Collects the takes of a new movement, and says what is wrong with one. */
class MotionRecorder(classifier: MotionClassifier = MotionClassifier()) {
    sealed interface Event {
        data class Taken(val count: Int) : Event
        data class Done(val template: MotionTemplate) : Event
        data object Different : Event
        data class IsBuiltIn(val motion: BuiltInMotion) : Event
    }

    private val matcher = MotionMatcher(classifier)
    private val takes = mutableListOf<MotionTake>()

    fun onSample(s: MotionSample): Event? {
        val seen = matcher.onSample(s, emptyList()) ?: return null
        seen.builtIn?.let { return Event.IsBuiltIn(it) }
        if (!seen.segment.whole) return Event.Different
        val take = MotionTake.of(seen.segment)
        if (takes.any { it.distance(take) > MotionTemplate.SAME }) {
            // The first take may be the odd one. With only that one, start from the new one.
            if (takes.size == 1) takes[0] = take
            return Event.Different
        }
        takes += take
        return if (takes.size == MotionTemplate.TAKES) Event.Done(MotionTemplate(takes.toList())) else Event.Taken(takes.size)
    }
}

/** Finds the preset for a motion. */
class MotionMatcher(private val classifier: MotionClassifier = MotionClassifier()) {
    /** A finished movement: what it was, and the preset it runs, if any. */
    data class Seen(val segment: MotionSegment, val features: MotionFeatures, val builtIn: BuiltInMotion?, val preset: Preset?)

    private val segmenter = MotionSegmenter()

    /** What the movement looked like the last times, while it goes on. */
    private var guess: BuiltInMotion? = null
    private var agreed = 0
    private var samples = 0

    val moving get() = segmenter.active

    /** Whether the movement that goes on looks like the start of a shake, chop or twist. */
    var likely = false
        private set

    fun reset() {
        segmenter.reset()
        likely = false
        guess = null
        agreed = 0
    }

    /** @param presets those that may run now */
    fun onSample(s: MotionSample, presets: List<Preset>): Seen? {
        val segment = segmenter.onSample(s)
        if (!segmenter.active) likely = false
        if (segment != null) {
            guess = null
            agreed = 0
            val features = MotionFeatures.of(segment)
            return seen(segment, features, classifier.classify(features), presets)
        }
        return if (++samples % LOOK_EVERY == 0) early(presets) else null
    }

    /**
     * People keep shaking until something happens, so a motion that is clear already does not have to
     * end first. Clear means two full times there and back, and the same answer a few times in a row.
     */
    private fun early(presets: List<Preset>): Seen? {
        val segment = segmenter.current ?: return null
        val features = MotionFeatures.of(segment)
        likely = features.peakGyro >= 4f && (features.turns >= 2 || features.swings >= 3)
        // A shake may start as slowly as a chop, so a chop has to wait for the end.
        val now = if (features.turns >= 4 && segment.durationMs >= EARLIEST_MS) classifier.classify(features).takeIf { it != BuiltInMotion.CHOP } else null
        agreed = if (now != null && now == guess) agreed + 1 else 1
        guess = now
        if (now == null || agreed < AGREE) return null
        segmenter.skip()
        likely = false
        guess = null
        agreed = 0
        return seen(segment, features, now, presets)
    }

    private fun seen(segment: MotionSegment, features: MotionFeatures, builtIn: BuiltInMotion?, presets: List<Preset>): Seen {
        val preset = if (builtIn != null) {
            presets.find { (it.trigger as? Trigger.Motion)?.motion == builtIn }
        } else if (segment.whole) {
            recorded(MotionTake.of(segment), presets)
        } else null
        return Seen(segment, features, builtIn, preset)
    }

    private fun recorded(take: MotionTake, presets: List<Preset>): Preset? =
        presets.mapNotNull { p -> (p.trigger as? Trigger.Recorded)?.let { p to it.template } }
            .filter { it.second.matches(take) }.minByOrNull { it.second.distance(take) }?.first

    private companion object {
        /** In samples, about 100 ms. */
        const val LOOK_EVERY = 5
        const val EARLIEST_MS = 600L
        const val AGREE = 3
    }
}
