package dev.gestureblast.core

/**
 * The whole behaviour from key events to actions, without Android.
 *
 * While the widget is closed no press is ever consumed: the system handles each one at once, as if
 * this app were not there. While it is open, every press is. A release always goes the same way as
 * its press, so that nobody sees half of one.
 *
 * All times are on one clock. Call [tick] at [deadlineMs].
 */
class BlastEngine(
    private val chords: ChordDetector = ChordDetector(),
    private val presets: () -> List<Preset>,
) {
    /** @property lingerMs how long the widget stays to show this ending. */
    enum class Ending(val lingerMs: Long) {
        MATCHED(350), NO_MATCH(700), TIMED_OUT(0), HELD_BOTH(0), DISMISSED(0)
    }

    sealed interface Effect {
        /** This press may start a double chord. Note the volume before the press changes it. */
        data object RememberVolume : Effect
        data class Chord(val signal: ChordDetector.Signal) : Effect
        /** @property slots the longest pattern that can be entered. */
        data class Open(val slots: Int, val timeoutMs: Long) : Effect
        data class Step(val entered: Pattern) : Effect
        /** @property preset what to run, for [Ending.MATCHED] only. */
        data class End(val ending: Ending, val preset: Preset? = null) : Effect
        data object Hide : Effect
    }

    data class Result(val consumed: Boolean, val effects: List<Effect>)

    private var session: PatternSession? = null
    private var hideAt: Long? = null
    private val consumed = mutableSetOf<VolumeKey>()

    /** Whether the widget is on screen, which includes showing how it ended. */
    val visible get() = session != null || hideAt != null

    val deadlineMs: Long? get() = session?.deadlineMs ?: hideAt

    fun isConsumed(key: VolumeKey) = key in consumed

    fun onKey(key: VolumeKey, pressed: Boolean, tMs: Long, cancelled: Boolean = false): Result {
        val out = tick(tMs).toMutableList()
        if (pressed) {
            if (visible) consumed += key else consumed -= key
            val s = session
            if (s != null) step(s, key, tMs, out) else watch(key, true, tMs, false, out)
            return Result(key in consumed, out)
        }
        val s = session
        if (s != null) s.release(key) else watch(key, false, tMs, cancelled, out)
        return Result(consumed.remove(key), out)
    }

    fun tick(tMs: Long): List<Effect> {
        val out = mutableListOf<Effect>()
        when (session?.expiry(tMs)) {
            PatternSession.Expiry.TIMED_OUT -> end(Ending.TIMED_OUT, null, tMs, out)
            PatternSession.Expiry.HELD_BOTH -> end(Ending.HELD_BOTH, null, tMs, out)
            null -> {}
        }
        if (hideAt?.let { tMs >= it } == true) {
            hideAt = null
            out += Effect.Hide
        }
        return out
    }

    /** The user tapped outside the widget. */
    fun dismiss(tMs: Long): List<Effect> {
        val out = mutableListOf<Effect>()
        if (session != null) {
            end(Ending.DISMISSED, null, tMs, out)
        } else if (hideAt != null) {
            hideAt = null
            out += Effect.Hide
        }
        return out
    }

    private fun watch(key: VolumeKey, pressed: Boolean, tMs: Long, cancelled: Boolean, out: MutableList<Effect>) {
        val signal = chords.onKey(key, pressed, tMs, cancelled)
        if (pressed && chords.beginsSequence) out += Effect.RememberVolume
        if (signal != ChordDetector.Signal.NONE) out += Effect.Chord(signal)
        if (signal != ChordDetector.Signal.DOUBLE_CHORD) return
        val active = presets().filter { it.enabled }
        val s = PatternSession(active, tMs)
        session = s
        hideAt = null
        out += Effect.Open(active.maxOfOrNull { it.pattern.size } ?: 0, s.timeoutMs)
    }

    private fun step(s: PatternSession, key: VolumeKey, tMs: Long, out: MutableList<Effect>) {
        val result = s.press(key, tMs)
        out += Effect.Step(s.entered)
        when (result) {
            MatchResult.Partial -> {}
            is MatchResult.Match -> end(Ending.MATCHED, result.preset, tMs, out)
            MatchResult.None -> end(Ending.NO_MATCH, null, tMs, out)
        }
    }

    private fun end(ending: Ending, preset: Preset?, tMs: Long, out: MutableList<Effect>) {
        session = null
        out += Effect.End(ending, preset)
        if (ending.lingerMs > 0) hideAt = tMs + ending.lingerMs else out += Effect.Hide
    }
}
