package dev.gestureblast.core

/** One gesture that started something. */
data class HistoryEntry(val timeMs: Long, val outcome: Outcome, val preset: Preset) {
    enum class Outcome {
        RAN,
        /** The user touched the screen while the widget asked. */
        STOPPED,
        FAILED,
    }
}

/** The history as text, newest first: a line each, with the preset as it was then. */
object HistoryCodec {
    const val SIZE = 50

    fun add(text: String, e: HistoryEntry): String {
        val line = "${e.timeMs}\t${e.outcome.name}\t" + PresetCodec.encode(listOf(e.preset))
        return (listOf(line) + text.split("\n").filter { it.isNotEmpty() }).take(SIZE).joinToString("\n")
    }

    fun decode(text: String): List<HistoryEntry> = text.split("\n").mapNotNull { line ->
        val f = line.split("\t", limit = 3)
        if (f.size < 3) return@mapNotNull null
        val outcome = HistoryEntry.Outcome.entries.find { it.name == f[1] }
        val preset = PresetCodec.decode(f[2]).firstOrNull()
        val time = f[0].toLongOrNull()
        if (time == null || outcome == null || preset == null) null else HistoryEntry(time, outcome, preset)
    }
}
