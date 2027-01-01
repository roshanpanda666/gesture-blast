package dev.gestureblast.service

import dev.gestureblast.core.MotionMatcher
import java.io.PrintWriter

/**
 * The last movements, to find out why one was not recognised. Only in memory, and readable only
 * through adb: dumpsys activity service dev.gestureblast/.service.BlastService
 */
object MotionLog {
    private const val SIZE = 20
    private val seen = ArrayDeque<Pair<String, MotionMatcher.Seen>>()

    /** @param where the screen or motion it was made for */
    fun add(where: String, s: MotionMatcher.Seen) {
        if (seen.size == SIZE) seen.removeFirst()
        seen.addLast(where to s)
    }

    fun dump(out: PrintWriter) {
        for ((where, s) in seen) {
            out.println("MOVE ${s.builtIn} for=$where preset=${s.preset?.action?.label} whole=${s.segment.whole} ${s.features}")
            val t0 = s.segment.samples.first().tMs
            out.println("DATA " + s.segment.samples.joinToString(";") { m ->
                "%d,%.1f,%.1f,%.1f,%.1f,%.1f,%.1f".format(java.util.Locale.ROOT, m.tMs - t0, m.acc.x, m.acc.y, m.acc.z, m.gyro.x, m.gyro.y, m.gyro.z)
            })
        }
    }
}
