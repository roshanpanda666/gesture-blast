package dev.gestureblast

import android.content.Context
import dev.gestureblast.core.HistoryCodec
import dev.gestureblast.core.HistoryEntry

/** What gestures started lately. It stays on the phone. */
class HistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)
    private var text: String
        get() = prefs.getString("entries", null).orEmpty()
        set(value) = prefs.edit().putString("entries", value).apply()

    /** Newest first. */
    val entries: List<HistoryEntry> get() = HistoryCodec.decode(text)

    fun add(e: HistoryEntry) {
        text = HistoryCodec.add(text, e)
    }

    fun clear() {
        text = ""
    }
}
