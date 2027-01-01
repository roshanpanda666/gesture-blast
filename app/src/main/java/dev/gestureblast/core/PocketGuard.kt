package dev.gestureblast.core

/**
 * Tells a phone in a pocket from one in a hand, by the proximity sensor beside the earpiece. While
 * [blocks] is true, walking must not count as a gesture.
 *
 * A finger passing over the sensor is not a pocket, so being covered counts only after a moment. And
 * taking the phone out is a movement too, so the block lasts a moment longer than the cover.
 */
class PocketGuard {
    private var covered: Boolean? = null
    private var since = 0L
    /** Whether the cover that ended at [since] had lasted long enough to block. */
    private var wasBlocking = false

    fun onReading(near: Boolean, tMs: Long) {
        if (near == covered) return
        // The first reading says how the phone has been, not that something changed.
        val first = covered == null
        if (!near) wasBlocking = !first && blocks(tMs)
        since = if (first && near) tMs - COVERED_MS else tMs
        covered = near
    }

    fun blocks(tMs: Long): Boolean = when (covered) {
        null -> false
        true -> tMs - since >= COVERED_MS
        false -> wasBlocking && tMs - since < OUT_MS
    }

    /** The sensor was switched off. */
    fun reset() {
        covered = null
        wasBlocking = false
    }

    companion object {
        const val COVERED_MS = 400L
        const val OUT_MS = 700L

        /** Whether [distance] means covered. Many sensors know only two values, 0 and their [range]. */
        fun near(distance: Float, range: Float) = distance < minOf(range, 5f)
    }
}
