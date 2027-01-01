package dev.gestureblast.core

/**
 * Finds both volume keys pressed together, twice in quick succession.
 *
 * It only watches. It never asks to keep a key from the system, so ordinary presses are not delayed
 * and holding both keys stays Android's accessibility shortcut. A chord counts when both keys are up
 * again, which tells a short press from such a hold.
 *
 * @param joinMs the most time between the two keys going down
 * @param maxHoldMs the longest chord, from the first key down to the last key up
 * @param gapMs the most time from the end of the first chord to the start of the second
 */
class ChordDetector(
    private val joinMs: Long = 150,
    private val maxHoldMs: Long = 450,
    private val gapMs: Long = 500,
) {
    enum class Signal {
        NONE,
        /** One chord; a second one may follow. */
        CHORD,
        DOUBLE_CHORD,
        /** Both keys were pressed together, but too long. */
        HELD_TOO_LONG,
        /** The second key came too late to be together with the first. */
        NOT_TOGETHER,
    }

    private var first: VolumeKey? = null
    private var firstAt = 0L
    private var joined = false
    /** The key of a chord that is already up, while the other is still down. */
    private var released: VolumeKey? = null
    private var chordEnd: Long? = null

    /** After a press: whether it is the first of a possible double chord. */
    val beginsSequence get() = first != null && !joined && chordEnd == null

    fun reset() {
        clearKeys()
        chordEnd = null
    }

    fun onKey(key: VolumeKey, pressed: Boolean, tMs: Long, cancelled: Boolean = false): Signal =
        if (pressed) down(key, tMs) else up(key, tMs, cancelled)

    private fun down(key: VolumeKey, tMs: Long): Signal {
        val other = first != null && !joined && first != key
        if (other && tMs - firstAt <= joinMs) {
            joined = true
            return Signal.NONE
        }
        // Anything else starts over with this key. If a key seemed to be down already, its release
        // was late or never reached us, and it must not block later chords.
        if (first != null || chordEnd?.let { tMs - it > gapMs } == true) chordEnd = null
        clearKeys()
        first = key
        firstAt = tMs
        return if (other) Signal.NOT_TOGETHER else Signal.NONE
    }

    private fun up(key: VolumeKey, tMs: Long, cancelled: Boolean): Signal {
        if (first == null) return Signal.NONE
        if (!joined) {
            // An ordinary press. It also breaks up a double chord.
            if (key == first) reset()
            return Signal.NONE
        }
        if (cancelled) {
            reset()
            return Signal.NONE
        }
        if (released == null) {
            released = key
            return Signal.NONE
        }
        if (key == released) return Signal.NONE
        val held = tMs - firstAt
        val second = chordEnd != null
        reset()
        return when {
            held > maxHoldMs -> Signal.HELD_TOO_LONG
            second -> Signal.DOUBLE_CHORD
            else -> {
                chordEnd = tMs
                Signal.CHORD
            }
        }
    }

    private fun clearKeys() {
        first = null
        joined = false
        released = null
    }
}
