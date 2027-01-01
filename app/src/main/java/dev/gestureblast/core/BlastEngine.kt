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
        /** Show [preset] for a moment and run it, without an open widget before. */
        data class Tell(val preset: Preset) : Effect
        /** Show the widget while a motion or rhythm is being made that may run a preset. */
        data object Watch : Effect
        /** Say that [preset] is about to run. [dismiss] stops it; otherwise [Tell] follows after [ms]. */
        data class Ask(val preset: Preset, val ms: Long) : Effect
        /** The user stopped [preset] in time. */
        data class Stopped(val preset: Preset) : Effect
        data object Hide : Effect
    }

    data class Result(val consumed: Boolean, val effects: List<Effect>)

    private var session: PatternSession? = null
    private var hideAt: Long? = null
    /** The widget only tells of a motion; the volume keys are not its business then. */
    private var telling = false
    /** The widget shows a motion or rhythm that is not finished. */
    private var watching = false
    /** What runs in a moment if nobody stops it. */
    private var asking: Preset? = null
    private val consumed = mutableSetOf<VolumeKey>()

    /** Whether the widget is on screen, which includes showing how it ended. */
    val visible get() = session != null || hideAt != null

    val deadlineMs: Long? get() = session?.deadlineMs ?: hideAt

    /** Whether the widget has the volume keys. */
    val capturing get() = visible && !telling

    fun isConsumed(key: VolumeKey) = key in consumed

    fun onKey(key: VolumeKey, pressed: Boolean, tMs: Long, cancelled: Boolean = false): Result {
        val out = tick(tMs).toMutableList()
        if (pressed) {
            if (capturing) consumed += key else consumed -= key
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
            val p = asking
            if (p != null) tell(p, tMs, out) else hide(out)
        }
        return out
    }

    /** The user moved or tapped the phone in the way of [preset]. */
    fun onMotion(preset: Preset, tMs: Long): List<Effect> {
        val out = tick(tMs).toMutableList()
        val anyTime = (preset.trigger as? Trigger.Moving)?.anyTime == true
        if (asking != null) return out
        if (session != null) {
            end(Ending.MATCHED, preset, tMs, out)
        } else if (anyTime && !capturing) {
            if (preset.action.asks) ask(preset, tMs, out) else tell(preset, tMs, out)
        }
        return out
    }

    /** A gesture that works any time may be going on: shows the widget, and keeps it there. */
    fun onGesture(tMs: Long): List<Effect> {
        val out = tick(tMs).toMutableList()
        val s = session
        if (s != null) {
            s.keepOpen(tMs)
        } else if (watching || hideAt == null) {
            if (!watching) out += Effect.Watch
            watching = true
            telling = true
            hideAt = tMs + WATCH_MS
        }
        return out
    }

    /** The phone is being moved; an open widget waits for the end of it. */
    fun onMoving(tMs: Long) {
        session?.keepOpen(tMs)
    }

    /** The user tapped outside the widget. */
    fun dismiss(tMs: Long): List<Effect> {
        val out = mutableListOf<Effect>()
        if (session != null) {
            end(Ending.DISMISSED, null, tMs, out)
        } else if (hideAt != null) {
            hide(out)
        }
        return out
    }

    private fun ask(preset: Preset, tMs: Long, out: MutableList<Effect>) {
        session = null
        telling = true
        watching = false
        asking = preset
        hideAt = tMs + ASK_MS
        out += Effect.Ask(preset, ASK_MS)
    }

    private fun tell(preset: Preset, tMs: Long, out: MutableList<Effect>) {
        telling = true
        watching = false
        asking = null
        hideAt = tMs + TELL_MS
        out += Effect.Tell(preset)
    }

    private fun hide(out: MutableList<Effect>) {
        hideAt = null
        stopAsking(out)
        watching = false
        out += Effect.Hide
    }

    private fun stopAsking(out: MutableList<Effect>) {
        asking?.let { out += Effect.Stopped(it) }
        asking = null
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
        telling = false
        watching = false
        stopAsking(out)
        out += Effect.Open(active.maxOfOrNull { it.pattern?.size ?: 0 } ?: 0, s.timeoutMs)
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
        if (preset?.action?.asks == true) return ask(preset, tMs, out)
        session = null
        telling = false
        out += Effect.End(ending, preset)
        if (ending.lingerMs > 0) hideAt = tMs + ending.lingerMs else out += Effect.Hide
    }

    private companion object {
        const val TELL_MS = 900L
        const val ASK_MS = 3000L
        /** Longer than the pause that ends a rhythm. */
        const val WATCH_MS = TapMatcher.PAUSE_MS + 300
    }
}
