package dev.gestureblast.service

import dev.gestureblast.core.Vec
import java.io.PrintWriter
import java.util.Locale

/** The last seconds of the accelerometer, and what was made of them. Only in memory, like [MotionLog]. */
object TapLog {
    private const val SIZE = 6000
    private val times = LongArray(SIZE)
    private val values = Array(SIZE) { Vec(0f, 0f, 0f) }
    private var count = 0
    private val notes = ArrayDeque<String>()

    fun sample(t: Long, acc: Vec) {
        times[count % SIZE] = t
        values[count % SIZE] = acc
        count++
    }

    fun note(s: String) {
        if (count == 0) return
        if (notes.size == 200) notes.removeFirst()
        notes.addLast("NOTE ${times[(count - 1) % SIZE]} $s")
    }

    fun dump(out: PrintWriter) {
        notes.forEach(out::println)
        out.println("TAPDATA " + (maxOf(0, count - SIZE) until count).joinToString(";") { i ->
            val v = values[i % SIZE]
            "%d,%.1f,%.1f,%.1f".format(Locale.ROOT, times[i % SIZE], v.x, v.y, v.z)
        })
    }
}
