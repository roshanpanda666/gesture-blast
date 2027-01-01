package dev.gestureblast.core

import kotlin.math.abs
import kotlin.math.exp

/**
 * A rhythm of taps on the back of the phone, as the sizes of its groups: "-- --- --" is 2, 3, 2.
 * Only the groups count, not the tempo.
 */
data class TapPattern(val groups: List<Int>) {
    val count get() = groups.sum()
    val marks get() = groups.joinToString(" ") { "-".repeat(it) }
    val spoken get() = groups.joinToString(", pause, ") { if (it == 1) "1 tap" else "$it taps" }

    override fun toString() = groups.joinToString("-")

    /**
     * How clearly taps with these [gaps] in between are this rhythm: how much longer the shortest
     * pause between groups is than the longest one inside a group. 0 if they are not.
     */
    fun fit(gaps: List<Long>): Float {
        if (gaps.size != count - 1) return 0f
        val ends = groups.runningReduce(Int::plus).dropLast(1).toSet()
        val (between, inside) = gaps.withIndex().partition { it.index + 1 in ends }.let { (b, i) -> b.map { it.value } to i.map { it.value } }
        if (between.isEmpty()) return (EVEN * inside.min() / inside.max()).let { if (it >= 1f) it else 0f }
        return (between.min().toFloat() / inside.max()).let { if (it >= 1.25f) it else 0f }
    }

    companion object {
        const val MIN_TAPS = 3
        const val MAX_TAPS = 12
        /** Gaps in one even group may differ this much. */
        private const val EVEN = 1.9f

        /** Null if it is not a rhythm this app can use. Groups of one tap each are one even group. */
        fun parse(s: String): TapPattern? {
            val n = s.split("-").map { it.toIntOrNull()?.takeIf { g -> g > 0 } ?: return null }
            return normal(n).takeIf { it.count in MIN_TAPS..MAX_TAPS }
        }

        /** The rhythm that taps at these [times] make. */
        fun of(times: List<Long>): TapPattern {
            val gaps = times.zipWithNext { a, b -> (b - a).coerceAtLeast(1) }
            val sorted = gaps.sorted()
            // The pauses between groups are those above the biggest jump in length.
            val jump = (1 until sorted.size).maxByOrNull { sorted[it].toFloat() / sorted[it - 1] }
            val pause = jump?.takeIf { sorted[it] >= 1.45f * sorted[it - 1] }?.let { sorted[it] } ?: Long.MAX_VALUE
            val groups = mutableListOf(1)
            for (g in gaps) if (g >= pause) groups += 1 else groups[groups.size - 1]++
            return normal(groups)
        }

        private fun normal(groups: List<Int>) = TapPattern(if (groups.all { it == 1 }) listOf(groups.size) else groups)
    }
}

/**
 * Finds taps in the raw accelerometer, about 200 readings a second. A tap is a short knock through
 * the phone, front to back, while the phone as a whole stays where it is.
 *
 * @param scale how hard the taps have to be
 */
class TapDetector(private val scale: Float = 1f) {
    private var last = Long.MIN_VALUE
    private var smooth = Vec(0f, 0f, 0f)
    private var slow = smooth
    private var tapAt = 0L
    private var peak = 0f
    private var quietFrom: Long? = null
    private var armed = false
    private var ignoreUntil = 0L
    private var ignoreMs = 0L

    /** Whether the phone is being moved about; a tap cannot be told from that. */
    var moving = false
        private set

    /** Ignores everything for the next [ms], such as the phone's own vibration. */
    fun ignore(ms: Long) {
        ignoreMs = maxOf(ignoreMs, ms)
    }

    private var movedAt = Long.MIN_VALUE / 2

    /** True when a tap begins. */
    fun onSample(tMs: Long, acc: Vec): Boolean {
        val dt = if (last == Long.MIN_VALUE) -1 else tMs - last
        last = tMs
        if (dt !in 0..MAX_GAP_MS) {
            smooth = acc
            slow = acc
            peak = 0f
            armed = false
            quietFrom = null
            ignoreUntil = tMs + START_MS
            movedAt = Long.MIN_VALUE / 2
        }
        if (ignoreMs > 0) {
            ignoreUntil = maxOf(ignoreUntil, tMs + ignoreMs)
            ignoreMs = 0
        }
        if (dt > 0) {
            smooth += (acc + smooth * -1f) * (dt / (SMOOTH_MS + dt))
            slow += (acc + slow * -1f) * (dt / (SLOW_MS + dt))
        }
        if (abs(slow.length - GRAVITY) > 3f) movedAt = tMs
        moving = tMs - movedAt < SETTLE_MS

        val knock = acc + smooth * -1f
        val z = abs(knock.z)
        // The phone still rings for a moment after a hard tap.
        val level = maxOf(1.8f * scale, 0.5f * peak * exp(-(tMs - tapAt) / 120f))
        if (knock.length < 0.6f * level) {
            val from = quietFrom ?: tMs.also { quietFrom = it }
            if (tMs - from >= QUIET_MS) armed = true
        } else {
            quietFrom = null
        }
        if (tMs - tapAt <= RISE_MS) peak = maxOf(peak, z)
        if (moving || tMs < ignoreUntil) return false
        if (!armed || z < level || z < 0.6f * maxOf(abs(knock.x), abs(knock.y)) || tMs - tapAt < APART_MS) return false
        tapAt = tMs
        peak = z
        armed = false
        return true
    }

    private companion object {
        const val GRAVITY = 9.81f
        const val SMOOTH_MS = 30f
        const val SLOW_MS = 120f
        const val MAX_GAP_MS = 100L
        const val START_MS = 200L
        const val SETTLE_MS = 250L
        const val QUIET_MS = 10L
        const val RISE_MS = 20L
        const val APART_MS = 80L
    }
}

/** Puts taps together to rhythms, and finds the preset for one. */
class TapMatcher(scale: Float = 1f) {
    sealed interface Event {
        /** One more tap; [soFar] is the rhythm up to now. */
        data class Tap(val soFar: TapPattern) : Event
        data class End(val pattern: TapPattern, val preset: Preset?) : Event
        /** It was something else than tapping, or far too many taps. */
        data object Dropped : Event
    }

    private val detector = TapDetector(scale)
    private val times = mutableListOf<Long>()
    /** After a rhythm was too long, or ran its preset before the tapping ended: wait for a pause. */
    private var spent = false
    private var lastTap = 0L
    private var dropped = false

    /** Forgets the taps so far and ignores the next [ms]: a finger on the screen, a key, a vibration. */
    fun cancel(ms: Long = 200) {
        detector.ignore(ms)
        if (times.isNotEmpty()) dropped = true
        times.clear()
    }

    /** @param presets those that may run now */
    fun onSample(tMs: Long, acc: Vec, presets: List<Preset>): Event? {
        val tap = detector.onSample(tMs, acc)
        if (detector.moving && times.isNotEmpty()) {
            times.clear()
            dropped = true
        }
        if (dropped) {
            dropped = false
            return Event.Dropped
        }
        if (spent && tMs - lastTap >= PAUSE_MS) spent = false
        if (tap) {
            lastTap = tMs
            if (spent) return null
            times += tMs
            if (times.size <= TapPattern.MAX_TAPS) return Event.Tap(TapPattern.of(times))
            times.clear()
            spent = true
            return Event.Dropped
        }
        if (times.isEmpty()) return null
        val gaps = times.zipWithNext { a, b -> b - a }
        val silence = tMs - times.last()
        if (silence < SHORT_PAUSE_MS) return null
        val best = presets.mapNotNull { p -> (p.trigger as? Trigger.Taps)?.let { p to it.pattern.fit(gaps) } }
            .filter { it.second > 0f }.maxByOrNull { it.second }?.first
        // If it is a preset's rhythm already, only the next group could still change that.
        val longer = presets.any { ((it.trigger as? Trigger.Taps)?.pattern?.count ?: 0) > times.size }
        val wait = if (best == null || longer) PAUSE_MS else maxOf(SHORT_PAUSE_MS, gaps.max() * 5 / 4).coerceAtMost(PAUSE_MS)
        if (silence < wait) return null
        val pattern = (best?.trigger as? Trigger.Taps)?.pattern ?: TapPattern.of(times)
        times.clear()
        spent = silence < PAUSE_MS
        return Event.End(pattern, best)
    }

    companion object {
        /** A rhythm is over after this long without a tap. */
        const val PAUSE_MS = 1000L
        private const val SHORT_PAUSE_MS = 400L
    }
}

/** Records a new rhythm: the same one twice. */
class TapRecorder(scale: Float = 1f) {
    sealed interface Event {
        data class Tap(val soFar: TapPattern) : Event
        data class Again(val pattern: TapPattern) : Event
        /** [pattern] is not what came before. It counts as the new first one. */
        data class Different(val pattern: TapPattern) : Event
        data object TooShort : Event
        data object Dropped : Event
        data class Done(val pattern: TapPattern) : Event
    }

    private val matcher = TapMatcher(scale)
    private var first: TapPattern? = null

    fun cancel(ms: Long = 200) = matcher.cancel(ms)

    fun onSample(tMs: Long, acc: Vec): Event? = when (val e = matcher.onSample(tMs, acc, emptyList())) {
        null -> null
        is TapMatcher.Event.Tap -> Event.Tap(e.soFar)
        TapMatcher.Event.Dropped -> Event.Dropped
        is TapMatcher.Event.End -> {
            val before = first
            when {
                e.pattern.count < TapPattern.MIN_TAPS -> Event.TooShort
                before == e.pattern -> Event.Done(e.pattern)
                else -> {
                    first = e.pattern
                    if (before == null) Event.Again(e.pattern) else Event.Different(e.pattern)
                }
            }
        }
    }
}
